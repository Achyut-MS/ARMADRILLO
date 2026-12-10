from pathlib import Path

import yaml

ROBOT_DIR = Path(__file__).resolve().parents[1]
DEFAULT_CONFIG = ROBOT_DIR / "config" / "robot.yaml"
DEFAULT_CALIBRATION = ROBOT_DIR / "config" / "calibration.yaml"


def deep_merge(base: dict, override: dict) -> dict:
    """Recursively merge ``override`` into a copy of ``base``."""

    merged = dict(base)
    for key, value in override.items():
        if isinstance(value, dict) and isinstance(merged.get(key), dict):
            merged[key] = deep_merge(merged[key], value)
        else:
            merged[key] = value
    return merged


def load_config(path=None, calibration_path=None) -> dict:
    """Load a robot YAML config and overlay ``calibration.yaml`` if present."""

    cfg = yaml.safe_load(Path(path or DEFAULT_CONFIG).read_text(encoding="utf-8"))
    cal = Path(calibration_path) if calibration_path is not None else DEFAULT_CALIBRATION
    if cal.exists():
        overlay = yaml.safe_load(cal.read_text(encoding="utf-8")) or {}
        if isinstance(overlay, dict):
            cfg = deep_merge(cfg, overlay)
    return cfg


def resolve(path: str) -> Path:
    """Relative paths in the config are relative to robot/."""

    return ROBOT_DIR / path
