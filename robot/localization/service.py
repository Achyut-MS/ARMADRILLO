"""Runs Person 1's DeadReckoningEngine. No position is computed here."""

from __future__ import annotations

import json
import logging
import threading
from dataclasses import replace
from pathlib import Path
from typing import Callable, Mapping, Optional

from person1_localization.engine import (
    DeadReckoningEngine,
    EngineConfig,
    ImplausibleTickJumpError,
    LandmarkReference,
)
from person1_localization.models import EncoderSample, ImuSample, LandmarkApplied, PoseState
from person1_localization.sensors import EncoderInput, ImuInput

from ..gateway.server import epoch_ms

log = logging.getLogger(__name__)


def load_landmarks(path) -> dict[str, tuple[float, float]]:
    """Surveyed coordinates by id, in file order (the order along the pipe).

    Entries without coordinates are unsurveyed.
    """

    entries = json.loads(Path(path).read_text(encoding="utf-8"))["landmarks"]
    return {
        name: (float(entry["x_m"]), float(entry["y_m"]))
        for name, entry in entries.items()
        if entry.get("x_m") is not None and entry.get("y_m") is not None
    }


class LocalizationService:
    """Thread-safe wrapper: step() at the engine rate, landmark_set() on demand."""

    def __init__(
        self,
        config: EngineConfig,
        encoder: EncoderInput,
        imu: ImuInput,
        landmarks: Mapping[str, tuple[float, float]],
        clock_ms: Callable[[], int] = epoch_ms,
    ) -> None:
        self.period_s = 1.0 / config.update_rate_hz
        self._period_ms = 1000 // config.update_rate_hz
        self._engine = DeadReckoningEngine(config)
        self._encoder = encoder
        self._imu = imu
        self._landmarks = dict(landmarks)
        self._order = list(self._landmarks)
        self._next = 0  # index used by a LANDMARK_SET without an id
        self._ignored_count = 0
        self._last_ignored_reason: Optional[str] = None
        self._clock_ms = clock_ms
        self._lock = threading.Lock()
        # The engine demands an exact fixed-period grid, so it gets its own
        # sample times; published packets carry wall-clock time.
        self._sample_ms = clock_ms()
        self._offset = (0, 0)
        self._last: Optional[EncoderSample] = None

    @property
    def position(self) -> tuple[float, float]:
        state = self._engine.state
        return state.x_m, state.y_m

    @property
    def landmark_next_index(self) -> int:
        with self._lock:
            return self._next

    @property
    def landmark_total(self) -> int:
        return len(self._order)

    @property
    def landmark_ignored_count(self) -> int:
        with self._lock:
            return self._ignored_count

    @property
    def last_landmark_ignored(self) -> Optional[str]:
        with self._lock:
            return self._last_ignored_reason

    def step(self) -> PoseState:
        # Hardware reads stay outside the lock: only the engine needs it.
        now = self._sample_ms
        raw = self._encoder.read(now)
        imu: ImuSample = self._imu.read(now)
        with self._lock:
            sample = EncoderSample(
                now, raw.left_ticks - self._offset[0], raw.right_ticks - self._offset[1]
            )
            try:
                state = self._engine.update(sample, imu)
            except ImplausibleTickJumpError as error:
                # Without rebasing, every later sample would also be rejected.
                log.warning("encoder jump discarded: %s", error)
                self._offset = (
                    raw.left_ticks - self._last.left_ticks,
                    raw.right_ticks - self._last.right_ticks,
                )
                sample = EncoderSample(now, self._last.left_ticks, self._last.right_ticks)
                state = self._engine.update(sample, imu)
            self._last = sample
            self._sample_ms += self._period_ms
            return replace(state, timestamp_ms=self._clock_ms())

    def landmark_set(self, landmark_id: Optional[str]) -> Optional[LandmarkApplied]:
        """Without an id, apply the next surveyed landmark in listed order."""

        with self._lock:
            if landmark_id is None:
                if self._next >= len(self._order):
                    self._ignored_count += 1
                    self._last_ignored_reason = "no surveyed landmarks remaining"
                    log.warning("LANDMARK_SET ignored: no landmark left in the surveyed list")
                    return None
                landmark_id = self._order[self._next]
            elif landmark_id not in self._landmarks:
                self._ignored_count += 1
                self._last_ignored_reason = f"unknown landmark_id: {landmark_id!r}"
                log.warning("LANDMARK_SET ignored: %r is not a surveyed landmark", landmark_id)
                return None
            x_m, y_m = self._landmarks[landmark_id]
            event = self._engine.handle_command(
                "LANDMARK_SET",
                LandmarkReference(landmark_id, x_m, y_m),
                timestamp_ms=self._clock_ms(),
            )
            self._next = self._order.index(landmark_id) + 1
            self._last_ignored_reason = None
            log.info("landmark %s applied", landmark_id)
            return event

    def reset_landmarks(self) -> None:
        """Restart the sequential landmark pointer from the first surveyed landmark."""

        with self._lock:
            self._next = 0
            self._last_ignored_reason = None
            log.info("landmark sequence reset")
