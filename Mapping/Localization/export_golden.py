"""Regenerate the golden packet sessions."""

from pathlib import Path

from .simulator import export_golden_sessions


if __name__ == "__main__":
    export_golden_sessions(Path(__file__).resolve().parent.parent / "golden_sessions")
