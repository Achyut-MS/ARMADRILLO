"""Whole simulated stack, driven over a real socket like the app drives it."""

import asyncio
import contextlib

from robot import app as robot_app

from .helpers import Client, command
from .test_app import config


@contextlib.asynccontextmanager
async def stack(tmp_path, **changes):
    app = robot_app.build(config(tmp_path, **changes))
    await app.start()
    try:
        yield app, await Client.connect(app.gateway.port)
    finally:
        await app.close()


async def moving(app):
    return app.motors.outputs != (0.0, 0.0)


def test_watchdog_stops_motors_when_commands_stop_arriving(tmp_path):
    async def body():
        async with stack(tmp_path) as (app, client):
            await client.send(command("FORWARD"))
            assert await moving(app)
            await asyncio.sleep(0.35)
            assert not await moving(app)

    asyncio.run(body())


def test_estop_survives_drive_commands_and_reconnect_until_local_clear(tmp_path):
    async def body():
        async with stack(tmp_path) as (app, client):
            await client.send(command("FORWARD"))
            await client.send(command("ESTOP"))
            for name in ("STOP", "FORWARD", "LEFT"):
                await client.send(command(name))
            assert not await moving(app)
            second = await Client.connect(app.gateway.port)
            await second.send(command("FORWARD"))
            assert app.motors.estop_latched and not await moving(app)
            app.motors.clear_estop()
            await second.send(command("FORWARD"))
            assert await moving(app)

    asyncio.run(body())


def test_disconnect_stops_motors_immediately(tmp_path):
    async def body():
        # Watchdog set very long so only the disconnect can stop the motors.
        async with stack(tmp_path, motors={"watchdog_ms": 60_000}) as (app, client):
            await client.send(command("FORWARD"))
            assert await moving(app)
            await client.close()
            assert not await moving(app)

    asyncio.run(body())


def test_h2s_test_mode_hazard_packet_is_marked_simulated(tmp_path):
    async def body():
        cfg_changes = {
            "gas": {"h2s_test_mode": True},
            "h2s_test": {"curve": [[0, 3.5], [60, 3.5]]},
        }
        async with stack(tmp_path, **cfg_changes) as (app, client):
            return await client.receive_type("hazard", timeout=3)

    hazard = asyncio.run(body())["hazard"]
    assert hazard["class"] == "H2S" and hazard["simulated"] is True


def test_packets_are_written_to_the_log(tmp_path):
    async def body():
        async with stack(tmp_path) as (app, client):
            await client.send(command("STOP"))
            await client.receive_type("state")

    asyncio.run(body())
    text = (tmp_path / "p.log").read_text()
    assert ' RX {"v": 1' in text and ' TX {"v":1' in text
