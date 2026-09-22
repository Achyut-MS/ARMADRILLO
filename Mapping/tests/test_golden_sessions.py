import json
import unittest
from pathlib import Path

from person1_localization.simulator import trajectories


GOLDEN_DIR = Path(__file__).resolve().parents[1] / "golden_sessions"


class GoldenSessionTests(unittest.TestCase):
    def test_all_five_golden_sessions_exist_and_use_only_frozen_packet_shapes(self):
        for trajectory in trajectories():
            path = GOLDEN_DIR / f"{trajectory.name}.json"
            self.assertTrue(path.exists(), path)
            packets = json.loads(path.read_text(encoding="utf-8"))
            self.assertGreater(len(packets), 0)
            for packet in packets:
                self.assertIn(packet["type"], ("state", "event"))
                self.assertEqual(packet["v"], 1)
                self.assertEqual(
                    set(packet), {"v", "type", "sequence", "timestamp_ms", "position", "heading_deg", "distance_m", "anchor_id", "drift_since_anchor_m"}
                    if packet["type"] == "state"
                    else {"v", "type", "sequence", "timestamp_ms", "event"}
                )

            sequences = [packet["sequence"] for packet in packets]
            self.assertEqual(sequences, list(range(len(packets))))

    def test_landmark_session_contains_the_contract_event(self):
        packets = json.loads(
            (GOLDEN_DIR / "landmark_reset.json").read_text(encoding="utf-8")
        )
        events = [packet for packet in packets if packet["type"] == "event"]
        self.assertEqual(len(events), 1)
        self.assertEqual(events[0]["event"]["name"], "landmark_applied")
        self.assertEqual(events[0]["event"]["id"], "LM-01")


if __name__ == "__main__":
    unittest.main()
