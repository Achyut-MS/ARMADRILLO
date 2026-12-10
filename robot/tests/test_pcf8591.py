"""Tests for the PCF8591 8-bit ADC driver and gas.source: pcf8591 integration."""

import pytest

from robot import app as robot_app
from robot.config.loader import ROBOT_DIR, load_config
from robot.sensors.pcf8591 import Pcf8591


class FakePcfBus:
    def __init__(self, responses):
        self._responses = list(responses)
        self.calls = []

    def read_byte_data(self, address: int, control: int) -> int:
        self.calls.append((address, control))
        return self._responses.pop(0)


def test_pcf8591_selects_ain2_discards_stale_byte_and_averages():
    # First byte (255) is stale from previous conversion and MUST be discarded.
    bus = FakePcfBus([255, 100, 104, 100, 104])
    adc = Pcf8591(bus, address=0x48, vref=3.3, samples=4)

    volts = adc.read_volts(2)

    assert bus.calls == [(0x48, 0x02)] * 5
    expected = (102.0 / 255.0) * 3.3
    assert volts == pytest.approx(expected, abs=1e-6)


def test_pcf8591_default_16_samples_and_full_scale():
    bus = FakePcfBus([0] + [128] * 16)
    adc = Pcf8591(bus)

    volts = adc.read_volts(2)

    assert len(bus.calls) == 17  # 1 stale discard + 16 averaged samples
    assert all(ctrl == 0x02 for _, ctrl in bus.calls)
    assert volts == pytest.approx((128.0 / 255.0) * 3.3, abs=1e-6)


def test_pcf8591_rejects_out_of_range_channel():
    adc = Pcf8591(FakePcfBus([]))
    with pytest.raises(ValueError):
        adc.read_volts(4)
    with pytest.raises(ValueError):
        adc.read_volts(-1)


def test_build_gas_with_pcf8591_does_not_claim_ppm_without_calibration(monkeypatch):
    bus = FakePcfBus([250] + [85] * 16)
    monkeypatch.setattr(robot_app, "_open_bus", lambda number: bus)

    cfg = load_config(ROBOT_DIR / "config" / "asbuilt.yaml")
    cfg["gas"]["sensors"][0]["already_preheated"] = True
    monitor, adc = robot_app.build_gas(cfg)

    assert isinstance(adc, Pcf8591)
    values, hazards = monitor.read()
    assert values["methane_v"] == pytest.approx(((85.0 / 255.0) * 3.3) / 0.5, abs=1e-3)
    assert "methane_ppm" not in values
    assert hazards == []
