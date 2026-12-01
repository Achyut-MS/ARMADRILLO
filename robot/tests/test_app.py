import asyncio

import pytest

from robot import app as robot_app
from robot.config.loader import load_config

from .helpers import VALIDATOR, Client, command


def config(tmp_path, **changes):
    cfg = load_config()
    cfg["gateway"].update(host="127.0.0.1", port=0, telemetry_rate_hz=5)
    cfg["paths"] = {"packet_log": str(tmp_path / "p.log"), "estop_latch": str(tmp_path / "latch")}
    for section, values in changes.items():
        cfg[section].update(values)
    return cfg


def test_default_config_is_fully_simulated():
    cfg = load_config()
    assert cfg["simulate_all"] is True
    assert all(robot_app.simulated(cfg, name) for name in
               ("motors", "encoders", "imu", "gas", "battery", "camera"))


@pytest.mark.parametrize("section", ["motors", "encoders"])
def test_real_hardware_with_tbd_values_refuses_to_start(tmp_path, section):
    cfg = config(tmp_path, **{section: {"simulate": False}})
    cfg["simulate_all"] = False
    with pytest.raises(ValueError, match="TBD"):
        robot_app.build(cfg)


def test_simulated_stack_drives_maps_and_reports(tmp_path):
    async def body():
        app = robot_app.build(config(tmp_path, gas={"h2s_test_mode": True}))
        await app.start()
        try:
            client = await Client.connect(app.gateway.port)
            for sequence in range(8):
                await client.send(command("FORWARD", sequence))
                await asyncio.sleep(0.05)
            await client.send(command("STOP"))
            await client.send(command("LANDMARK_SET"))
            packets = []
            async with asyncio.timeout(3):
                while not {"state", "event", "telemetry"} <= {p["type"] for p in packets}:
                    packets.append(await client.receive())
                # Keep every packet (no skipping), so sequence gaps stay detectable.
                packets.append(await client.receive())
                while packets[-1]["type"] != "state":
                    packets.append(await client.receive())
        finally:
            await app.close()
        return packets

    packets = asyncio.run(body())
    assert [p["sequence"] for p in packets] == list(range(len(packets)))
    for packet in packets:
        if packet["type"] in ("state", "event"):
            VALIDATOR.validate(packet)
    states = [p for p in packets if p["type"] == "state"]
    assert states[-1]["distance_m"] > 0
    assert states[-1]["anchor_id"] == "SIM-01"
    telemetry = next(p for p in packets if p["type"] == "telemetry")["telemetry"]
    assert telemetry["estop_latched"] is False and telemetry["h2s_simulated"] is True


def test_simulation_landmarks_are_never_used_with_real_encoders(tmp_path):
    cfg = config(tmp_path)
    assert list(robot_app.landmarks_for(cfg))[0] == "SIM-01"
    cfg["simulate_all"] = False
    cfg["encoders"]["simulate"] = False
    assert "SIM-01" not in robot_app.landmarks_for(cfg)
