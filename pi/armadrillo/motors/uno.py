"""Belt motors driven through the Arduino UNO and the HW-130 shield.

The UNO stops by itself 250 ms after the last command, so while driving this
resends the current speeds every 100 ms. If the Pi program dies, the robot stops.
"""

from __future__ import annotations

import logging
import threading

from .base import MotorController

log = logging.getLogger(__name__)

KEEPALIVE_S = 0.1


class UnoMotors(MotorController):
    def __init__(self, link, invert_left: bool = False, invert_right: bool = False, **safety) -> None:
        self._link = link
        self._sign = (-1.0 if invert_left else 1.0, -1.0 if invert_right else 1.0)
        self._keepalive: threading.Thread | None = None
        super().__init__(**safety)
        self._keepalive = threading.Thread(target=self._resend, name="uno-keepalive", daemon=True)
        self._keepalive.start()

    def _write(self, left: float, right: float) -> None:
        self._link.drive(left * self._sign[0], right * self._sign[1])

    def _off(self) -> None:
        try:
            self._link.stop()
        except OSError:
            # Unplugged or not yet connected: the UNO stops itself 250 ms after the last command.
            log.warning("UNO unreachable: relying on its own watchdog to stop the motors")

    def _resend(self) -> None:
        while not self._closed.wait(KEEPALIVE_S):
            with self._lock:
                outputs = self._outputs
                if outputs == (0.0, 0.0):
                    continue
                try:
                    self._write(*outputs)
                except OSError:
                    log.warning("UNO unreachable while driving")

    def close(self) -> None:
        super().close()
        if self._keepalive:
            self._keepalive.join(timeout=1.0)
