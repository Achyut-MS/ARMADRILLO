import json
import math
import tempfile
import unittest
from pathlib import Path

from person1_localization.engine import (
    DeadReckoningEngine,
    EngineConfig,
    ImplausibleTickJumpError,
    LandmarkReference,
    LandmarkReferenceRequiredError,
    normalize_heading_deg,
)
from person1_localization.geometry import EncoderGeometry
from person1_localization.models import EncoderSample, ImuSample
from person1_localization.publisher import PacketPublisher
from person1_localization.sensors import RealEncoderSource, RealImuSource
from person1_localization.simulator import (
    BASE_TIMESTAMP_MS,
    SAMPLE_PERIOD_MS,
    run_trajectory,
    trajectories,
)
from person1_localization.transport import FileTransport, LoopbackTransport


def config(path_decimation_m=0.05):
    return EngineConfig(
        EncoderGeometry(
            wheel_radius_m=0.15915494309189535,
            ticks_per_revolution=1000,
            track_width_m=0.30,
        ),
        update_rate_hz=10,
        max_tick_delta=1000,
        path_decimation_m=path_decimation_m,
    )


def feed(engine, samples):
    for index, (left, right, yaw) in enumerate(samples):
        timestamp = BASE_TIMESTAMP_MS + index * SAMPLE_PERIOD_MS
        engine.update(
            EncoderSample(timestamp, left, right),
            ImuSample(timestamp, yaw),
        )


class LocalizationArithmeticTests(unittest.TestCase):
    def test_five_trajectory_endpoints_match_hand_precomputed_values(self):
        expected = {
            "straight_line": (0.5, 0.0, 0.0, 0.5),
            "ninety_degree_turn": (0.2, 0.204, 90.0, 0.404),
            "s_turn": (0.3149604614807104, -0.07071067811865478, 315.0, 0.404),
            "stop_start": (0.4, 0.0, 0.0, 0.4),
            "landmark_reset": (0.2, 0.1, 90.0, 0.304),
        }
        for trajectory in trajectories():
            with self.subTest(trajectory=trajectory.name):
                state = run_trajectory(trajectory).final_state
                x, y, heading, distance = expected[trajectory.name]
                self.assertAlmostEqual(state.x_m, x, places=12)
                self.assertAlmostEqual(state.y_m, y, places=12)
                self.assertAlmostEqual(state.heading_deg, heading, places=12)
                self.assertAlmostEqual(state.distance_m, distance, places=12)

    def test_stationary_does_not_drift(self):
        engine = DeadReckoningEngine(config())
        feed(engine, [(0, 0, 13.0), (0, 0, 13.0), (0, 0, 13.0)])
        self.assertEqual(engine.state.x_m, 0.0)
        self.assertEqual(engine.state.y_m, 0.0)
        self.assertEqual(engine.state.distance_m, 0.0)
        self.assertEqual(engine.state.drift_since_anchor_m, 0.0)

    def test_unequal_left_right_travel_uses_average_distance_and_reports_proxy(self):
        engine = DeadReckoningEngine(config())
        feed(engine, [(0, 0, 0.0), (100, 104, 0.0)])
        self.assertAlmostEqual(engine.state.x_m, 0.102, places=12)
        self.assertAlmostEqual(engine.state.y_m, 0.0, places=12)
        self.assertAlmostEqual(engine.state.drift_since_anchor_m, 0.002, places=12)

    def test_reverse_motion_is_signed_in_pose_but_positive_in_distance(self):
        engine = DeadReckoningEngine(config())
        feed(engine, [(0, 0, 0.0), (100, 100, 0.0), (0, 0, 0.0)])
        self.assertAlmostEqual(engine.state.x_m, 0.0, places=12)
        self.assertAlmostEqual(engine.state.distance_m, 0.2, places=12)

    def test_repeated_turns_normalize_heading(self):
        engine = DeadReckoningEngine(config())
        feed(engine, [(0, 0, -10.0), (100, 100, 370.0), (200, 200, 730.0)])
        self.assertAlmostEqual(engine.state.heading_deg, 10.0, places=12)
        self.assertAlmostEqual(normalize_heading_deg(-90.0), 270.0, places=12)

    def test_landmark_reset_event_correction_and_anchor(self):
        engine = DeadReckoningEngine(config())
        feed(engine, [(0, 0, 0.0), (100, 104, 0.0)])
        event = engine.handle_command(
            "LANDMARK_SET", LandmarkReference("LM-X", 0.1, 0.0), BASE_TIMESTAMP_MS + 100
        )
        self.assertIsNotNone(event)
        self.assertAlmostEqual(event.correction_m, 0.002, places=12)
        self.assertEqual(engine.state.anchor_id, "LM-X")
        self.assertEqual(engine.state.x_m, 0.1)
        self.assertEqual(engine.state.drift_since_anchor_m, 0.0)

    def test_landmark_requires_reference_and_drive_commands_are_ignored(self):
        engine = DeadReckoningEngine(config())
        feed(engine, [(0, 0, 0.0)])
        self.assertIsNone(engine.handle_command("FORWARD"))
        with self.assertRaises(LandmarkReferenceRequiredError):
            engine.handle_command("LANDMARK_SET")

    def test_implausible_tick_jump_is_flagged_before_integration(self):
        engine = DeadReckoningEngine(
            EngineConfig(config().geometry, update_rate_hz=10, max_tick_delta=10)
        )
        feed(engine, [(0, 0, 0.0)])
        with self.assertRaises(ImplausibleTickJumpError):
            engine.update(
                EncoderSample(BASE_TIMESTAMP_MS + SAMPLE_PERIOD_MS, 11, 0),
                ImuSample(BASE_TIMESTAMP_MS + SAMPLE_PERIOD_MS, 0.0),
            )

    def test_path_decimation_is_deterministic_and_keeps_endpoint(self):
        engine = DeadReckoningEngine(config(path_decimation_m=0.25))
        feed(engine, [(0, 0, 0.0), (100, 100, 0.0), (200, 200, 0.0), (250, 250, 0.0)])
        points = engine.path_history
        self.assertEqual([round(point.x_m, 6) for point in points], [0.0, 0.25])
        self.assertEqual(points[-1].timestamp_ms, BASE_TIMESTAMP_MS + 300)

    def test_real_adapters_use_supplied_readers_without_hardware_assumptions(self):
        encoder = RealEncoderSource(lambda: (12, -4))
        imu = RealImuSource(lambda: -90.0)
        self.assertEqual(encoder.read(7), EncoderSample(7, 12, -4))
        self.assertEqual(imu.read(7), ImuSample(7, -90.0))

    def test_publisher_has_exact_frozen_packet_keys_and_shared_sequences(self):
        transport = LoopbackTransport()
        publisher = PacketPublisher(transport)
        result = run_trajectory(trajectories()[-1])
        for packet in result.packets:
            self.assertIn(packet["type"], ("state", "event"))
            self.assertEqual(set(packet).intersection({"battery_pct", "connection_state"}), set())
        sequences = [packet["sequence"] for packet in result.packets]
        self.assertEqual(sequences, list(range(len(sequences))))

    def test_file_transport_is_ndjson(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "packets.ndjson"
            transport = FileTransport(path)
            PacketPublisher(transport).publish_state(
                run_trajectory(trajectories()[0]).final_state
            )
            lines = path.read_text(encoding="utf-8").splitlines()
            self.assertEqual(len(lines), 1)
            self.assertEqual(json.loads(lines[0])["type"], "state")


if __name__ == "__main__":
    unittest.main()
