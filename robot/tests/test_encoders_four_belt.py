"""Tests for four-belt encoder modes, debounce, mismatch/stall, and disabled odometry."""

import asyncio

from gpiozero.pins.mock import MockFactory

from robot import app as robot_app
from robot.config.loader import load_config
from robot.sensors.encoders import (
    FourBeltDiagnostics,
    QuadratureEncoders,
    SingleChannelEncoders,
    encoder_mode,
)
from robot.tests.helpers import Client


def test_encoder_mode_resolution():
    cfg = load_config()
    assert encoder_mode(cfg) == "simulated"
    cfg["simulate_all"] = False
    cfg["encoders"]["simulate"] = False
    assert encoder_mode(cfg) == "quadrature"
    cfg["encoders"]["mode"] = "disabled"
    assert encoder_mode(cfg) == "disabled"
    cfg["encoders"]["mode"] = "single_channel"
    assert encoder_mode(cfg) == "single_channel"


def test_quadrature_four_belts_side_mean():
    factory = MockFactory()
    encoders = QuadratureEncoders(
        left=[{"a": 21, "b": 26}, {"a": 22, "b": 23}],
        right=[{"a": 24, "b": 25}, {"a": 27, "b": 17, "invert": True}],
        pin_factory=factory,
    )
    for _ in range(4):
        factory.pin(21).drive_low(); factory.pin(26).drive_low()
        factory.pin(21).drive_high(); factory.pin(26).drive_high()
    for _ in range(8):
        factory.pin(22).drive_low(); factory.pin(23).drive_low()
        factory.pin(22).drive_high(); factory.pin(23).drive_high()
    for _ in range(6):
        factory.pin(24).drive_low(); factory.pin(25).drive_low()
        factory.pin(24).drive_high(); factory.pin(25).drive_high()
    for _ in range(2):
        factory.pin(17).drive_low(); factory.pin(27).drive_low()
        factory.pin(17).drive_high(); factory.pin(27).drive_high()

    left_belts, right_belts = encoders.read_belt_ticks()
    assert left_belts == [4, 8]
    assert right_belts == [6, 2]
    assert encoders.read_ticks() == (6, 4)
    encoders.close()


def test_single_channel_encoders_direction_and_debounce():
    factory = MockFactory()
    now = [0.0]
    outputs = [(0.5, -0.5)]
    encoders = SingleChannelEncoders(
        left=[{"a": 21, "invert": False}, {"a": 22, "invert": False}],
        right=[{"a": 24, "invert": False}, {"a": 27, "invert": True}],
        motor_outputs=lambda: outputs[0],
        debounce_s=0.01,
        clock=lambda: now[0],
        pin_factory=factory,
    )
    # Pulse within debounce window should be ignored
    factory.pin(21).drive_high(); factory.pin(21).drive_low()
    now[0] += 0.005
    factory.pin(21).drive_high(); factory.pin(21).drive_low()
    now[0] += 0.02
    factory.pin(21).drive_high(); factory.pin(21).drive_low()
    factory.pin(24).drive_high(); factory.pin(24).drive_low()
    factory.pin(27).drive_high(); factory.pin(27).drive_low()

    left_belts, right_belts = encoders.read_belt_ticks()
    assert left_belts == [2, 0]
    assert right_belts == [-1, 1]
    assert encoders.read_ticks() == (1, 0)
    encoders.close()


def test_four_belt_mismatch_and_stall_flags():
    now = [0.0]
    belts = ([0, 0], [0, 0])
    outputs = [(0.5, 0.5)]
    diag = FourBeltDiagnostics(
        lambda: belts,
        lambda: outputs[0],
        mismatch_threshold=0.25,
        stall_timeout_s=1.0,
        clock=lambda: now[0],
    )
    assert diag.read_ticks() == (0, 0)
    assert diag.encoder_mismatch == 0 and diag.encoder_stalled == 0

    # Left-front moves 10 ticks while left-rear moves 2 ticks -> mismatch=1
    now[0] = 0.2
    belts = ([10, 2], [10, 10])
    assert diag.read_ticks() == (6, 10)
    assert diag.encoder_mismatch == 1
    assert diag.encoder_stalled == 0

    # Motors stay commanded > 1.0s with no tick change -> stalled=1
    now[0] = 0.8
    diag.read_ticks()
    assert diag.encoder_stalled == 0
    now[0] = 1.4
    diag.read_ticks()
    assert diag.encoder_stalled == 1

    # Motors stop -> stalled clears
    outputs[0] = (0.0, 0.0)
    now[0] = 1.5
    diag.read_ticks()
    assert diag.encoder_stalled == 0


def test_disabled_encoders_publish_no_state_and_odometry_ok_zero(tmp_path):
    async def body():
        cfg = load_config()
        cfg["simulate_all"] = False
        cfg["motors"]["simulate"] = True
        cfg["imu"]["simulate"] = True
        cfg["gas"]["simulate"] = True
        cfg["battery"]["simulate"] = True
        cfg["camera"]["simulate"] = True
        cfg["drill"]["simulate"] = True
        cfg["encoders"]["simulate"] = False
        cfg["encoders"]["mode"] = "disabled"
        cfg["gateway"].update(host="127.0.0.1", port=0, telemetry_rate_hz=10)
        cfg["paths"] = {"packet_log": str(tmp_path / "p.log"), "estop_latch": str(tmp_path / "latch")}

        app = robot_app.build(cfg)
        assert app.localization is None
        await app.start()
        try:
            client = await Client.connect(app.gateway.port)
            packets = [await client.receive() for _ in range(3)]
        finally:
            await app.close()
        return packets

    packets = asyncio.run(body())
    assert all(p["type"] != "state" for p in packets)
    telemetry = next(p for p in packets if p["type"] == "telemetry")["telemetry"]
    assert telemetry["odometry_ok"] == 0
