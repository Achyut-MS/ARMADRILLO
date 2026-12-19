"""Raspberry Pi 4 bridge between the app and the ESP32-WROOM-32.

    python3 -m robot.bridge [--with-camera] [--port /dev/ttyUSB0]

The app connects to TCP port 8080 as before. Its JSON lines go to the ESP32 over
USB serial and the ESP32's packets come back. The ESP32 does all the control: this
program decides nothing. Standard library only.

To clear a latched ESTOP from the Pi (local only, never from the app):
    pkill -USR1 -f robot.bridge
"""

from __future__ import annotations

import argparse
import asyncio
import glob
import logging
import os
import signal
import subprocess
import sys
import termios
from typing import Optional

log = logging.getLogger("robot.bridge")

MAX_LINE_BYTES = 4095  # the firmware's line buffer
MAX_BACKLOG_BYTES = 256 * 1024
RETRY_S = 2.0


def find_port() -> Optional[str]:
    for pattern in ("/dev/serial/by-id/*", "/dev/ttyUSB*", "/dev/ttyACM*"):
        found = sorted(glob.glob(pattern))
        if found:
            return found[0]
    return None


def open_serial(path: str) -> int:
    """115200 baud, raw, non-blocking."""

    fd = os.open(path, os.O_RDWR | os.O_NOCTTY | os.O_NONBLOCK)
    iflag, oflag, cflag, lflag, _, _, cc = termios.tcgetattr(fd)
    cflag = (cflag & ~(termios.CSIZE | termios.PARENB | termios.CSTOPB | termios.HUPCL)) | (
        termios.CS8 | termios.CREAD | termios.CLOCAL
    )
    termios.tcsetattr(fd, termios.TCSANOW, [0, 0, cflag, 0, termios.B115200, termios.B115200, cc])
    return fd


