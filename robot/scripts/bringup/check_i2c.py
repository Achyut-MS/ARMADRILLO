#!/usr/bin/env python3
"""Check I2C bus 1 for the as-built MPU-6050 (0x68) and PCF8591 (0x48).

    python -m robot.scripts.bringup.check_i2c [--bus 1]
"""

from __future__ import annotations

import argparse
import sys
from typing import Iterable, Optional

EXPECTED_DEVICES = {
    0x68: "MPU-6050 IMU",
    0x48: "PCF8591 8-bit ADC",
}


def probe_i2c(bus, expected: dict[int, str] = EXPECTED_DEVICES) -> tuple[bool, list[str]]:
    lines = []
    ok = True
    for addr, name in expected.items():
        try:
            if addr == 0x68:
                who = bus.read_byte_data(addr, 0x75)
                if who != 0x68:
                    lines.append(f"FAIL  0x{addr:02x} ({name}): WHO_AM_I=0x{who:02x}, expected 0x68")
                    ok = False
                else:
                    lines.append(f"PASS  0x{addr:02x} ({name}): detected (WHO_AM_I=0x68)")
            else:
                bus.read_byte(addr)
                lines.append(f"PASS  0x{addr:02x} ({name}): ACK")
        except OSError as error:
            lines.append(f"FAIL  0x{addr:02x} ({name}): not found ({error})")
            ok = False
    return ok, lines


def main(argv: Optional[list[str]] = None, bus_factory=None) -> int:
    parser = argparse.ArgumentParser(description="Verify I2C devices 0x68 and 0x48.")
    parser.add_argument("--bus", type=int, default=1)
    args = parser.parse_args(argv)

    try:
        if bus_factory is None:
            from smbus2 import SMBus

            bus_factory = SMBus
        bus = bus_factory(args.bus)
    except Exception as error:
        print(f"FAIL  Could not open I2C bus {args.bus}: {error}")
        return 1

    try:
        ok, lines = probe_i2c(bus)
    finally:
        if hasattr(bus, "close"):
            bus.close()

    for line in lines:
        print(line)
    print("PASS  All expected I2C devices responded." if ok else "FAIL  Missing expected I2C device(s).")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
