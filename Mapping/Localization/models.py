"""Small, transport-free data models used by the Person 1 engine."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Optional


@dataclass(frozen=True)
class EncoderSample:
    """Cumulative left/right encoder counts at one fixed-rate sample."""

    timestamp_ms: int
    left_ticks: int
    right_ticks: int


@dataclass(frozen=True)
class ImuSample:
    """Yaw-only IMU sample.  The yaw unit at this boundary is degrees."""

    timestamp_ms: int
    yaw_deg: float


@dataclass(frozen=True)
class PoseState:
    timestamp_ms: int
    x_m: float
    y_m: float
    heading_deg: float
    distance_m: float
    anchor_id: Optional[str]
    drift_since_anchor_m: float


@dataclass(frozen=True)
class LandmarkApplied:
    timestamp_ms: int
    landmark_id: str
    x_m: float
    y_m: float
    correction_m: float
