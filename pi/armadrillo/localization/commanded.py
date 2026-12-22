"""Position without encoders: commanded speed x time, with heading from the IMU.

Presents the same interface as an encoder reader to the mapping engine: cumulative
left/right ticks. The ticks are virtual: they are the distance the belts SHOULD
have travelled at the commanded speed. Belt slip, a sagging supply and an
uncalibrated `full_speed_m_s` all make them wrong; landmarks correct the drift.
"""

from __future__ import annotations

import threading
import time
from typing import Callable

from ..mapping.models import EncoderSample

# Virtual geometry: fixes how many ticks one metre is. Any positive values work.
WHEEL_RADIUS_M = 0.03
TICKS_PER_REVOLUTION = 1000


class CommandedOdometry:
    def __init__(
        self,
        outputs: Callable[[], tuple[float, float]],
        geometry,
        full_speed_m_s: float,
        clock: Callable[[], float] = time.monotonic,
    ) -> None:
        self._outputs = outputs
        self._ticks_per_s = full_speed_m_s / geometry.metres_per_tick
        self._clock = clock
        self._last = clock()
        self._left = self._right = 0.0
        self._lock = threading.Lock()

    def read_ticks(self) -> tuple[int, int]:
        with self._lock:
            now = self._clock()
            elapsed, self._last = now - self._last, now
            left, right = self._outputs()
            self._left += left * self._ticks_per_s * elapsed
            self._right += right * self._ticks_per_s * elapsed
            return round(self._left), round(self._right)


class SimulatedYaw:
    """Laptop-only stand-in for the IMU: turns at a fixed rate while the belts differ."""

    def __init__(
        self,
        outputs: Callable[[], tuple[float, float]],
        max_turn_deg_s: float,
        clock: Callable[[], float] = time.monotonic,
    ) -> None:
        self._outputs, self._rate, self._clock = outputs, max_turn_deg_s, clock
        self._last = clock()
        self._yaw = 0.0
        self._lock = threading.Lock()

    def read_yaw_deg(self) -> float:
        with self._lock:
            now = self._clock()
            elapsed, self._last = now - self._last, now
            left, right = self._outputs()
            self._yaw += (right - left) / 2.0 * self._rate * elapsed
            return self._yaw % 360.0
