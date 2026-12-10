#!/usr/bin/env python3
"""MQ-4 + PCF8591 bring-up: preheat countdown, clean-air baseline, and live volts.

    python -m robot.scripts.bringup.test_gas --config robot/config/asbuilt.yaml
"""

from __future__ import annotations

import argparse
import sys
import time
from typing import Optional

from ...app import build_gas
from ...config.loader import ROBOT_DIR, load_config


def main(argv: Optional[list[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Gas sensor preheat, baseline, and live volt check.")
    parser.add_argument("--config", default=str(ROBOT_DIR / "config" / "asbuilt.yaml"))
    parser.add_argument("--skip-preheat", action="store_true", help="skip waiting for preheat_s")
    parser.add_argument("--samples", type=int, default=10, help="live samples after baseline")
    parser.add_argument("--interval-s", type=float, default=0.5)
    args = parser.parse_args(argv)

    cfg = load_config(args.config)
    if args.skip_preheat:
        for entry in cfg["gas"]["sensors"]:
            entry["already_preheated"] = True

    monitor, adc = build_gas(cfg)
    if monitor is None:
        print("FAIL  Gas subsystem unavailable (check I2C 0x48 / config)")
        return 1

    try:
        print("Note: PCF8591 8-bit resolution is ~13 mV/step at AIN2 (~26 mV/step at MQ-4).")
        while not monitor.all_ready:
            rem = monitor.preheat_remaining_s()
            print(f"Preheating... {rem} s remaining (Ctrl+C to abort)")
            time.sleep(min(5.0, max(0.5, float(rem))))

        baseline_done = False
        for idx in range(args.samples + 10):
            values, hazards = monitor.read()
            if not values:
                print("FAIL  No gas readings returned.")
                return 1
            if monitor.baseline_set and not baseline_done:
                baseline_done = True
                print(f"Baseline captured: {values}")
            print(f"[{idx + 1}] {values} hazards={hazards}")
            if idx >= 10 and monitor.baseline_set:
                break
            time.sleep(args.interval_s)

        if not monitor.baseline_set:
            print("FAIL  Clean-air baseline did not complete.")
            return 1
        print("PASS  Gas sensor baseline and live voltage reads succeeded.")
        return 0
    finally:
        if hasattr(adc, "close"):
            adc.close()


if __name__ == "__main__":
    sys.exit(main())
