import pytest

from armadrillo.localization.commanded import (
    TICKS_PER_REVOLUTION,
    WHEEL_RADIUS_M,
    CommandedOdometry,
    SimulatedYaw,
)
from armadrillo.mapping import EncoderGeometry

GEOMETRY = EncoderGeometry(WHEEL_RADIUS_M, TICKS_PER_REVOLUTION, 0.15)


class Clock:
    now = 0.0

    def __call__(self):
        return self.now


def test_distance_is_speed_times_time():
    clock, outputs = Clock(), [0.4, 0.4]
    odo = CommandedOdometry(lambda: tuple(outputs), GEOMETRY, full_speed_m_s=0.25, clock=clock)
    clock.now = 10.0
    left, right = odo.read_ticks()
    assert left == right
    assert GEOMETRY.ticks_to_distance_m(left) == pytest.approx(0.4 * 0.25 * 10.0, rel=1e-3)


def test_no_motion_while_stopped_and_reverse_goes_back():
    clock, outputs = Clock(), [0.0, 0.0]
    odo = CommandedOdometry(lambda: tuple(outputs), GEOMETRY, full_speed_m_s=0.25, clock=clock)
    clock.now = 5.0
    assert odo.read_ticks() == (0, 0)
    outputs[:] = [0.4, 0.4]
    clock.now = 6.0
    forward = odo.read_ticks()[0]
    outputs[:] = [-0.4, -0.4]
    clock.now = 7.0
    assert odo.read_ticks()[0] == pytest.approx(0, abs=1)
    assert forward > 0


def test_simulated_yaw_turns_when_belts_differ():
    clock, outputs = Clock(), [-0.4, 0.4]
    yaw = SimulatedYaw(lambda: tuple(outputs), max_turn_deg_s=90.0, clock=clock)
    clock.now = 1.0
    assert yaw.read_yaw_deg() == pytest.approx(36.0)