class Bridge:
    def __init__(self, port: Optional[str] = None, host: str = "0.0.0.0", tcp_port: int = 8080):
        self._path, self.host, self.tcp_port = port, host, tcp_port
        self._fd: Optional[int] = None
        self._rx = bytearray()
        self._tx = bytearray()
        self._client: Optional[asyncio.StreamWriter] = None
        self._server: Optional[asyncio.base_events.Server] = None
        self._opener: Optional[asyncio.Task] = None

    async def start(self) -> None:
        self._server = await asyncio.start_server(self._serve, self.host, self.tcp_port, limit=8192)
        self.tcp_port = self._server.sockets[0].getsockname()[1]
        self._opener = asyncio.create_task(self._keep_serial_open())
        log.info("listening on %s:%s", self.host, self.tcp_port)

    async def close(self) -> None:
        if self._opener:
            self._opener.cancel()
        self._drop_client("shutting down")
        if self._server:
            self._server.close()
        self._close_serial()

    def clear_estop(self) -> None:
        log.warning("sending CLEAR_ESTOP")
        self._to_esp("CLEAR_ESTOP")

    # -- serial side ---------------------------------------------------------

    async def _keep_serial_open(self) -> None:
        while True:
            if self._fd is None:
                path = self._path or find_port()
                try:
                    if path is None:
                        raise OSError("no USB serial device found")
                    self._fd = open_serial(path)
                except (OSError, termios.error) as error:
                    log.warning("ESP32 not available: %s", error)
                else:
                    log.info("ESP32 on %s", path)
                    asyncio.get_running_loop().add_reader(self._fd, self._on_serial)
                    if self._client:
                        self._to_esp("LINK_UP")
            await asyncio.sleep(RETRY_S)

    def _close_serial(self) -> None:
        if self._fd is None:
            return
        loop = asyncio.get_running_loop()
        loop.remove_reader(self._fd)
        loop.remove_writer(self._fd)
        os.close(self._fd)
        self._fd = None
        self._rx.clear()
        self._tx.clear()

    def _on_serial(self) -> None:
        try:
            data = os.read(self._fd, 4096)
        except BlockingIOError:
            return
        except OSError as error:
            log.warning("serial read failed: %s", error)
            data = b""
        if not data:  # unplugged
            self._close_serial()
            return
        self._rx += data
        *lines, rest = self._rx.split(b"\n")
        self._rx = bytearray(rest[-MAX_BACKLOG_BYTES:])
        for line in lines:
            line = bytes(line).strip()
            if line.startswith(b"{"):
                self._to_app(line)
            elif line:
                log.info("esp32: %s", line.decode("utf-8", errors="replace"))
                if line == b"READY" and self._client:  # it restarted under a connected app
                    self._to_esp("LINK_UP")

    def _to_esp(self, line) -> None:
        if self._fd is None:
            return  # dropped: a command must not arrive late
        data = line.encode("utf-8") if isinstance(line, str) else line
        if data == b"LINK_UP":
            data = b"\n" + data  # end any stray bytes already in the ESP32's line buffer
        if len(self._tx) > MAX_LINE_BYTES * 4:
            log.warning("ESP32 is not reading; command dropped")
            return
        self._tx += data + b"\n"
        self._flush()

    def _flush(self) -> None:
        loop = asyncio.get_running_loop()
        try:
            del self._tx[: os.write(self._fd, self._tx)]
        except BlockingIOError:
            pass
        except OSError as error:
            log.warning("serial write failed: %s", error)
            self._close_serial()
            return
        if self._tx:
            loop.add_writer(self._fd, self._flush)
        else:
            loop.remove_writer(self._fd)

    # -- app side ------------------------------------------------------------

    async def _serve(self, reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
        self._drop_client("replaced by a new connection")
        self._client = writer
        log.info("app connected: %s", writer.get_extra_info("peername"))
        self._to_esp("LINK_UP")
        try:
            while self._client is writer:
                line = await reader.readline()
                if not line or self._client is not writer:
                    break
                line = line.strip()
                # Only JSON goes through: LINK_* and CLEAR_ESTOP are not for the app.
                if line.startswith(b"{") and len(line) <= MAX_LINE_BYTES:
                    self._to_esp(line)
                elif line:
                    log.warning("rejected line from the app: %r", line[:80])
        except (ConnectionError, ValueError) as error:  # ValueError: line too long
            log.warning("app error: %s", error)
        finally:
            if self._client is writer:
                self._drop_client("disconnected")
            writer.close()

    def _drop_client(self, reason: str) -> None:
        if self._client is None:
            return
        log.info("app %s", reason)
        client, self._client = self._client, None
        self._to_esp("LINK_DOWN")  # stops the motors and the drill
        client.close()

    def _to_app(self, line: bytes) -> None:
        writer = self._client
        if writer is None or writer.is_closing():
            return
        writer.write(line + b"\n")
        if writer.transport.get_write_buffer_size() > MAX_BACKLOG_BYTES:
            self._drop_client("dropped: not reading")
            writer.transport.abort()


async def run(port: Optional[str]) -> None:
    bridge = Bridge(port)
    stop = asyncio.Event()
    loop = asyncio.get_running_loop()
    for number in (signal.SIGINT, signal.SIGTERM):
        loop.add_signal_handler(number, stop.set)
    loop.add_signal_handler(signal.SIGUSR1, bridge.clear_estop)
    await bridge.start()
    try:
        await stop.wait()
    finally:
        await bridge.close()


def main() -> None:
    parser = argparse.ArgumentParser(prog="python3 -m robot.bridge")
    parser.add_argument("--port", help="serial device (default: the first USB serial port)")
    parser.add_argument("--with-camera", action="store_true", help="also run the camera stream on 8081")
    args = parser.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
    camera = None
    if args.with_camera:
        config = os.path.join(os.path.dirname(os.path.abspath(__file__)), "config", "mvp.yaml")
        camera = subprocess.Popen([sys.executable, "-m", "robot.camera", "--config", config])
    try:
        asyncio.run(run(args.port))
    finally:
        if camera:
            camera.terminate()
            camera.wait(timeout=5)


if __name__ == "__main__":
    main()
