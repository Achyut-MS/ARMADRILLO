#!/usr/bin/env python3
"""Per-belt motor bring-up: pulses each of the 4 belt motors alone at 20% for 1 s.

SAFETY:
- REQUIRES --wheels-lifted (exits non-zero without it).
- Requires typing 'KILL SWITCH READY' before energising any motor.

    python -m robot.scripts.bringup.test_motors --config robot/config/asbuilt.yaml --wheels-lifted
"""

from __future__ import annotations

import argparse
import sys
import time
from typing import Optional

from ...config.loader import ROBOT_DIR, load_config

CONFIRM_PHRASE = "KILL SWITCH READY"
BELT_LABELS = [
    ("left_channels", 0, "left-front"),
    ("left_channels", 1, "left-rear"),
    ("right_channels", 0, "right-front"),
    ("right_channels", 1, "right-rear"),
]


def _pulse_single_channel(channel: dict, mode: str, duty: float, duration_s: float) -> None:
    from gpiozero import Motor, PhaseEnableMotor
    from gpiozero.pins.lgpio import LGPIOFactory

    factory = LGPIOFactory()
    sign = -1.0 if channel.get("invert") else 1.0
    if mode == "phase_enable":
        dev = PhaseEnableMotor(channel["dir"], channel["pwm"], pwm=True, pin_factory=factory)
    else:
        dev = Motor(channel["in1"], channel["in2"], pwm=True, pin_factory=factory)
    try:
        value = duty * sign
        if value > 0:
            dev.forward(value)
        else:
            dev.backward(-value)
        time.sleep(duration_s)
    finally:
        dev.stop()
        dev.close()


def main(
    argv: Optional[list[str]] = None,
    input_fn=input,
    pulse_fn=_pulse_single_channel,
) -> int:
    parser = argparse.ArgumentParser(description="Pulse each belt motor individually at 20% for 1 s.")
    parser.add_argument("--config", default=str(ROBOT_DIR / "config" / "asbuilt.yaml"))
    parser.add_argument("--wheels-lifted", action="store_true", help="REQUIRED: tracks are off the ground")
    parser.add_argument("--duty", type=float, default=0.20)
    parser.add_argument("--duration-s", type=float, default=1.0)
    args = parser.parse_args(argv)

    if not args.wheels_lifted:
        print("FAIL  Refusing to run motors without --wheels-lifted (lift all 4 belts off the ground first).")
        return 2

    reply = input_fn(f"Type '{CONFIRM_PHRASE}' to confirm the physical kill switch is within reach: ").strip()
    if reply != CONFIRM_PHRASE:
        print("FAIL  Confirmation phrase did not match; aborting without energising motors.")
        return 1

    cfg = load_config(args.config)
    motors = cfg["motors"]
    mode = motors["mode"]
    inverted_needed = []

    for side_key, idx, label in BELT_LABELS:
        channels = motors[side_key]
        if idx >= len(channels):
            print(f"FAIL  Missing {label} entry in motors.{side_key}")
            return 1
        channel = channels[idx]
        print(f"Pulsing {label} ({side_key}[{idx}]={channel}) at {args.duty * 100:.0f}% for {args.duration_s:.1f}s...")
        pulse_fn(channel, mode, args.duty, args.duration_s)
        ans = input_fn(f"Did {label} move FORWARD? [y/n]: ").strip().lower()
        if ans == "n":
            inverted_needed.append((side_key, idx, label))
        elif ans != "y":
            print(f"FAIL  Unexpected answer {ans!r} for {label}")
            return 1

    if inverted_needed:
        print("Set `invert: true` on these belt entries:")
        for side_key, idx, label in inverted_needed:
            print(f"  motors.{side_key}[{idx}] ({label}): invert: true")
        print("FAIL  Motor direction adjustments required (see invert flags above).")
        return 1

    print("PASS  All four belt motors pulsed forward as configured.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
