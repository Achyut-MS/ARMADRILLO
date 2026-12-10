"""Checks for the as-built robot configuration."""

from robot.config.loader import ROBOT_DIR, load_config


def test_asbuilt_config_matches_wired_pins():
    cfg = load_config(ROBOT_DIR / "config" / "asbuilt.yaml")
    assert cfg["simulate_all"] is False
    assert cfg["motors"]["simulate"] is False
    assert cfg["motors"]["mode"] == "in_in"
    assert cfg["motors"]["left_channels"] == [{"in1": 12, "in2": 5}, {"in1": 13, "in2": 6}]
    assert cfg["motors"]["right_channels"] == [{"in1": 18, "in2": 16}, {"in1": 19, "in2": 20}]

    assert cfg["encoders"]["mode"] == "disabled"
    assert cfg["imu"]["model"] == "mpu6050"
    assert cfg["imu"]["address"] == 0x68
    assert cfg["imu"]["simulate"] is False

    assert cfg["gas"]["source"] == "pcf8591"
    assert cfg["gas"]["adc_address"] == 0x48
    methane = next(s for s in cfg["gas"]["sensors"] if s["name"] == "methane")
    h2s = next(s for s in cfg["gas"]["sensors"] if s["name"] == "h2s")
    assert methane["channel"] == 2
    assert methane["divider_ratio"] == 0.5
    assert h2s["fitted"] is False

    assert cfg["status_led"] == {"simulate": False, "red": 10, "green": 9, "blue": 11}
    assert cfg["drill"]["fitted"] is False
    assert cfg["drill"]["simulate"] is True
    assert cfg["battery"]["source"] is None
    assert cfg["camera"]["simulate"] is False
    assert cfg["localization"]["allow_sim_landmarks"] is False
