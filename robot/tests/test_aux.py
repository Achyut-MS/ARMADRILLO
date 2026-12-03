"""Drill (hold to run) and LED light commands."""

import asyncio

from robot import app as robot_app
from robot.gateway import protocol
from robot.motors.drill import Drill
from robot.status_led import StatusLed

from .helpers import Client, command
from .test_app import config


class Clock:
    now = 0.0

    def __call__(self):
        return self.now


class Output:
    running = False

    def on(self):
        self.running = True

    def off(self):
        self.running = False

    def close(self):
        self.running = False


def test_new_commands_are_accepted():
    for name in ("DRILL_ON", "DRILL_OFF", "LED_ON", "LED_OFF"):
        assert protocol.parse_command(__import__("json").dumps(command(name))).name == name


def test_drill_stops_without_keepalive():
    clock, output = Clock(), Output()
    drill = Drill(output, clock=clock, watchdog_ms=250)
    drill.on()
    assert drill.running and output.running
    clock.now = 0.2
    drill.check_watchdog()
    assert output.running
    clock.now = 0.3
    drill.check_watchdog()
    assert not drill.running and not output.running


def test_white_light_yields_to_red_alerts():
    class Led:
        color = (0, 0, 0)

    led = Led()
    light = StatusLed(led)
    light.show(estop=False, gas_alert=False, driving=True, headlamp=True)
    assert led.color == (1, 1, 1)
    light.show(estop=False, gas_alert=True, driving=False, headlamp=True)
    assert led.color == (1, 0, 0)


def test_gateway_drill_interlocks_and_led(tmp_path):
    async def body():
        app = robot_app.build(config(tmp_path))
        await app.start()
        drill, motors, gateway = app.gateway.drill, app.motors, app.gateway
        try:
            client = await Client.connect(gateway.port)
            await client.send(command("DRILL_ON"))
            assert drill.running
            await client.send(command("FORWARD", 1))  # driving switches the drill off
            assert not drill.running
            await client.send(command("DRILL_ON", 2))  # refused while moving
            assert not drill.running
            await client.send(command("STOP", 3))
            for name in ("DRILL_OFF", "STOP"):
                await client.send(command("DRILL_ON", 4))
                assert drill.running
                await client.send(command(name, 5))
                assert not drill.running
            await client.send(command("LED_ON", 6))
            assert gateway.headlamp
            telemetry = (await client.receive_type("telemetry"))["telemetry"]
            assert "drill_on" in telemetry and telemetry["drill_simulated"] is True
            await client.send(command("LED_OFF", 7))
            assert not gateway.headlamp
            await client.send(command("LED_ON", 8))
            await client.send(command("DRILL_ON", 9))
            await client.close()  # a lost link switches both off
            await asyncio.sleep(0.05)
            assert not drill.running and not gateway.headlamp
            client = await Client.connect(gateway.port)
            await client.send(command("DRILL_ON"))
            await client.send(command("ESTOP", 1))
            assert not drill.running
            await client.send(command("DRILL_ON", 2))  # latched
            assert not drill.running
            await client.close()
        finally:
            motors.clear_estop()
            await app.close()

    asyncio.run(body())
