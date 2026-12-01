"""ARMADRILLO robot-side software (Raspberry Pi 5)."""

import sys
from pathlib import Path

# Person 1's tests and docs import `person1_localization`, but the code lives in
# Mapping/Localization. The wrapper package in compat/ bridges the two names.
_COMPAT = str(Path(__file__).resolve().parent / "compat")
if _COMPAT not in sys.path:
    sys.path.insert(0, _COMPAT)
