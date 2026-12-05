import asyncio
import contextlib
import logging

import pytest

from robot.gateway import protocol
from robot.gateway.server import Gateway
from person1_localization.models import LandmarkApplied, PoseState

from .helpers import VALIDATOR, Client, command

STATE = PoseState(1000, 1.0, 2.0, 90.0, 3.0, None, 0.1)


class RecordingMotors:
    def __init__(self):
        self.calls = []

    def drive(self, name):
        self.calls.append(name)

    def stop(self):
        self.calls.append("STOP")

    def estop(self):
        self.calls.append("ESTOP")


class RecordingLocalization:
    def __init__(self):
        self.landmarks = []
        self.reset_calls = 0
        self.last_landmark_ignored = None
        self.landmark_ignored_count = 0
        self.landmark_next_index = 0
        self.landmark_total = 1

    def landmark_set(self, landmark_id):
        self.landmarks.append(landmark_id)
        if landmark_id == "LM-01":
            self.last_landmark_ignored = None
            self.landmark_next_index = 1
            return LandmarkApplied(2000, "LM-01", 1.0, 2.0, 0.5)
        self.landmark_ignored_count += 1
        self.last_landmark_ignored = f"unknown landmark_id: {landmark_id!r}"
        return None

    def reset_landmarks(self):
        self.reset_calls += 1
        self.landmark_next_index = 0
        self.last_landmark_ignored = None


@contextlib.asynccontextmanager
async def running():
    motors, localization = RecordingMotors(), RecordingLocalization()
    gateway = Gateway(motors, localization, host="127.0.0.1", port=0, clock_ms=lambda: 5000)
    await gateway.start()
    try:
        yield gateway, motors, localization
    finally:
        await gateway.close()


def run(coroutine):
    asyncio.run(coroutine)


def test_all_packet_types_share_one_sequence_and_match_shapes():
    async def body():
        async with running() as (gateway, _, _):
            client = await Client.connect(gateway.port)
            gateway.publish_state(STATE)
            gateway.publish_landmark(LandmarkApplied(2000, "LM-01", 1.0, 2.0, 0.5))
            gateway.publish_hazard("H2S", 1.0, 1.0, 2.0, simulated=True)
            gateway.publish_hazard("methane", 1.0, 1.0, 2.0)
            gateway.publish_telemetry({"methane_v": 0.4})
            packets = [await client.receive() for _ in range(5)]

        assert [p["sequence"] for p in packets] == [0, 1, 2, 3, 4]
        VALIDATOR.validate(packets[0])
        VALIDATOR.validate(packets[1])
        assert packets[2] == {
            "v": 1, "type": "hazard", "sequence": 2, "timestamp_ms": 5000,
            "hazard": {"class": "H2S", "confidence": 1.0, "x_m": 1.0, "y_m": 2.0, "simulated": True},
        }
        assert "simulated" not in packets[3]["hazard"]
        assert packets[4] == {
            "v": 1, "type": "telemetry", "sequence": 4, "timestamp_ms": 5000,
            "telemetry": {"methane_v": 0.4},
        }

    run(body())


def test_each_command_is_routed():
    async def body():
        async with running() as (gateway, motors, localization):
            client = await Client.connect(gateway.port)
            for name in ("FORWARD", "REVERSE", "LEFT", "RIGHT", "STOP", "ESTOP"):
                await client.send(command(name))
            assert motors.calls == ["FORWARD", "REVERSE", "LEFT", "RIGHT", "STOP", "ESTOP"]
            await client.send(command("LANDMARK_SET", landmark_id="LM-01"))
            event = await client.receive_type("event")
            VALIDATOR.validate(event)
            assert event["event"]["id"] == "LM-01"
            await client.send(command("LANDMARK_SET"))
            assert localization.landmarks == ["LM-01", None]

    run(body())


@pytest.mark.parametrize(
    "line",
    [
        "not json",
        "[1]",
        '{"v":1,"type":"command","command":"DEBRIS_ACTUATE"}',
        '{"v":2,"type":"command","command":"FORWARD"}',
        '{"v":1,"type":"state","command":"FORWARD"}',
        '{"v":1,"type":"command","command":"FORWARD","landmark_id":"LM-01"}',
        '{"v":1,"type":"command","command":"LANDMARK_SET","landmark_id":7}',
    ],
)
def test_bad_lines_are_rejected_and_logged(line, caplog):
    async def body():
        async with running() as (gateway, motors, localization):
            client = await Client.connect(gateway.port)
            await client.send(line)
            assert motors.calls == [] and localization.landmarks == []
            await client.send(command("FORWARD"))
            assert motors.calls == ["FORWARD"], "connection must survive a bad line"

    with caplog.at_level(logging.WARNING):
        run(body())
    assert "REJECTED" in caplog.text


@pytest.mark.parametrize("name", ["STOP", "ESTOP"])
def test_stop_commands_are_honoured_even_when_otherwise_malformed(name):
    assert protocol.parse_command(f'{{"command":"{name}","v":9}}').name == name


def test_disconnect_stops_motors():
    async def body():
        async with running() as (gateway, motors, _):
            client = await Client.connect(gateway.port)
            await client.send(command("FORWARD"))
            await client.close()
            assert motors.calls == ["FORWARD", "STOP"]

    run(body())


def test_new_connection_replaces_old_stops_motors_and_resets_sequence():
    async def body():
        async with running() as (gateway, motors, _):
            first = await Client.connect(gateway.port)
            gateway.publish_state(STATE)
            gateway.publish_state(STATE)
            await first.send(command("FORWARD"))
            second = await Client.connect(gateway.port)
            assert motors.calls == ["FORWARD", "STOP"]
            gateway.publish_state(STATE)
            assert (await second.receive())["sequence"] == 0
            assert [(await first.receive())["sequence"] for _ in range(2)] == [0, 1]
            assert await first.receive() is None

    run(body())


def test_publish_without_client_does_not_consume_sequence():
    async def body():
        async with running() as (gateway, _, _):
            gateway.publish_state(STATE)
            client = await Client.connect(gateway.port)
            gateway.publish_state(STATE)
            assert (await client.receive())["sequence"] == 0

    run(body())


def test_inbound_and_outbound_packets_are_logged(tmp_path):
    from robot.gateway.packetlog import PacketLog

    log = PacketLog(tmp_path / "packets.log", max_bytes=10_000, backups=1)
    log.inbound('{"in":1}')
    log.outbound('{"out":1}')
    log.close()
    text = (tmp_path / "packets.log").read_text()
    assert 'RX {"in":1}' in text and 'TX {"out":1}' in text


def test_landmark_reset_and_ignored_landmark_telemetry():
    async def body():
        async with running() as (gateway, _, localization):
            client = await Client.connect(gateway.port)

            await client.send(command("LANDMARK_SET", landmark_id="NOPE"))
            ignored = await client.receive_type("telemetry")
            assert ignored["telemetry"]["landmark_ignored"] is True
            assert "NOPE" in ignored["telemetry"]["landmark_ignored_reason"]
            assert ignored["telemetry"]["landmark_ignored_count"] == 1

            await client.send(command("LANDMARK_RESET"))
            reset = await client.receive_type("telemetry")
            assert reset["telemetry"]["landmark_reset"] is True
            assert reset["telemetry"]["landmark_next_index"] == 0
            assert localization.reset_calls == 1

    run(body())
