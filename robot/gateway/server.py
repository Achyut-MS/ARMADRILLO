"""Single-client newline-delimited JSON server.

The socket handling is isolated in `_serve`; everything above it only deals in
lines, so a tethered (Ethernet) link works unchanged.
"""

from __future__ import annotations

import asyncio
import logging
import time
from typing import Callable, Mapping, Optional

from . import protocol

log = logging.getLogger(__name__)

MAX_LINE_BYTES = 4096
MAX_BACKLOG_BYTES = 256 * 1024


def epoch_ms() -> int:
    return time.time_ns() // 1_000_000


class Gateway:
    """Routes commands to `motors` / `localization` and publishes packets.

    The publish_* methods must be called on the event loop thread.
    """

    def __init__(
        self,
        motors,
        localization,
        host: str = "0.0.0.0",
        port: int = 8080,
        packet_log=None,
        clock_ms: Callable[[], int] = epoch_ms,
        on_connect: Optional[Callable[[], None]] = None,
        drill=None,
    ) -> None:
        self.motors = motors
        self.localization = localization
        self.host = host
        self.port = port
        self.packet_log = packet_log
        self.clock_ms = clock_ms
        self.on_connect = on_connect
        self.drill = drill
        self.headlamp = False  # operator's LED switch
        self._server: Optional[asyncio.base_events.Server] = None
        self._client: Optional[asyncio.StreamWriter] = None
        self._tasks: set[asyncio.Task] = set()
        self._sequence = 0

    async def start(self) -> None:
        self._server = await asyncio.start_server(
            self._serve, self.host, self.port, limit=MAX_LINE_BYTES
        )
        self.port = self._server.sockets[0].getsockname()[1]
        log.info("gateway listening on %s:%s", self.host, self.port)

    async def close(self) -> None:
        self._drop_client("shutting down")
        if self._server:
            self._server.close()
        for task in list(self._tasks):
            task.cancel()
        await asyncio.gather(*self._tasks, return_exceptions=True)

    async def _serve(self, reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
        task = asyncio.current_task()
        self._tasks.add(task)
        self._drop_client("replaced by a new connection")
        self._client = writer
        self._sequence = 0
        log.info("client connected: %s", writer.get_extra_info("peername"))
        try:
            if self.on_connect:
                self.on_connect()
            while self._client is writer:
                line = await reader.readline()
                if not line or self._client is not writer:
                    break
                await self._handle(line.decode("utf-8", errors="replace").strip())
        except (ConnectionError, ValueError) as error:  # ValueError: line too long
            log.warning("client error: %s", error)
        except Exception:
            log.exception("client handler failed")
        finally:
            if self._client is writer:
                self._drop_client("disconnected")
            writer.close()
            self._tasks.discard(task)

    def _drop_client(self, reason: str) -> None:
        if self._client is None:
            return
        log.info("client %s", reason)
        client, self._client = self._client, None
        self.headlamp = False  # so a new client's switches start in step
        try:
            self._drill_off()
            self.motors.stop()
        finally:
            client.close()

    async def _handle(self, line: str) -> None:
        if not line:
            return
        if self.packet_log:
            self.packet_log.inbound(line)
        try:
            command = protocol.parse_command(line)
        except protocol.RejectedCommand as error:
            log.warning("REJECTED command (%s): %s", error, line[:200])
            return
        if command.name == "ESTOP":
            self.motors.estop()
            self._drill_off()
        elif command.name == "STOP":
            self.motors.stop()
            self._drill_off()
        elif command.name in protocol.DRIVE_COMMANDS:
            self._drill_off()  # the supply cannot comfortably run both
            self.motors.drive(command.name)
        elif command.name == "DRILL_ON":
            idle = self.motors.outputs == (0.0, 0.0) and not self.motors.estop_latched
            if self.drill and idle:
                self.drill.on()
        elif command.name == "DRILL_OFF":
            self._drill_off()
        elif command.name in ("LED_ON", "LED_OFF"):
            self.headlamp = command.name == "LED_ON"
        elif command.name == "LANDMARK_RESET":
            if self.localization is None:
                self.publish_telemetry(
                    {"landmark_reset": False, "landmark_ignored_reason": "odometry disabled"}
                )
                return
            if hasattr(self.localization, "reset_landmarks"):
                await asyncio.get_running_loop().run_in_executor(
                    None, self.localization.reset_landmarks
                )
            self.publish_telemetry(
                {
                    "landmark_reset": True,
                    "landmark_next_index": getattr(self.localization, "landmark_next_index", 0),
                    "landmark_total": getattr(self.localization, "landmark_total", 0),
                }
            )
        else:
            if self.localization is None:
                self.publish_telemetry(
                    {"landmark_ignored": True, "landmark_ignored_reason": "odometry disabled"}
                )
                return
            event = await asyncio.get_running_loop().run_in_executor(
                None, self.localization.landmark_set, command.landmark_id
            )
            if event is not None:
                self.publish_landmark(event)
            else:
                reason = getattr(self.localization, "last_landmark_ignored", None)
                if reason:
                    self.publish_telemetry(
                        {
                            "landmark_ignored": True,
                            "landmark_ignored_reason": reason,
                            "landmark_ignored_count": getattr(
                                self.localization, "landmark_ignored_count", 1
                            ),
                        }
                    )

    def _drill_off(self) -> None:
        if self.drill:
            self.drill.off()

    def _publish(self, packet: dict) -> None:
        writer = self._client
        if writer is None or writer.is_closing():
            return
        packet["sequence"] = self._sequence
        line = protocol.encode(packet)
        writer.write((line + "\n").encode("utf-8"))
        self._sequence += 1
        if self.packet_log:
            self.packet_log.outbound(line)
        # Never await drain here: a stalled client is dropped instead.
        if writer.transport.get_write_buffer_size() > MAX_BACKLOG_BYTES:
            self._drop_client("dropped: not reading")
            writer.transport.abort()

    def publish_state(self, state) -> None:
        self._publish(protocol.state_packet(state))

    def publish_landmark(self, event) -> None:
        self._publish(protocol.landmark_packet(event))

    def publish_hazard(
        self, hazard_class: str, confidence: float, x_m: float, y_m: float, simulated: bool = False
    ) -> None:
        self._publish(
            protocol.hazard_packet(
                self.clock_ms(), hazard_class, confidence, x_m, y_m, simulated
            )
        )

    def publish_telemetry(self, values: Mapping[str, object]) -> None:
        self._publish(protocol.telemetry_packet(self.clock_ms(), values))
