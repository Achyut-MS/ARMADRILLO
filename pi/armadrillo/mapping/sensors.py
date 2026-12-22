"""Encoder and IMU input interfaces and adapters."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Callable, Iterable, Iterator, Protocol, Tuple

from .models import EncoderSample, ImuSample


class EncoderInput(Protocol):
    def read(self, timestamp_ms: int) -> EncoderSample:
        """Return cumulative left/right ticks for the requested sample time."""


class ImuInput(Protocol):
    def read(self, timestamp_ms: int) -> ImuSample:
        """Return yaw only for the requested sample time."""


class RealEncoderSource:
    """Adapter for a hardware reader supplied by the embedded integration."""

    def __init__(self, read_ticks: Callable[[], Tuple[int, int]]) -> None:
        self._read_ticks = read_ticks

    def read(self, timestamp_ms: int) -> EncoderSample:
        left_ticks, right_ticks = self._read_ticks()
        return EncoderSample(timestamp_ms, int(left_ticks), int(right_ticks))


class RealImuSource:
    """Adapter for a hardware yaw reader supplied by the embedded integration."""

    def __init__(self, read_yaw_deg: Callable[[], float]) -> None:
        self._read_yaw_deg = read_yaw_deg

    def read(self, timestamp_ms: int) -> ImuSample:
        return ImuSample(timestamp_ms, float(self._read_yaw_deg()))


@dataclass
class SimulatedEncoderSource:
    """Deterministic cumulative encoder stream."""

    samples: Iterable[EncoderSample]

    def __post_init__(self) -> None:
        self._iterator: Iterator[EncoderSample] = iter(self.samples)

    def read(self, timestamp_ms: int) -> EncoderSample:
        sample = next(self._iterator)
        if sample.timestamp_ms != timestamp_ms:
            raise ValueError(
                f"encoder timestamp {sample.timestamp_ms} does not match {timestamp_ms}"
            )
        return sample


@dataclass
class SimulatedImuSource:
    """Deterministic yaw stream."""

    samples: Iterable[ImuSample]

    def __post_init__(self) -> None:
        self._iterator: Iterator[ImuSample] = iter(self.samples)

    def read(self, timestamp_ms: int) -> ImuSample:
        sample = next(self._iterator)
        if sample.timestamp_ms != timestamp_ms:
            raise ValueError(
                f"IMU timestamp {sample.timestamp_ms} does not match {timestamp_ms}"
            )
        return sample
