"""Fixed-rate encoder + IMU dead-reckoning engine."""

from __future__ import annotations

from dataclasses import dataclass
from math import cos, hypot, radians, sin
from typing import Optional

from .geometry import EncoderGeometry
from .models import EncoderSample, ImuSample, LandmarkApplied, PoseState


def normalize_heading_deg(heading_deg: float) -> float:
    """Normalize degrees to the contract's [0, 360) convention."""

    normalized = float(heading_deg) % 360.0
    return 0.0 if normalized == 360.0 else normalized


class ImplausibleTickJumpError(ValueError):
    """Raised when a sample would integrate an implausible encoder jump."""


@dataclass(frozen=True)
class EngineConfig:
    geometry: EncoderGeometry
    update_rate_hz: int = 10
    max_tick_delta: Optional[int] = 1000
    path_decimation_m: float = 0.05

    def __post_init__(self) -> None:
        if self.update_rate_hz <= 0:
            raise ValueError("update_rate_hz must be positive")
        if self.max_tick_delta is not None and self.max_tick_delta <= 0:
            raise ValueError("max_tick_delta must be positive or None")
        if self.path_decimation_m <= 0:
            raise ValueError("path_decimation_m must be positive")


@dataclass(frozen=True)
class LandmarkReference:
    """Reference supplied by the integration layer for LANDMARK_SET.

    The frozen command packet carries only ``LANDMARK_SET``.  Landmark id and
    surveyed coordinates therefore remain an explicit integration input until
    TBD-7 is resolved; they are not added to the command packet.
    """

    landmark_id: str
    x_m: float
    y_m: float


class LandmarkReferenceRequiredError(ValueError):
    """Raised when LANDMARK_SET has no resolved reference."""


class DeadReckoningEngine:
    """Integrate encoder travel using the current IMU yaw."""

    def __init__(self, config: EngineConfig) -> None:
        self.config = config
        self._period_ms = 1000 // config.update_rate_hz
        if self._period_ms * config.update_rate_hz != 1000:
            raise ValueError("update_rate_hz must divide 1000 ms exactly")
        self._previous_encoder: Optional[EncoderSample] = None
        self._last_timestamp_ms: Optional[int] = None
        self._state = PoseState(0, 0.0, 0.0, 0.0, 0.0, None, 0.0)
        self._path: list[PoseState] = []
        self._distance_at_last_path_point = 0.0

    @property
    def state(self) -> PoseState:
        return self._state

    @property
    def path_history(self) -> tuple[PoseState, ...]:
        """Return decimated points, including the current endpoint."""

        if not self._path or self._path[-1] != self._state:
            return tuple((*self._path, self._state))
        return tuple(self._path)

    def update(self, encoder: EncoderSample, imu: ImuSample) -> PoseState:
        if encoder.timestamp_ms != imu.timestamp_ms:
            raise ValueError("encoder and IMU timestamps must match")
        timestamp_ms = encoder.timestamp_ms
        if self._last_timestamp_ms is not None:
            expected = self._last_timestamp_ms + self._period_ms
            if timestamp_ms != expected:
                raise ValueError(f"expected timestamp {expected}, received {timestamp_ms}")

        heading_deg = normalize_heading_deg(imu.yaw_deg)
        if self._previous_encoder is None:
            self._state = PoseState(
                timestamp_ms,
                self._state.x_m,
                self._state.y_m,
                heading_deg,
                self._state.distance_m,
                self._state.anchor_id,
                self._state.drift_since_anchor_m,
            )
            self._previous_encoder = encoder
            self._last_timestamp_ms = timestamp_ms
            self._path.append(self._state)
            return self._state

        delta_left_ticks = encoder.left_ticks - self._previous_encoder.left_ticks
        delta_right_ticks = encoder.right_ticks - self._previous_encoder.right_ticks
        max_jump = self.config.max_tick_delta
        if max_jump is not None and (
            abs(delta_left_ticks) > max_jump or abs(delta_right_ticks) > max_jump
        ):
            raise ImplausibleTickJumpError(
                f"encoder jump exceeds {max_jump} ticks: "
                f"left={delta_left_ticks}, right={delta_right_ticks}"
            )

        left_m = self.config.geometry.ticks_to_distance_m(delta_left_ticks)
        right_m = self.config.geometry.ticks_to_distance_m(delta_right_ticks)
        centre_m = (left_m + right_m) / 2.0
        theta_rad = radians(heading_deg)
        x_m = self._state.x_m + centre_m * cos(theta_rad)
        y_m = self._state.y_m + centre_m * sin(theta_rad)
        distance_m = self._state.distance_m + abs(centre_m)
        drift_proxy_m = self._state.drift_since_anchor_m + abs(left_m - right_m) / 2.0
        self._state = PoseState(
            timestamp_ms,
            x_m,
            y_m,
            heading_deg,
            distance_m,
            self._state.anchor_id,
            drift_proxy_m,
        )
        self._previous_encoder = encoder
        self._last_timestamp_ms = timestamp_ms
        if distance_m - self._distance_at_last_path_point >= self.config.path_decimation_m:
            self._path.append(self._state)
            self._distance_at_last_path_point = distance_m
        return self._state

    def handle_command(
        self,
        command: str,
        landmark: Optional[LandmarkReference] = None,
        timestamp_ms: Optional[int] = None,
    ) -> Optional[LandmarkApplied]:
        """Handle only LANDMARK_SET; all drive commands are intentionally ignored."""

        if command != "LANDMARK_SET":
            return None
        if landmark is None:
            raise LandmarkReferenceRequiredError(
                "LANDMARK_SET requires an integration-supplied landmark reference"
            )
        correction_m = hypot(self._state.x_m - landmark.x_m, self._state.y_m - landmark.y_m)
        event = LandmarkApplied(
            timestamp_ms if timestamp_ms is not None else self._state.timestamp_ms,
            landmark.landmark_id,
            landmark.x_m,
            landmark.y_m,
            correction_m,
        )
        self._state = PoseState(
            self._state.timestamp_ms,
            landmark.x_m,
            landmark.y_m,
            self._state.heading_deg,
            self._state.distance_m,
            landmark.landmark_id,
            0.0,
        )
        return event
