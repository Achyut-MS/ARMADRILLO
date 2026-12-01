"""Fake encoders and IMU that follow the motor outputs (sensor simulation only)."""

from __future__ import annotations

import threading
import time
from typing import Callable


class SimulatedRobot:
    def __init__(
        self,
        motor_outputs: Callable[[], tuple[float, float]],
        geometry,
        max_speed_m_s: float,
        max_turn_deg_s: float,
        clock: Callable[[], float] = time.monotonic,
    ) -> None:
        self._outputs = motor_outputs
        self._ticks_per_s = max_speed_m_s / geometry.metres_per_tick
        self._max_turn_deg_s = max_turn_deg_s
        self._clock = clock
        self._last = clock()
        self._left = self._right = self._yaw = 0.0
        self._lock = threading.Lock()

    def _advance(self) -> None:
        now = self._clock()
        elapsed, self._last = now - self._last, now
        left, right = self._outputs()
        self._left += left * self._ticks_per_s * elapsed
        self._right += right * self._ticks_per_s * elapsed
        self._yaw += (right - left) / 2.0 * self._max_turn_deg_s * elapsed

    def read_ticks(self) -> tuple[int, int]:
        with self._lock:
            self._advance()
            return round(self._left), round(self._right)

    def read_yaw_deg(self) -> float:
        with self._lock:
            self._advance()
            return self._yaw % 360.0
