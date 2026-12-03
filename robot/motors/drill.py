"""Hold-to-run drill motor. Off unless DRILL_ON keeps arriving.

NOT a safety-rated stop: the kill switch must also cut the drill's power.
"""

from __future__ import annotations

import logging
import threading
import time
from typing import Callable, Optional

log = logging.getLogger(__name__)


class SimulatedOutput:
    def on(self) -> None:
        pass

    def off(self) -> None:
        pass

    def close(self) -> None:
        pass


class GpioOutput:
    """Two driver inputs (DRV8833 style), full speed, one direction."""

    def __init__(self, in1: int, in2: int, pin_factory=None) -> None:
        from gpiozero import Motor

        if pin_factory is None:
            from gpiozero.pins.lgpio import LGPIOFactory

            pin_factory = LGPIOFactory()
        self._motor = Motor(in1, in2, pwm=False, pin_factory=pin_factory)

    def on(self) -> None:
        self._motor.forward()

    def off(self) -> None:
        self._motor.stop()

    def close(self) -> None:
        self._motor.close()


class Drill:
    def __init__(
        self,
        output,
        clock: Callable[[], float] = time.monotonic,
        watchdog_ms: int = 250,
        simulated: bool = False,
    ) -> None:
        self._output = output
        self._clock = clock
        self._watchdog_s = watchdog_ms / 1000.0
        self.simulated = simulated
        self._running = False
        self._last_on = 0.0
        self._lock = threading.RLock()
        self._closed = threading.Event()
        self._thread: Optional[threading.Thread] = None

    @property
    def running(self) -> bool:
        return self._running

    def on(self) -> None:
        with self._lock:
            self._last_on = self._clock()
            try:
                self._output.on()
                self._running = True
            except Exception:
                log.exception("drill write failed; switching off")
                self.off()

    def off(self) -> None:
        with self._lock:
            self._running = False
            try:
                self._output.off()
            except Exception:
                log.exception("failed to switch the drill off: use the kill switch")

    def check_watchdog(self) -> None:
        with self._lock:
            if self._running and self._clock() - self._last_on >= self._watchdog_s:
                log.info("drill watchdog: no DRILL_ON, stopping")
                self.off()

    def start_watchdog(self, interval_s: float = 0.02) -> None:
        def watch() -> None:
            while not self._closed.wait(interval_s):
                self.check_watchdog()

        self._thread = threading.Thread(target=watch, name="drill-watchdog", daemon=True)
        self._thread.start()

    def close(self) -> None:
        self._closed.set()
        if self._thread:
            self._thread.join(timeout=1.0)
        self.off()
        self._output.close()
