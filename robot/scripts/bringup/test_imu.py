#!/usr/bin/env python3
"""MPU-6050 bring-up: 3 s gyro bias calibration, left-turn sign check, and 2-min drift log.

    python -m robot.scripts.bringup.test_imu --config robot/config/asbuilt.yaml
"""

from __future__ import annotations

import argparse
import sys
import time
from typing import Optional

from ...config.loader import ROBOT_DIR, load_config
from ...sensors.imu import Mpu6050, YawReference


def _signed_delta_deg(before: float, after: float) -> float:
    return ((after - before + 180.0) % 360.0) - 180.0


def main(argv: Optional[list[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Bring-up check for MPU-6050 yaw direction and drift.")
    parser.add_argument("--config", default=str(ROBOT_DIR / "config" / "asbuilt.yaml"))
    parser.add_argument("--drift-seconds", type=int, default=120)
    args = parser.parse_args(argv)

    cfg = load_config(args.config)
    imu_cfg = cfg["imu"]
    address = 0x68 if imu_cfg.get("address") is None else imu_cfg["address"]
    spread = float(imu_cfg.get("max_calibration_spread_deg_s", 2.0))

    print("Keep the robot completely still for 3 s MPU-6050 gyro bias calibration...")
    try:
        from smbus2 import SMBus

        bus = SMBus(imu_cfg.get("i2c_bus", 1))
        device = Mpu6050(bus, address=address, max_calibration_spread_deg_s=spread)
    except Exception as error:
        print(f"FAIL  MPU-6050 init/calibration failed: {error}")
        return 1

    yaw_ref = YawReference(device.read_yaw_deg, invert=bool(imu_cfg.get("invert", False)))
    try:
        start_yaw = yaw_ref()
        print(f"Initial yaw: {start_yaw:.2f} deg (invert={bool(imu_cfg.get('invert', False))})")
        input("Turn the robot LEFT (counter-clockwise from above) by ~45-90 deg, then press Enter...")
        after_yaw = yaw_ref()
        delta = _signed_delta_deg(start_yaw, after_yaw)
        print(f"Yaw after left turn: {after_yaw:.2f} deg (signed change {delta:+.2f} deg)")
        if delta <= 5.0:
            print("FAIL  Heading did not increase on left turn! Set `imu.invert: true` in config and re-run.")
            return 1
        print("PASS  Left turn increased heading.")

        if args.drift_seconds > 0:
            print(f"Place the robot still to log stationary drift for {args.drift_seconds} s...")
            base = yaw_ref()
            for elapsed in range(1, args.drift_seconds + 1):
                time.sleep(1.0)
                cur = yaw_ref()
                if elapsed % 10 == 0 or elapsed == args.drift_seconds:
                    print(f"  t={elapsed:3d}s  yaw={cur:7.2f} deg  drift={_signed_delta_deg(base, cur):+.2f} deg")
        print("PASS  MPU-6050 bring-up check complete.")
        return 0
    finally:
        device.close()


if __name__ == "__main__":
    sys.exit(main())
