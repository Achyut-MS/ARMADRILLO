#!/usr/bin/env python3
"""Hand-spin encoder bring-up: read each belt's counts, direction, and mismatch.

    python -m robot.scripts.bringup.test_encoders --config robot/config/asbuilt.yaml
"""

from __future__ import annotations

import argparse
import sys
from typing import Optional

from ...config.loader import ROBOT_DIR, load_config
from ...sensors.encoders import FourBeltDiagnostics, QuadratureEncoders, SingleChannelEncoders, encoder_mode


def main(argv: Optional[list[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Spin each belt by hand and check encoder counts.")
    parser.add_argument("--config", default=str(ROBOT_DIR / "config" / "asbuilt.yaml"))
    args = parser.parse_args(argv)

    cfg = load_config(args.config)
    mode = encoder_mode(cfg)
    if mode in ("disabled", "simulated"):
        print(f"FAIL  encoders.mode is {mode!r}; set quadrature or single_channel in config first.")
        return 1

    enc = cfg["encoders"]
    if mode == "quadrature":
        reader = QuadratureEncoders(enc["left"], enc["right"], debounce_s=float(enc.get("debounce_s", 0.0)))
    else:
        reader = SingleChannelEncoders(
            enc["left"], enc["right"], lambda: (1.0, 1.0), debounce_s=float(enc.get("debounce_s", 0.002))
        )

    diag = FourBeltDiagnostics(
        reader.read_belt_ticks,
        lambda: (1.0, 1.0),
        mismatch_threshold=float(enc.get("mismatch_threshold", 0.25)),
        stall_timeout_s=float(enc.get("stall_timeout_s", 1.0)),
    )

    labels = [("left-front", 0, 0), ("left-rear", 0, 1), ("right-front", 1, 0), ("right-rear", 1, 1)]
    try:
        for name, side_idx, belt_idx in labels:
            before = reader.read_belt_ticks()
            input(f"Spin {name} FORWARD by hand, then press Enter...")
            after = reader.read_belt_ticks()
            diag.read_ticks()
            delta = after[side_idx][belt_idx] - before[side_idx][belt_idx]
            print(f"  {name}: delta={delta} counts={after} mismatch={diag.encoder_mismatch}")
            if delta <= 0:
                print(f"FAIL  {name} delta was {delta} (expected > 0; check wiring or set invert: true)")
                return 1
        print("PASS  All four belt encoders reported positive forward ticks.")
        return 0
    finally:
        reader.close()


if __name__ == "__main__":
    sys.exit(main())
