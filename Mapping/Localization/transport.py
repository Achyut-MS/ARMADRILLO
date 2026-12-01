"""Transport boundary and test transports."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Protocol


class PacketTransport(Protocol):
    def send(self, payload: str) -> None:
        """Send one serialized packet."""


class LoopbackTransport:
    """In-memory transport for unit tests and deterministic replay."""

    def __init__(self) -> None:
        self.payloads: list[str] = []

    def send(self, payload: str) -> None:
        self.payloads.append(payload)

    def packets(self) -> list[dict]:
        return [json.loads(payload) for payload in self.payloads]


class FileTransport:
    """NDJSON file transport mock; one frozen packet per line."""

    def __init__(self, path: str | Path) -> None:
        self.path = Path(path)
        self.path.parent.mkdir(parents=True, exist_ok=True)
        self.path.write_text("", encoding="utf-8")

    def send(self, payload: str) -> None:
        with self.path.open("a", encoding="utf-8", newline="\n") as handle:
            handle.write(payload)
            handle.write("\n")
