import pytest
from gpiozero.pins.mock import MockFactory, MockPWMPin

from robot.motors.base import MotorController
from robot.motors.gpio import GpioMotors
from robot.motors.simulated import SimulatedMotors


class FakeClock:
    now = 100.0

    def __call__(self):
        return self.now


@pytest.fixture
def clock():
    return FakeClock()


def make(clock, **kwargs):
    return SimulatedMotors(clock=clock, drive_speed=0.4, turn_speed=0.3, **kwargs)


def test_outputs_are_off_at_startup(clock):
    assert make(clock).outputs == (0.0, 0.0)


@pytest.mark.parametrize(
    "command, outputs",
    [("FORWARD", (0.4, 0.4)), ("REVERSE", (-0.4, -0.4)), ("LEFT", (-0.3, 0.3)), ("RIGHT", (0.3, -0.3))],
)
def test_drive_commands_mix_to_sides(clock, command, outputs):
    motors = make(clock)
    motors.drive(command)
    assert motors.outputs == outputs


def test_watchdog_stops_after_250ms_without_commands(clock):
    motors = make(clock)
    motors.drive("FORWARD")
    clock.now += 0.249
    motors.check_watchdog()
    assert motors.outputs == (0.4, 0.4)
    clock.now += 0.002
    motors.check_watchdog()
    assert motors.outputs == (0.0, 0.0)


def test_repeated_drive_commands_keep_motors_running(clock):
    motors = make(clock)
    for _ in range(10):
        motors.drive("FORWARD")
        clock.now += 0.1
        motors.check_watchdog()
        assert motors.outputs == (0.4, 0.4)


def test_stop_is_immediate(clock):
    motors = make(clock)
    motors.drive("FORWARD")
    motors.stop()
    assert motors.outputs == (0.0, 0.0)


def test_estop_latches_against_drive_and_stop_until_explicit_clear(clock):
    motors = make(clock)
    motors.drive("FORWARD")
    motors.estop()
    assert motors.outputs == (0.0, 0.0) and motors.estop_latched
    for command in ("FORWARD", "REVERSE", "LEFT", "RIGHT"):
        motors.drive(command)
    motors.stop()
    motors.drive("FORWARD")
    assert motors.outputs == (0.0, 0.0) and motors.estop_latched
    motors.clear_estop()
    assert motors.outputs == (0.0, 0.0), "clearing must not resume motion"
    motors.drive("FORWARD")
    assert motors.outputs == (0.4, 0.4)


def test_estop_latch_survives_a_restart(clock, tmp_path):
    latch = tmp_path / "estop.latch"
    make(clock, latch_path=latch).estop()
    restarted = make(clock, latch_path=latch)
    restarted.drive("FORWARD")
    assert restarted.estop_latched and restarted.outputs == (0.0, 0.0)
    restarted.clear_estop()
    assert not make(clock, latch_path=latch).estop_latched


def test_write_failure_turns_motors_off(clock):
    class Failing(MotorController):
        offs = 0

        def _write(self, left, right):
            raise OSError("driver fault")

        def _off(self):
            self.offs += 1

    motors = Failing(clock=clock)
    before = motors.offs
    motors.drive("FORWARD")
    assert motors.offs == before + 1 and motors.outputs == (0.0, 0.0)


def test_background_watchdog_thread_runs(clock):
    import time

    motors = make(clock)
    motors.start_watchdog(0.005)
    motors.drive("FORWARD")
    clock.now += 1.0
    time.sleep(0.05)
    assert motors.outputs == (0.0, 0.0)
    motors.close()


@pytest.mark.parametrize("mode", ["phase_enable", "in_in"])
def test_gpio_motors_drive_both_directions(clock, mode):
    factory = MockFactory(pin_class=MockPWMPin)
    channel = (
        lambda a, b: {"pwm": a, "dir": b} if mode == "phase_enable" else {"in1": a, "in2": b}
    )
    motors = GpioMotors(
        [channel(12, 5)], [channel(18, 16)], mode=mode, pin_factory=factory,
        clock=clock, drive_speed=0.5,
    )
    assert all(factory.pin(n).state == 0 for n in (12, 5, 18, 16))
    motors.drive("FORWARD")
    assert (factory.pin(12).state, factory.pin(5).state) == (0.5, 0)
    motors.drive("REVERSE")
    if mode == "phase_enable":
        assert (factory.pin(12).state, factory.pin(5).state) == (0.5, 1)
    else:
        assert (factory.pin(12).state, factory.pin(5).state) == (0, 0.5)
    motors.stop()
    assert factory.pin(12).state == 0 and factory.pin(18).state == 0
    motors.close()


def test_gpio_motors_refuse_undecided_pins(clock):
    with pytest.raises(ValueError, match="TBD"):
        GpioMotors([{"pwm": None, "dir": None}], [{"pwm": 1, "dir": 2}], clock=clock,
                   pin_factory=MockFactory(pin_class=MockPWMPin))
