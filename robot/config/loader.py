from pathlib import Path

import yaml

ROBOT_DIR = Path(__file__).resolve().parents[1]
DEFAULT_CONFIG = ROBOT_DIR / "config" / "robot.yaml"


def load_config(path=None) -> dict:
    """Load a robot YAML config (e.g. robot.yaml or asbuilt.yaml, supporting gas.source: pcf8591)."""

    return yaml.safe_load(Path(path or DEFAULT_CONFIG).read_text(encoding="utf-8"))


def resolve(path: str) -> Path:
    """Relative paths in the config are relative to robot/."""

    return ROBOT_DIR / path
