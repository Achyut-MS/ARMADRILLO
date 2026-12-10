#!/usr/bin/env python3
"""Odometry calibration over a measured 1.000 m floor run.

Writes robot/config/calibration.yaml so load_config() merges geometry values
over the base configuration without editing robot.yaml/asbuilt.yaml by hand.

    python -m robot.scripts.bringup.calibrate_odometry --config robot/config/asbuilt.yaml
"""

from __future__ import annotations

import argparse
import math
import sys
from pathlib import Path
from typing import Optional

import yaml

from ...config.loader import DEFAULT_CALIBRATION, ROBOT_DIR, load_config
from ...motors.base import MotorController
from ...sensors.encoders import QuadratureEncoders, SingleChannelEncoders, encoder_mode


def compute_calibration(
    left_ticks: int,
    right_ticks: int,
    distance_m: float,
    wheel_radius_m: float,
    track_width_m: float,
) -> dict:
    """Compute metres_per_tick and ticks_per_revolution from a floor run."""

    if distance_m <= 0:
        raise ValueError("distance_m must be > 0")
    if wheel_radius_m <= 0:
        raise ValueError("wheel_radius_m must be > 0")
    if track_width_m <= 0:
        raise ValueError("track_width_m must be > 0")

    mean_ticks = (abs(left_ticks) + abs(right_ticks)) / 2.0
    if mean_ticks <= 0:
        raise ValueError("encoder ticks did not change over the calibration run")

    metres_per_tick = distance_m / mean_ticks
    circumference_m = 2.0 * math.pi * wheel_radius_m
    ticks_per_revolution = circumference_m / metres_per_tick
    return {
        "wheel_radius_m": round(float(wheel_radius_m), 6),
        "ticks_per_revolution": round(float(ticks_per_revolution), 3),
        "track_width_m": round(float(track_width_m), 6),
        "metres_per_tick": round(float(metres_per_tick), 8),
        "calibrated_distance_m": round(float(distance_m), 4),
        "calibrated_mean_ticks": round(float(mean_ticks), 2),
    }


def write_calibration(geometry: dict, path: Path = DEFAULT_CALIBRATION) -> Path:
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    payload = {"geometry": geometry}
    path.write_text(yaml.safe_dump(payload, sort_keys=False), encoding="utf-8")
    return path


def _open_encoder_reader(cfg: dict):
    mode = encoder_mode(cfg)
    enc = cfg["encoders"]
    if mode == "quadrature":
        return QuadratureEncoders(enc["left"], enc["right"], debounce_s=float(enc.get("debounce_s", 0.0)))
    if mode == "single_channel":
        return SingleChannelEncoders(
            enc["left"],
            enc["right"],
            lambda: (1.0, 1.0),
            debounce_s=float(enc.get("debounce_s", 0.002)),
        )
    raise RuntimeError(f"cannot calibrate encoders in mode {mode!r}")


def main(argv: Optional[list[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Calibrate 4-belt odometry over a 1.000 m floor mark.")
    parser.add_argument("--config", default=str(ROBOT_DIR / "config" / "asbuilt.yaml"))
    parser.add_argument("--output", default=str(DEFAULT_CALIBRATION))
    parser.add_argument("--distance-m", type=float, default=1.000)
    parser.add_argument("--wheel-radius-m", type=float, default=None)
    parser.add_argument("--track-width-m", type=float, default=None)
    parser.add_argument("--left-ticks", type=int, default=None, help="non-interactive override")
    parser.add_argument("--right-ticks", type=int, default=None, help="non-interactive override")
    args = parser.parse_args(argv)

    cfg = load_config(args.config, calibration_path=Path(args.output))
    radius = args.wheel_radius_m or cfg["geometry"].get("wheel_radius_m")
    track_width = args.track_width_m or cfg["geometry"].get("track_width_m")
    if radius is None:
        radius = float(input("Enter effective drive-sprocket/belt radius in metres (e.g. 0.03): "))
    if track_width is None:
        track_width = float(input("Enter belt-centre to belt-centre track width in metres (e.g. 0.18): "))

    if args.left_ticks is not None and args.right_ticks is not None:
        left_delta, right_delta = args.left_ticks, args.right_ticks
    else:
        reader = _open_encoder_reader(cfg)
        try:
            input(f"Mark exactly {args.distance_m:.3f} m on the floor, place robot at start, and press Enter...")
            start_l, start_r = reader.read_ticks()
            input(f"Move robot forward exactly {args.distance_m:.3f} m, then press Enter...")
            end_l, end_r = reader.read_ticks()
            left_delta, right_delta = end_l - start_l, end_r - start_r
        finally:
            reader.close()

    try:
        geometry = compute_calibration(left_delta, right_delta, args.distance_m, radius, track_width)
    except ValueError as error:
        print(f"FAIL  {error}")
        return 1

    out = write_calibration(geometry, Path(args.output))
    print(f"PASS  Saved {out}: {geometry}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
