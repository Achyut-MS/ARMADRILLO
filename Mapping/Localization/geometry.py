"""Encoder geometry and tick-to-distance conversion."""

from __future__ import annotations

from dataclasses import dataclass
from math import pi


@dataclass(frozen=True)
class EncoderGeometry:
    """Geometry needed to convert encoder ticks into metres.

    ``track_width_m`` is retained as a required hardware configuration value
    even though heading is authoritative from the IMU in this scope.  It is
    available to future diagnostics without changing the sensor contract.
    """

    wheel_radius_m: float
    ticks_per_revolution: int
    track_width_m: float

    def __post_init__(self) -> None:
        if self.wheel_radius_m <= 0:
            raise ValueError("wheel_radius_m must be positive")
        if self.ticks_per_revolution <= 0:
            raise ValueError("ticks_per_revolution must be positive")
        if self.track_width_m <= 0:
            raise ValueError("track_width_m must be positive")

    @property
    def metres_per_tick(self) -> float:
        return (2.0 * pi * self.wheel_radius_m) / self.ticks_per_revolution

    def ticks_to_distance_m(self, ticks: int) -> float:
        return float(ticks) * self.metres_per_tick
