#!/usr/bin/env python3
"""Measure R0 in clean air. Run after preheat, same day and room as use.

Usage (from the repository root, service stopped):
    robot/.venv/bin/python -m robot.scripts.calibrate_gas methane
Then copy the printed r0_ohm into robot/config/robot.yaml.
"""

import sys
import time

from ..config.loader import load_config
from ..sensors.ads1115 import Ads1115
from ..sensors.gas import clean_air_r0


def main() -> None:
    cfg = load_config()
    gas = cfg["gas"]
    sensors = {entry["name"]: entry for entry in gas["sensors"]}
    if len(sys.argv) != 2 or sys.argv[1] not in sensors:
        sys.exit(f"usage: calibrate_gas {{{'|'.join(sensors)}}}")
    sensor = sensors[sys.argv[1]]
    needed = ("divider_ratio", "load_resistor_ohm", "clean_air_ratio")
    missing = [key for key in needed if sensor[key] is None]
    if missing:
        sys.exit(f"TBD in robot.yaml, fill in first: {', '.join(missing)}")

    from smbus2 import SMBus

    adc = Ads1115(SMBus(gas["i2c_bus"]), gas["adc_address"])
    samples = []
    for _ in range(50):
        samples.append(adc.read_volts(sensor["channel"]) / sensor["divider_ratio"])
        time.sleep(0.2)
    volts = sum(samples) / len(samples)
    r0 = clean_air_r0(volts, sensor["supply_v"], sensor["load_resistor_ohm"], sensor["clean_air_ratio"])
    print(f"mean output {volts:.3f} V (spread {max(samples) - min(samples):.3f} V)")
    print(f"r0_ohm: {r0:.0f}")


if __name__ == "__main__":
    main()
