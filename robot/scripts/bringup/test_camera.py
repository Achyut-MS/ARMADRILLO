#!/usr/bin/env python3
"""Camera bring-up check: verify a valid JPEG frame from the configured source.

    python -m robot.scripts.bringup.test_camera --config robot/config/asbuilt.yaml
"""

from __future__ import annotations

import argparse
import sys
from typing import Optional

from ...app import simulated
from ...camera.sources import TestPatternSource, open_source
from ...config.loader import ROBOT_DIR, load_config


def main(argv: Optional[list[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Capture one frame and check JPEG headers.")
    parser.add_argument("--config", default=str(ROBOT_DIR / "config" / "asbuilt.yaml"))
    args = parser.parse_args(argv)

    cfg = load_config(args.config)
    cam = cfg["camera"]
    sim = simulated(cfg, "camera")
    try:
        source = open_source(sim, cam["width"], cam["height"])
    except Exception as error:
        print(f"FAIL  Could not open camera (sim={sim}): {error}")
        return 1

    if not sim and isinstance(source, TestPatternSource):
        source.close()
        print("FAIL  Real camera requested but unavailable (fell back to TestPatternSource)")
        return 1

    try:
        frame = source.frame()
    except Exception as error:
        print(f"FAIL  Camera read failed: {error}")
        return 1
    finally:
        if hasattr(source, "close"):
            source.close()

    if not frame or not frame.startswith(b"\xff\xd8") or b"\xff\xd9" not in frame:
        print(f"FAIL  Invalid JPEG frame ({len(frame) if frame else 0} bytes)")
        return 1

    print(f"PASS  Camera captured valid JPEG frame ({len(frame)} bytes, sim={sim}).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
