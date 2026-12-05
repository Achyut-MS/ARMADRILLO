"""Command parsing and robot->app packet shapes (Mapping Split Rev 2 section 6).

state and landmark_applied are serialised by Person 1's PacketPublisher so the
field names cannot drift. The gateway overrides only `sequence`, which is shared
by all four packet types.
"""

from __future__ import annotations

import json
from dataclasses import dataclass
from typing import Mapping, Optional

from person1_localization.publisher import PacketPublisher

DRIVE_COMMANDS = ("FORWARD", "REVERSE", "LEFT", "RIGHT")
STOP_COMMANDS = ("STOP", "ESTOP")
AUX_COMMANDS = ("DRILL_ON", "DRILL_OFF", "LED_ON", "LED_OFF")
COMMANDS = DRIVE_COMMANDS + STOP_COMMANDS + AUX_COMMANDS + ("LANDMARK_SET", "LANDMARK_RESET")


class RejectedCommand(ValueError):
    pass


@dataclass(frozen=True)
class Command:
    name: str
    landmark_id: Optional[str] = None


def parse_command(line: str) -> Command:
    try:
        packet = json.loads(line)
    except ValueError as error:
        raise RejectedCommand(f"not JSON: {error}") from None
    if not isinstance(packet, dict):
        raise RejectedCommand("not a JSON object")
    name = packet.get("command")
    # Fail safe: a recognisable stop request is honoured whatever else is wrong.
    if name in STOP_COMMANDS:
        return Command(name)
    if packet.get("v") != 1 or packet.get("type") != "command":
        raise RejectedCommand("expected v=1 and type=command")
    if name not in COMMANDS:
        raise RejectedCommand(f"unknown command {name!r}")
    landmark_id = packet.get("landmark_id")
    if landmark_id is not None:
        if name != "LANDMARK_SET":
            raise RejectedCommand("landmark_id is only allowed on LANDMARK_SET")
        if not isinstance(landmark_id, str):
            raise RejectedCommand("landmark_id must be a string")
    return Command(name, landmark_id or None)


class _Discard:
    def send(self, payload: str) -> None:
        pass


def state_packet(state) -> dict:
    return PacketPublisher(_Discard()).publish_state(state)


def landmark_packet(event) -> dict:
    return PacketPublisher(_Discard()).publish_landmark_applied(event)


def hazard_packet(
    timestamp_ms: int, hazard_class: str, confidence: float, x_m: float, y_m: float, simulated: bool
) -> dict:
    hazard = {"class": hazard_class, "confidence": confidence, "x_m": x_m, "y_m": y_m}
    if simulated:
        hazard["simulated"] = True
    return {"v": 1, "type": "hazard", "sequence": 0, "timestamp_ms": timestamp_ms, "hazard": hazard}


def telemetry_packet(timestamp_ms: int, values: Mapping[str, object]) -> dict:
    return {
        "v": 1,
        "type": "telemetry",
        "sequence": 0,
        "timestamp_ms": timestamp_ms,
        "telemetry": dict(values),
    }


def encode(packet: dict) -> str:
    return json.dumps(packet, separators=(",", ":"), allow_nan=False)
