"""Alias for Person 1's engine in Mapping/Localization (Mapping/ is not modified)."""

import os
from pathlib import Path

_source = Path(
    os.environ.get("ARMADRILLO_MAPPING_DIR")
    or Path(__file__).resolve().parents[3] / "Mapping"
) / "Localization"
if not (_source / "engine.py").is_file():
    raise ImportError(f"Person 1 engine not found at {_source}; set ARMADRILLO_MAPPING_DIR")

__path__ = [str(_source)]

from .engine import DeadReckoningEngine, EngineConfig, LandmarkReference  # noqa: E402
from .geometry import EncoderGeometry  # noqa: E402
from .models import EncoderSample, ImuSample, LandmarkApplied, PoseState  # noqa: E402
