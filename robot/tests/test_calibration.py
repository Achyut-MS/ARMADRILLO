"""Tests for odometry calibration math, calibration.yaml overlay merge, and telemetry flag."""

import asyncio
import math

import pytest

from robot import app as robot_app
from robot.config.loader import ROBOT_DIR, load_config
from robot.scripts.bringup.calibrate_odometry import compute_calibration, main as calibrate_main, write_calibration
from robot.tests.helpers import Client


def test_compute_calibration_math():
    geom = compute_calibration(
        left_ticks=1000,
        right_ticks=1000,
        distance_m=1.0,
        wheel_radius_m=0.05,
        track_width_m=0.20,
    )
    assert geom["metres_per_tick"] == pytest.approx(0.001, abs=1e-7)
    expected_tpr = (2.0 * math.pi * 0.05) / 0.001
    assert geom["ticks_per_revolution"] == pytest.approx(expected_tpr, rel=1e-3)
    assert geom["track_width_m"] == 0.2


def test_calibration_yaml_merges_over_base_config(tmp_path):
    cal_file = tmp_path / "calibration.yaml"
    geom = compute_calibration(500, 500, 1.0, 0.04, 0.18)
    write_calibration(geom, cal_file)

    merged = load_config(ROBOT_DIR / "config" / "asbuilt.yaml", calibration_path=cal_file)
    assert merged["geometry"]["wheel_radius_m"] == pytest.approx(0.04)
    assert merged["geometry"]["track_width_m"] == pytest.approx(0.18)
    assert merged["geometry"]["ticks_per_revolution"] == geom["ticks_per_revolution"]
    # Other sections from asbuilt.yaml remain intact
    assert merged["gas"]["source"] == "pcf8591"


def test_cli_non_interactive_writes_calibration(tmp_path):
    cal_file = tmp_path / "calibration.yaml"
    rc = calibrate_main([
        "--config", str(ROBOT_DIR / "config" / "asbuilt.yaml"),
        "--output", str(cal_file),
        "--wheel-radius-m", "0.03",
        "--track-width-m", "0.16",
        "--left-ticks", "800",
        "--right-ticks", "820",
    ])
    assert rc == 0
    merged = load_config(ROBOT_DIR / "config" / "asbuilt.yaml", calibration_path=cal_file)
    assert merged["geometry"]["track_width_m"] == pytest.approx(0.16)
    assert merged["geometry"]["ticks_per_revolution"] > 0


def test_odometry_calibrated_telemetry_flag(tmp_path):
    async def run_with(cfg):
        cfg["gateway"].update(host="127.0.0.1", port=0, telemetry_rate_hz=10)
        cfg["paths"] = {"packet_log": str(tmp_path / "p.log"), "estop_latch": str(tmp_path / "latch")}
        app = robot_app.build(cfg)
        await app.start()
        try:
            client = await Client.connect(app.gateway.port)
            return await client.receive_type("telemetry")
        finally:
            await app.close()

    uncalibrated = load_config()
    t0 = asyncio.run(run_with(uncalibrated))["telemetry"]
    assert t0["odometry_calibrated"] == 0

    cal_file = tmp_path / "calibration.yaml"
    write_calibration(compute_calibration(500, 500, 1.0, 0.03, 0.15), cal_file)
    calibrated = load_config(calibration_path=cal_file)
    t1 = asyncio.run(run_with(calibrated))["telemetry"]
    assert t1["odometry_calibrated"] == 1
