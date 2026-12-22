"""Deterministic trajectories and golden packet export."""

from __future__ import annotations

import json
from dataclasses import dataclass
from math import cos, hypot, radians, sin
from pathlib import Path
from typing import Optional

from .engine import DeadReckoningEngine, EngineConfig, LandmarkReference
from .geometry import EncoderGeometry
from .models import EncoderSample, ImuSample, PoseState
from .publisher import PacketPublisher
from .sensors import SimulatedEncoderSource, SimulatedImuSource
from .transport import LoopbackTransport


BASE_TIMESTAMP_MS = 1720000000000
SAMPLE_PERIOD_MS = 100


@dataclass(frozen=True)
class TrajectoryStep:
    left_delta_ticks: int
    right_delta_ticks: int
    yaw_deg: float
    landmark: Optional[LandmarkReference] = None


@dataclass(frozen=True)
class Trajectory:
    name: str
    steps: tuple[TrajectoryStep, ...]
    truth_final_x_m: float
    truth_final_y_m: float
    truth_final_heading_deg: float
    truth_centres_m: tuple[float, ...]
    truth_yaws_deg: tuple[float, ...]


@dataclass(frozen=True)
class SimulationResult:
    trajectory: Trajectory
    final_state: PoseState
    packets: tuple[dict, ...]
    measured_drift_m: float
    final_position_error_m: float


def fixture_config() -> EngineConfig:
    """Fixture-only TBD-3 geometry: one tick is exactly 1 mm by construction."""

    return EngineConfig(
        geometry=EncoderGeometry(
            wheel_radius_m=0.15915494309189535,
            ticks_per_revolution=1000,
            track_width_m=0.30,
        ),
        update_rate_hz=10,
        max_tick_delta=1000,
        path_decimation_m=0.05,
    )


