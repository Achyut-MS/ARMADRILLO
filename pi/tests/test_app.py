import asyncio

import pytest

from armadrillo.app import build
from armadrillo.config import load_config

from .helpers import VALIDATOR, Client, command


def sim_config(tmp_path):
    cfg = load_config(calibration_path=tmp_path / "none.yaml")
    cfg["simulate_all"] = True
    cfg["gateway"]["port"] = 0
    cfg["paths"] = {"packet_log": str(tmp_path / "p.log"), "estop_latch": str(tmp_path / "estop.latch")}
    cfg["gas"]["sensors"][0].update(preheat_s=0, load_resistor_ohm=None)
    return cfg


def resolve_patch(monkeypatch):
    from pathlib import Path

    monkeypatch.setattr("armadrillo.app.resolve", lambda p: Path(p) if Path(p).is_absolute() else __import__("armadrillo.config", fromlist=["x"]).resolve(p))


@pytest.mark.asyncio
async def test_default_config_has_no_removed_hardware():
    cfg = load_config()
    for gone in ("encoders", "drill", "battery", "status_led"):
        assert gone not in cfg
    assert [s["name"] for s in cfg["gas"]["sensors"]] == ["methane"]


@pytest.mark.asyncio
async def test_drive_publishes_valid_state_and_telemetry(tmp_path, monkeypatch):
    resolve_patch(monkeypatch)
    app = build(sim_config(tmp_path))
    await app.start()
    try:
        client = await Client.connect(app.gateway.port)
        await client.send(command("FORWARD"))
        state = await client.receive_type("state")
        VALIDATOR.validate(state)
        telemetry = await client.receive_type("telemetry")
        values = telemetry["telemetry"]
        assert values["odometry_mode"] == "simulated"
        assert values["drill_fitted"] == 0
        assert "methane_v" in values
        await client.close()
    finally:
        await app.close()


@pytest.mark.asyncio
async def test_old_drill_and_led_commands_are_ignored(tmp_path, monkeypatch):
    resolve_patch(monkeypatch)
    app = build(sim_config(tmp_path))
    await app.start()
    try:
        client = await Client.connect(app.gateway.port)
        for name in ("DRILL_ON", "LED_ON", "DRILL_OFF", "LED_OFF"):
            await client.send(command(name))
        assert app.motors.outputs == (0.0, 0.0)
        await client.close()
    finally:
        await app.close()


@pytest.mark.asyncio
async def test_estop_latches(tmp_path, monkeypatch):
    resolve_patch(monkeypatch)
    app = build(sim_config(tmp_path))
    await app.start()
    try:
        client = await Client.connect(app.gateway.port)
        await client.send(command("FORWARD"))
        await client.send(command("ESTOP"))
        await client.send(command("FORWARD"))
        assert app.motors.estop_latched and app.motors.outputs == (0.0, 0.0)
        await client.close()
    finally:
        await app.close()
