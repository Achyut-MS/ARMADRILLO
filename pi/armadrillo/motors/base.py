"""Motor safety logic shared by every implementation.

NOT a safety-rated stop. There is no kill switch: unplug the motor supply to cut power.
"""

from __future__ import annotations

import logging
import threading
import time
from pathlib import Path
from typing import Callable, Optional

log = logging.getLogger(__name__)


class MotorController:
    """Subclasses implement `_write(left, right)` (-1..1) and `_off()`.

    ESTOP latches until `clear_estop()`, which only a local operator can reach.
    With `latch_path` the latch also survives a crash or service restart.
    """

    def __init__(
        self,
        clock: Callable[[], float] = time.monotonic,
        watchdog_ms: int = 250,
        drive_speed: float = 0.4,
        turn_speed: float = 0.4,
        latch_path=None,
    ) -> None:
        self._clock = clock
        self._watchdog_s = watchdog_ms / 1000.0
        self._mix = {
            "FORWARD": (drive_speed, drive_speed),
            "REVERSE": (-drive_speed, -drive_speed),
            "LEFT": (-turn_speed, turn_speed),
            "RIGHT": (turn_speed, -turn_speed),
        }
        self._latch_path = Path(latch_path) if latch_path else None
        self._latched = bool(self._latch_path and self._latch_path.exists())
        self._outputs = (0.0, 0.0)
        self._last_drive = 0.0
        self._watchdog_trips = 0
        self._lock = threading.RLock()
        self._closed = threading.Event()
        self._thread: Optional[threading.Thread] = None
        self._off()
        if self._latched:
            log.warning("ESTOP latch restored from %s", self._latch_path)

    @property
    def outputs(self) -> tuple[float, float]:
        return self._outputs

    @property
    def estop_latched(self) -> bool:
        return self._latched

    @property
    def watchdog_trips(self) -> int:
        with self._lock:
            return self._watchdog_trips

    @property
    def state_name(self) -> str:
        with self._lock:
            if self._latched:
                return "estop"
            if self._outputs != (0.0, 0.0):
                return "driving"
            return "idle"

    def drive(self, command: str) -> None:
        left, right = self._mix[command]
        with self._lock:
            if self._latched:
                log.debug("%s ignored: ESTOP latched", command)
                return
            self._last_drive = self._clock()
            try:
                self._write(left, right)
                self._outputs = (left, right)
            except Exception:
                log.exception("motor write failed; outputs off")
                self.stop()

    def stop(self) -> None:
        with self._lock:
            self._outputs = (0.0, 0.0)
            try:
                self._off()
            except Exception:
                log.exception("failed to switch motors off: unplug the motor supply")

    def estop(self) -> None:
        with self._lock:
            newly = not self._latched
            self._latched = True
            self.stop()
            if newly:
                log.warning("ESTOP latched")
                self._persist(True)

    def clear_estop(self) -> None:
        """Local clear path only. Never call this from a network command."""

        with self._lock:
            self.stop()
            self._latched = False
            self._persist(False)
            log.warning("ESTOP latch cleared")

    def _persist(self, latched: bool) -> None:
        if not self._latch_path:
            return
        try:
            if latched:
                self._latch_path.parent.mkdir(parents=True, exist_ok=True)
                self._latch_path.write_text("latched\n")
            else:
                self._latch_path.unlink(missing_ok=True)
        except OSError:
            log.exception("could not persist ESTOP latch")

    def check_watchdog(self) -> None:
        with self._lock:
            if self._outputs != (0.0, 0.0) and self._clock() - self._last_drive >= self._watchdog_s:
                log.warning("watchdog: no drive command, stopping")
                self._watchdog_trips += 1
                self.stop()

    def start_watchdog(self, interval_s: float = 0.02) -> None:
        """Own thread, so a blocked event loop cannot keep the motors running."""

        def watch() -> None:
            while not self._closed.wait(interval_s):
                self.check_watchdog()

        self._thread = threading.Thread(target=watch, name="motor-watchdog", daemon=True)
        self._thread.start()

    def close(self) -> None:
        self._closed.set()
        if self._thread:
            self._thread.join(timeout=1.0)
        self.stop()

    def _write(self, left: float, right: float) -> None:
        raise NotImplementedError

    def _off(self) -> None:
        raise NotImplementedError
