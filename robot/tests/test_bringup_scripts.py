"""Unit tests for hardware bring-up scripts (without real Pi hardware)."""

import asyncio

from robot import app as robot_app
from robot.config.loader import ROBOT_DIR, load_config
from robot.scripts.bringup import check_i2c, client_check, test_camera, test_motors


class FakeI2cBus:
    def __init__(self, acks, mpu_who=0x68):
        self.acks = set(acks)
        self.mpu_who = mpu_who

    def read_byte_data(self, addr, reg):
        if addr not in self.acks:
            raise OSError("no ack")
        return self.mpu_who

    def read_byte(self, addr):
        if addr not in self.acks:
            raise OSError("no ack")
        return 0

    def close(self):
        pass


def test_check_i2c_pass_and_fail():
    assert check_i2c.main([], bus_factory=lambda _: FakeI2cBus({0x68, 0x48})) == 0
    assert check_i2c.main([], bus_factory=lambda _: FakeI2cBus({0x68})) == 1
    assert check_i2c.main([], bus_factory=lambda _: FakeI2cBus({0x68, 0x48}, mpu_who=0x00)) == 1


def test_motors_refuses_without_wheels_lifted_and_requires_confirmation(capsys):
    rc = test_motors.main(["--config", str(ROBOT_DIR / "config" / "asbuilt.yaml")])
    assert rc != 0
    assert "FAIL" in capsys.readouterr().out

    rc2 = test_motors.main(
        ["--config", str(ROBOT_DIR / "config" / "asbuilt.yaml"), "--wheels-lifted"],
        input_fn=lambda _: "wrong",
    )
    assert rc2 != 0


def test_motors_pulses_all_four_belts_and_reports_invert(capsys):
    pulsed = []
    answers = iter(["KILL SWITCH READY", "y", "n", "y", "y"])
    rc = test_motors.main(
        ["--config", str(ROBOT_DIR / "config" / "asbuilt.yaml"), "--wheels-lifted"],
        input_fn=lambda _: next(answers),
        pulse_fn=lambda ch, mode, duty, dur: pulsed.append((ch, mode, duty, dur)),
    )
    assert rc == 1
    assert len(pulsed) == 4
    assert all(duty == 0.20 and dur == 1.0 for _, _, duty, dur in pulsed)
    out = capsys.readouterr().out
    assert "left-rear" in out and "invert: true" in out


def test_camera_bringup_with_simulated_config():
    assert test_camera.main(["--config", str(ROBOT_DIR / "config" / "robot.yaml")]) == 0


def test_client_check_against_local_gateway(tmp_path):
    async def run():
        cfg = load_config()
        cfg["gateway"].update(host="127.0.0.1", port=0, telemetry_rate_hz=10)
        cfg["paths"] = {"packet_log": str(tmp_path / "p.log"), "estop_latch": str(tmp_path / "latch")}
        app = robot_app.build(cfg)
        await app.start()
        try:
            loop = asyncio.get_running_loop()
            rc = await loop.run_in_executor(
                None,
                client_check.main,
                ["--host", "127.0.0.1", "--port", str(app.gateway.port), "--wait-s", "0.4"],
            )
            assert rc == 0
        finally:
            await app.close()

    asyncio.run(run())
