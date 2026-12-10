"""Tests for honesty telemetry flags and SIM landmark gating."""

import asyncio

from robot import app as robot_app
from robot.config.loader import ROBOT_DIR, load_config
from robot.tests.helpers import Client


def test_sim_landmarks_require_both_simulated_encoders_and_allow_flag():
    cfg = load_config()
    assert "SIM-01" in robot_app.landmarks_for(cfg)

    cfg_disallowed = load_config()
    cfg_disallowed["localization"]["allow_sim_landmarks"] = False
    assert "SIM-01" not in robot_app.landmarks_for(cfg_disallowed)

    asbuilt = load_config(ROBOT_DIR / "config" / "asbuilt.yaml")
    assert "SIM-01" not in robot_app.landmarks_for(asbuilt)


def test_honesty_telemetry_flags_present_and_accurate(tmp_path):
    async def body():
        cfg = load_config()
        cfg["gateway"].update(host="127.0.0.1", port=0, telemetry_rate_hz=10)
        cfg["paths"] = {"packet_log": str(tmp_path / "p.log"), "estop_latch": str(tmp_path / "latch")}
        cfg["drill"]["fitted"] = False

        app = robot_app.build(cfg)
        await app.start()
        try:
            client = await Client.connect(app.gateway.port)
            return await client.receive_type("telemetry")
        finally:
            await app.close()

    t = asyncio.run(body())["telemetry"]
    expected_keys = {
        "odometry_mode",
        "odometry_calibrated",
        "odometry_ok",
        "odometry_simulated",
        "imu_simulated",
        "gas_simulated",
        "gas_ready",
        "gas_preheat_remaining_s",
        "gas_baseline_set",
        "drill_fitted",
        "estop_latched",
        "uptime_s",
        "motors_state",
        "watchdog_trips",
        "encoder_mismatch",
        "encoder_stalled",
    }
    assert expected_keys <= set(t)
    assert t["odometry_mode"] == "simulated"
    assert t["odometry_simulated"] is True
    assert t["odometry_calibrated"] == 0
    assert t["odometry_ok"] == 1
    assert t["imu_simulated"] is True
    assert t["gas_simulated"] is True
    assert t["drill_fitted"] == 0
    assert t["estop_latched"] is False
    assert t["motors_state"] == "idle"
    assert t["watchdog_trips"] == 0
