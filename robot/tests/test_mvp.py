"""Support for the MVP parts: Glyph S3 gas reader, baseline alert, RGB status light."""

import os
import time

import pytest

from robot import app as robot_app
from robot.config.loader import ROBOT_DIR, load_config
from robot.sensors.gas import GasMonitor, GasSensor
from robot.sensors.glyph import GlyphAdc, parse_line
from robot.status_led import StatusLed

MVP = ROBOT_DIR / "config" / "mvp.yaml"


class Clock:
    now = 0.0

    def __call__(self):
        return self.now


def test_parse_line_accepts_only_complete_readings():
    assert parse_line("MQ4_MV 1250") == 1.25
    for bad in ("", "MQ4_MV", "MQ4_MV x", "MQ4_MV -1", "MQ4_MV 9999", "boot: ok"):
        assert parse_line(bad) is None


@pytest.mark.skipif(not hasattr(os, "openpty"), reason="needs os.openpty")
def test_glyph_reads_latest_value_from_a_serial_port():
    master, slave = os.openpty()
    adc = GlyphAdc(os.ttyname(slave))
    try:
        deadline = time.monotonic() + 2
        while time.monotonic() < deadline:  # the firmware sends continuously
            os.write(master, b"junk\nMQ4_MV 500\nMQ4_MV 750\n")
            try:
                if adc.read_volts(0) == 0.75:
                    break
            except OSError:
                pass
            time.sleep(0.02)
        assert adc.read_volts(0) == 0.75
        with pytest.raises(OSError):
            adc.read_volts(1)  # only the MQ-4 is wired to the Glyph
    finally:
        adc.close()
        os.close(master)
        os.close(slave)


def test_glyph_reading_goes_stale():
    clock = Clock()
    adc = GlyphAdc(None, clock=clock)
    with pytest.raises(OSError):
        adc.read_volts(0)  # nothing received yet
    adc.feed(b"MQ4_MV 4")
    adc.feed(b"00\n")  # a line split across reads
    assert adc.read_volts(0) == 0.4
    clock.now = 3.0
    with pytest.raises(OSError):
        adc.read_volts(0)


def baseline_monitor(volts, clock, **extra):
    sensor = GasSensor(
        "methane", "methane", 0, divider_ratio=0.5, load_resistor_ohm=0,
        alert_rise_v=0.3, baseline_samples=3, **extra,
    )
    return GasMonitor([sensor], lambda _: volts[0], clock=clock)


def test_alert_when_output_rises_above_clean_air_baseline():
    volts, clock = [0.2], Clock()  # ADC volts; sensor volts are double
    monitor = baseline_monitor(volts, clock, preheat_s=10)
    assert monitor.read()[1] == [] and not monitor.alerting
    clock.now = 11
    for _ in range(3):
        values, hazards = monitor.read()
        assert hazards == []
    assert values["methane_baseline_v"] == 0.4
    volts[0] = 0.3  # +0.2 V: below the threshold
    assert monitor.read()[1] == []
    volts[0] = 0.4  # +0.4 V
    hazards = monitor.read()[1]
    assert [(h.hazard_class, h.simulated) for h in hazards] == [("methane", False)]
    assert monitor.alerting and monitor.read()[1] == []  # reported once
    volts[0] = 0.2
    monitor.read()
    assert not monitor.alerting


class FakeLed:
    color = (0, 0, 0)
    closed = False

    def off(self):
        self.color = (0, 0, 0)

    def close(self):
        self.closed = True


def test_status_light_colours_and_priority():
    led = FakeLed()
    light = StatusLed(led)
    light.show(estop=False, gas_alert=False, driving=False)
    assert led.color == (0, 1, 0)
    light.show(estop=False, gas_alert=False, driving=True)
    assert led.color == (0, 0, 1)
    light.show(estop=False, gas_alert=True, driving=True)
    assert led.color == (1, 0, 0)
    light.show(estop=True, gas_alert=False, driving=False)
    assert led.color == (1, 0, 0)
    light.close()
    assert led.closed and led.color == (0, 0, 0)


def test_mvp_profile_matches_the_owned_parts():
    cfg = load_config(MVP)
    sim = {n: robot_app.simulated(cfg, n) for n in ("motors", "encoders", "imu", "gas", "camera")}
    # Motors stay simulated until the driver model and pins are checked.
    assert sim == {"motors": True, "encoders": True, "imu": False, "gas": False, "camera": False}
    assert cfg["imu"]["model"] == "mpu6050" and cfg["gas"]["source"] == "glyph"
    assert cfg["motors"]["mode"] == "in_in"
    assert len(cfg["motors"]["left_channels"]) == len(cfg["motors"]["right_channels"]) == 2
    assert robot_app.landmarks_for(cfg) == {}  # no made-up landmarks on the real robot


def test_unfitted_sensor_is_only_present_in_test_mode(monkeypatch):
    monkeypatch.setattr("robot.sensors.glyph.GlyphAdc", lambda port: GlyphAdc(None))
    cfg = load_config(MVP)
    monitor, adc = robot_app.build_gas(cfg)
    values, _ = monitor.read()
    assert not any(key.startswith("h2s") for key in values)
    cfg["gas"]["h2s_test_mode"] = True
    monitor, adc = robot_app.build_gas(cfg)
    values, _ = monitor.read()
    assert values["h2s_simulated"] is True
