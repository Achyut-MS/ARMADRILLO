"""Robot-to-app packet serialization."""

from __future__ import annotations

import json
from typing import Any

from .models import LandmarkApplied, PoseState
from .transport import PacketTransport


class PacketPublisher:
    """Serialize only the frozen Section 6 state and event packet shapes."""

    def __init__(self, transport: PacketTransport, schema_version: int = 1) -> None:
        if schema_version != 1:
            raise ValueError("only frozen schema version 1 is supported")
        self.transport = transport
        self.schema_version = schema_version
        self._sequence = 0

    @property
    def next_sequence(self) -> int:
        return self._sequence

    def _send(self, packet: dict[str, Any]) -> dict[str, Any]:
        payload = json.dumps(packet, ensure_ascii=True, separators=(",", ":"), allow_nan=False)
        self.transport.send(payload)
        self._sequence += 1
        return packet

    def publish_state(self, state: PoseState) -> dict[str, Any]:
        return self._send(
            {
                "v": self.schema_version,
                "type": "state",
                "sequence": self._sequence,
                "timestamp_ms": state.timestamp_ms,
                "position": {"x_m": state.x_m, "y_m": state.y_m},
                "heading_deg": state.heading_deg,
                "distance_m": state.distance_m,
                "anchor_id": state.anchor_id,
                "drift_since_anchor_m": state.drift_since_anchor_m,
            }
        )

    def publish_landmark_applied(self, event: LandmarkApplied) -> dict[str, Any]:
        return self._send(
            {
                "v": self.schema_version,
                "type": "event",
                "sequence": self._sequence,
                "timestamp_ms": event.timestamp_ms,
                "event": {
                    "name": "landmark_applied",
                    "id": event.landmark_id,
                    "x_m": event.x_m,
                    "y_m": event.y_m,
                    "correction_m": event.correction_m,
                },
            }
        )
