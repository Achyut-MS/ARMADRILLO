"""MQ-4 / MQ-136 conversion, preheat gating, threshold hazards and H2S test mode.

Hazard confidence is a fixed configured value: a threshold trip is not an ML
probability (see robot/docs/contract-notes.md).
"""

from __future__ import annotations

import logging
import time
from dataclasses import dataclass
from typing import Callable, Optional

log = logging.getLogger(__name__)


@dataclass(frozen=True)
class GasSensor:
    name: str  # telemetry key prefix
    hazard_class: str
    channel: int
    divider_ratio: float  # ADC volts / sensor output volts
    load_resistor_ohm: float
    supply_v: float = 5.0
    r0_ohm: Optional[float] = None  # clean-air baseline from calibration
    curve_a: Optional[float] = None  # ppm = a * (Rs/R0) ** b
    curve_b: Optional[float] = None
    threshold_ppm: Optional[float] = None
    preheat_s: float = 0.0
    already_preheated: bool = False
    simulated: bool = False
    # Uncalibrated alert: sensor volts above the clean-air baseline, which is the
    # mean of the first `baseline_samples` readings after preheat.
    alert_rise_v: Optional[float] = None
    baseline_samples: int = 10


@dataclass(frozen=True)
class Hazard:
    hazard_class: str
    confidence: float
    simulated: bool


def sensor_resistance(volts: float, supply_v: float, load_ohm: float) -> Optional[float]:
    if not 0.0 < volts < supply_v:
        return None
    return load_ohm * (supply_v / volts - 1.0)


def clean_air_r0(volts: float, supply_v: float, load_ohm: float, clean_air_ratio: float) -> float:
    rs = sensor_resistance(volts, supply_v, load_ohm)
    if rs is None:
        raise ValueError(f"sensor output {volts:.3f} V is outside 0..{supply_v} V: check wiring")
    return rs / clean_air_ratio


def interpolate(curve, t: float) -> float:
    if t <= curve[0][0]:
        return curve[0][1]
    for (t0, v0), (t1, v1) in zip(curve, curve[1:]):
        if t <= t1:
            return v0 + (v1 - v0) * (t - t0) / (t1 - t0)
    return curve[-1][1]


class GasMonitor:
    """read() -> (telemetry values, newly tripped hazards)."""

    def __init__(
        self,
        sensors,
        read_adc_volts: Callable[[int], float],
        clock: Callable[[], float] = time.monotonic,
        confidence: float = 1.0,
        rearm_fraction: float = 0.8,
        test_modes: Optional[dict] = None,
    ) -> None:
        self._sensors = list(sensors)
        self._read_adc = read_adc_volts
        self._clock = clock
        self._confidence = confidence
        self._rearm_fraction = rearm_fraction
        self._test_modes = test_modes or {}
        self._started = clock()
        self._tripped: set[str] = set()
        self._baseline_readings: dict[str, list[float]] = {}

    @property
    def alerting(self) -> bool:
        return bool(self._tripped)

    @property
    def any_simulated(self) -> bool:
        return any(s.simulated or s.name in self._test_modes for s in self._sensors)

    def preheat_remaining_s(self) -> int:
        elapsed = self._clock() - self._started
        remaining = 0.0
        for sensor in self._sensors:
            if sensor.name in self._test_modes or sensor.already_preheated:
                continue
            remaining = max(remaining, sensor.preheat_s - elapsed)
        return round(remaining)

    @property
    def all_ready(self) -> bool:
        return self.preheat_remaining_s() == 0

    @property
    def baseline_set(self) -> bool:
        if not self._sensors:
            return False
        for sensor in self._sensors:
            if sensor.name in self._test_modes:
                continue
            if sensor.alert_rise_v is not None:
                if len(self._baseline_readings.get(sensor.name, [])) < sensor.baseline_samples:
                    return False
            elif sensor.r0_ohm is None:
                return False
        return True

    def rearm(self) -> None:
        """Report still-active hazards again (a new client has not seen them)."""

        self._tripped.clear()

    def read(self) -> tuple[dict, list[Hazard]]:
        values: dict = {}
        hazards: list[Hazard] = []
        for sensor in self._sensors:
            try:
                self._read_one(sensor, values, hazards)
            except Exception:
                log.exception("gas sensor %s read failed", sensor.name)
        return values, hazards

    def _read_one(self, sensor: GasSensor, values: dict, hazards: list) -> None:
        name = sensor.name
        elapsed = self._clock() - self._started
        test = self._test_modes.get(name)
        if test:
            volts = interpolate(test["curve"], elapsed % (test["curve"][-1][0] + 1))
            r0, a, b = test["r0_ohm"], test["curve_a"], test["curve_b"]
            threshold, remaining, simulated = test["threshold_ppm"], 0, True
        else:
            volts = self._read_adc(sensor.channel) / sensor.divider_ratio
            r0, a, b = sensor.r0_ohm, sensor.curve_a, sensor.curve_b
            threshold, simulated = sensor.threshold_ppm, sensor.simulated
            remaining = 0 if sensor.already_preheated else max(0, sensor.preheat_s - elapsed)

        values[f"{name}_v"] = round(volts, 4)
        if simulated:
            values[f"{name}_simulated"] = True
        if remaining:
            values[f"{name}_preheat_remaining_s"] = round(remaining)
            return
        if not test and sensor.alert_rise_v is not None:
            self._check_rise(sensor, volts, values, hazards)
            return
        rs = sensor_resistance(volts, sensor.supply_v, sensor.load_resistor_ohm)
        if rs is None or None in (r0, a, b):
            return
        ppm = a * (rs / r0) ** b
        values[f"{name}_ppm"] = round(ppm, 1)
        if threshold is not None:
            self._trip(sensor, ppm, threshold, simulated, hazards)

    def _check_rise(self, sensor: GasSensor, volts: float, values: dict, hazards: list) -> None:
        readings = self._baseline_readings.setdefault(sensor.name, [])
        if len(readings) < sensor.baseline_samples:
            readings.append(volts)
            if len(readings) < sensor.baseline_samples:
                return
        baseline = sum(readings) / len(readings)
        values[f"{sensor.name}_baseline_v"] = round(baseline, 4)
        self._trip(sensor, volts - baseline, sensor.alert_rise_v, sensor.simulated, hazards)

    def _trip(self, sensor, level: float, threshold: float, simulated: bool, hazards: list) -> None:
        if level >= threshold and sensor.name not in self._tripped:
            self._tripped.add(sensor.name)
            hazards.append(Hazard(sensor.hazard_class, self._confidence, simulated))
        elif level < threshold * self._rearm_fraction:
            self._tripped.discard(sensor.name)