def trajectories() -> tuple[Trajectory, ...]:
    return (
        Trajectory(
            "straight_line",
            tuple(TrajectoryStep(100, 100, 0.0) for _ in range(5)),
            0.5,
            0.0,
            0.0,
            (0.1, 0.1, 0.1, 0.1, 0.1),
            (0.0, 0.0, 0.0, 0.0, 0.0),
        ),
        Trajectory(
            "ninety_degree_turn",
            (
                TrajectoryStep(100, 100, 0.0),
                TrajectoryStep(100, 100, 0.0),
                TrajectoryStep(100, 104, 90.0),
                TrajectoryStep(100, 104, 90.0),
            ),
            0.2,
            0.2,
            90.0,
            (0.1, 0.1, 0.1, 0.1),
            (0.0, 0.0, 90.0, 90.0),
        ),
        Trajectory(
            "s_turn",
            (
                TrajectoryStep(100, 100, 0.0),
                TrajectoryStep(100, 104, 45.0),
                TrajectoryStep(104, 100, 315.0),
                TrajectoryStep(100, 100, 315.0),
            ),
            0.3121320343559643,
            -0.07071067811865475,
            315.0,
            (0.1, 0.1, 0.1, 0.1),
            (0.0, 45.0, 315.0, 315.0),
        ),
        Trajectory(
            "stop_start",
            (
                TrajectoryStep(100, 100, 0.0),
                TrajectoryStep(100, 100, 0.0),
                TrajectoryStep(0, 0, 0.0),
                TrajectoryStep(0, 0, 0.0),
                TrajectoryStep(100, 100, 0.0),
                TrajectoryStep(100, 100, 0.0),
            ),
            0.4,
            0.0,
            0.0,
            (0.1, 0.1, 0.0, 0.0, 0.1, 0.1),
            (0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
        ),
        Trajectory(
            "landmark_reset",
            (
                TrajectoryStep(100, 100, 0.0),
                TrajectoryStep(100, 104, 0.0),
                TrajectoryStep(
                    100,
                    104,
                    90.0,
                    LandmarkReference("LM-01", 0.2, 0.1),
                ),
            ),
            0.2,
            0.1,
            90.0,
            (0.1, 0.1, 0.1),
            (0.0, 0.0, 90.0),
        ),
    )


def run_trajectory(trajectory: Trajectory) -> SimulationResult:
    config = fixture_config()
    engine = DeadReckoningEngine(config)
    transport = LoopbackTransport()
    publisher = PacketPublisher(transport)

    encoder_samples: list[EncoderSample] = [EncoderSample(BASE_TIMESTAMP_MS, 0, 0)]
    imu_samples: list[ImuSample] = [ImuSample(BASE_TIMESTAMP_MS, 0.0)]
    left_ticks = 0
    right_ticks = 0
    for index, step in enumerate(trajectory.steps, start=1):
        left_ticks += step.left_delta_ticks
        right_ticks += step.right_delta_ticks
        timestamp_ms = BASE_TIMESTAMP_MS + index * SAMPLE_PERIOD_MS
        encoder_samples.append(EncoderSample(timestamp_ms, left_ticks, right_ticks))
        imu_samples.append(ImuSample(timestamp_ms, step.yaw_deg))

    encoder = SimulatedEncoderSource(encoder_samples)
    imu = SimulatedImuSource(imu_samples)
    truth_x_m = 0.0
    truth_y_m = 0.0
    maximum_position_error_m = 0.0
    for index in range(len(encoder_samples)):
        timestamp_ms = BASE_TIMESTAMP_MS + index * SAMPLE_PERIOD_MS
        state = engine.update(encoder.read(timestamp_ms), imu.read(timestamp_ms))
        step = trajectory.steps[index - 1] if index > 0 else None
        if step is not None:
            truth_index = index - 1
            truth_theta = trajectory.truth_yaws_deg[truth_index]
            truth_x_m += trajectory.truth_centres_m[truth_index] * cos(radians(truth_theta))
            truth_y_m += trajectory.truth_centres_m[truth_index] * sin(radians(truth_theta))
            maximum_position_error_m = max(
                maximum_position_error_m,
                hypot(state.x_m - truth_x_m, state.y_m - truth_y_m),
            )
            if step.landmark is not None:
                event = engine.handle_command(
                    "LANDMARK_SET", step.landmark, timestamp_ms=timestamp_ms
                )
                if event is None:
                    raise RuntimeError("LANDMARK_SET did not produce an event")
                publisher.publish_landmark_applied(event)
                state = engine.state
                truth_x_m = step.landmark.x_m
                truth_y_m = step.landmark.y_m
                maximum_position_error_m = max(
                    maximum_position_error_m,
                    hypot(state.x_m - truth_x_m, state.y_m - truth_y_m),
                )
        publisher.publish_state(state)

    final_state = engine.state
    final_error = ((final_state.x_m - trajectory.truth_final_x_m) ** 2 +
                   (final_state.y_m - trajectory.truth_final_y_m) ** 2) ** 0.5
    return SimulationResult(
        trajectory,
        final_state,
        tuple(transport.packets()),
        maximum_position_error_m,
        final_error,
    )


def export_golden_sessions(output_dir: str | Path) -> dict[str, SimulationResult]:
    output_path = Path(output_dir)
    output_path.mkdir(parents=True, exist_ok=True)
    results: dict[str, SimulationResult] = {}
    report: list[dict[str, object]] = []
    for trajectory in trajectories():
        result = run_trajectory(trajectory)
        results[trajectory.name] = result
        (output_path / f"{trajectory.name}.json").write_text(
            json.dumps(list(result.packets), indent=2, ensure_ascii=True) + "\n",
            encoding="utf-8",
        )
        report.append(
            {
                "trajectory": trajectory.name,
                "drift_m": result.measured_drift_m,
                "final_position_error_m": result.final_position_error_m,
                "measurement_definition": (
                    "Maximum Euclidean position difference observed during the session between "
                    "the simulated sensor estimate and the hand-defined truth path; landmark "
                    "truth is re-anchored at the supplied reference"
                ),
            }
        )
    (output_path / "drift_report.json").write_text(
        json.dumps(report, indent=2, ensure_ascii=True) + "\n", encoding="utf-8"
    )
    return results
