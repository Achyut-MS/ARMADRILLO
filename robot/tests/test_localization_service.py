import json

import pytest

from person1_localization import EncoderGeometry, EngineConfig
from person1_localization.sensors import RealEncoderSource, RealImuSource
from robot.localization.service import LocalizationService, load_landmarks
from robot.localization.simulated import SimulatedRobot

# One tick is exactly 1 mm, as in Person 1's fixtures.
GEOMETRY = EncoderGeometry(0.15915494309189535, 1000, 0.30)
LANDMARKS = {"LM-01": (5.0, 0.0)}


class FakeSensors:
    def __init__(self):
        self.ticks, self.yaw = (0, 0), 0.0

    def make(self, max_tick_delta=1000):
        return LocalizationService(
            EngineConfig(GEOMETRY, max_tick_delta=max_tick_delta),
            RealEncoderSource(lambda: self.ticks),
            RealImuSource(lambda: self.yaw),
            LANDMARKS,
            clock_ms=lambda: 777,
        )


def test_step_returns_engine_state_stamped_with_wall_time():
    sensors = FakeSensors()
    service = sensors.make()
    service.step()
    sensors.ticks = (100, 100)
    state = service.step()
    assert state.x_m == pytest.approx(0.1)
    assert state.timestamp_ms == 777


def test_known_landmark_passes_surveyed_reference_to_engine():
    sensors = FakeSensors()
    service = sensors.make()
    service.step()
    event = service.landmark_set("LM-01")
    assert (event.landmark_id, event.x_m, event.y_m, event.correction_m) == ("LM-01", 5.0, 0.0, 5.0)
    assert event.timestamp_ms == 777
    assert service.step().anchor_id == "LM-01"
    assert service.position == (5.0, 0.0)


def test_unknown_landmark_emits_nothing_and_logs(caplog):
    service = FakeSensors().make()
    service.step()
    assert service.landmark_set("NOPE") is None
    assert service.step().anchor_id is None
    assert "LANDMARK_SET ignored" in caplog.text


def ordered():
    sensors = FakeSensors()
    service = LocalizationService(
        EngineConfig(GEOMETRY),
        RealEncoderSource(lambda: sensors.ticks),
        RealImuSource(lambda: sensors.yaw),
        {"B": (1.0, 0.0), "A": (2.0, 0.0), "C": (3.0, 0.0)},
    )
    service.step()
    return service


def applied(service, landmark_id=None):
    event = service.landmark_set(landmark_id)
    return event and event.landmark_id


def test_missing_id_takes_the_next_landmark_in_listed_order_then_stops(caplog):
    service = ordered()
    assert [applied(service) for _ in range(4)] == ["B", "A", "C", None]
    assert "no landmark left" in caplog.text


def test_explicit_id_moves_the_sequence_and_unknown_id_does_not():
    service = ordered()
    assert applied(service, "A") == "A"
    assert applied(service, "NOPE") is None
    assert applied(service) == "C"


def test_encoder_glitch_is_discarded_and_localization_keeps_running(caplog):
    sensors = FakeSensors()
    service = sensors.make(max_tick_delta=500)
    service.step()
    sensors.ticks = (90_000, 90_000)
    assert service.step().x_m == 0.0
    sensors.ticks = (90_100, 90_100)
    assert service.step().x_m == pytest.approx(0.1)
    assert "discarded" in caplog.text


def test_failed_sensor_read_does_not_break_the_engine_timestamp_grid():
    sensors = FakeSensors()
    service = sensors.make()
    service.step()
    sensors.yaw = None  # float(None) fails inside the IMU adapter
    with pytest.raises(TypeError):
        service.step()
    sensors.yaw = 0.0
    assert service.step() is not None


def test_simulated_robot_drives_the_engine_forward_and_turns():
    now = [0.0]
    outputs = [(0.5, 0.5)]
    robot = SimulatedRobot(
        lambda: outputs[0], GEOMETRY, max_speed_m_s=0.2, max_turn_deg_s=90.0, clock=lambda: now[0]
    )
    service = LocalizationService(
        EngineConfig(GEOMETRY),
        RealEncoderSource(robot.read_ticks),
        RealImuSource(robot.read_yaw_deg),
        {},
    )
    service.step()
    for _ in range(10):
        now[0] += 0.1
        state = service.step()
    assert state.x_m == pytest.approx(0.1, abs=0.002)
    assert state.heading_deg == 0.0

    outputs[0] = (-0.5, 0.5)  # left turn is counter-clockwise
    for _ in range(10):
        now[0] += 0.1
        state = service.step()
    assert state.heading_deg == pytest.approx(45.0, abs=0.5)


def test_landmark_file_skips_unsurveyed_entries(tmp_path):
    path = tmp_path / "landmarks.json"
    path.write_text(json.dumps({"landmarks": {"A": {"x_m": 1, "y_m": 2}, "B": {"x_m": None, "y_m": None}}}))
    assert load_landmarks(path) == {"A": (1.0, 2.0)}


def test_hung_sensor_read_does_not_block_landmark_set():
    """LANDMARK_SET runs on the command path, so a stuck I2C read must not delay ESTOP behind it."""
    import threading

    release, entered = threading.Event(), threading.Event()
    block = [False]

    def ticks():
        if block[0]:
            entered.set()
            release.wait(2)
        return (0, 0)

    service = LocalizationService(
        EngineConfig(GEOMETRY), RealEncoderSource(ticks), RealImuSource(lambda: 0.0), LANDMARKS
    )
    service.step()
    block[0] = True
    stepping = threading.Thread(target=service.step)
    stepping.start()
    entered.wait(1)
    applying = threading.Thread(target=service.landmark_set, args=("LM-01",))
    applying.start()
    applying.join(0.5)
    blocked = applying.is_alive()
    release.set()
    stepping.join()
    applying.join()
    assert not blocked


def test_landmark_reset_and_ignored_tracking():
    service = ordered()
    assert applied(service) == "B"
    assert applied(service) == "A"
    assert applied(service) == "C"
    assert applied(service) is None
    assert service.landmark_ignored_count == 1
    assert "no surveyed landmarks remaining" in service.last_landmark_ignored

    service.reset_landmarks()
    assert service.landmark_next_index == 0
    assert service.last_landmark_ignored is None
    assert applied(service) == "B"

    assert applied(service, "NOPE") is None
    assert service.landmark_ignored_count == 2
    assert "unknown landmark_id" in service.last_landmark_ignored
