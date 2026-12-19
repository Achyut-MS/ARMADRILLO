"""Compares the firmware's dead reckoning with Mapping's DeadReckoningEngine.

Both get the same motor outputs and headings. The engine works in whole encoder
ticks, so the two agree to within a tick, not exactly.
Run from the repository root: python3 robot/firmware/tests/crosscheck.py <test_core binary>
"""
import subprocess
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(root / "robot" / "compat"))
from person1_localization import EncoderGeometry, EngineConfig  # noqa: E402
from person1_localization.engine import DeadReckoningEngine  # noqa: E402
from person1_localization.models import EncoderSample, ImuSample  # noqa: E402

lines = subprocess.run([sys.argv[1], "trace"], check=True, capture_output=True, text=True).stdout.split("\n")
rows = [[float(v) for v in line.split()] for line in lines if line]

geometry = EncoderGeometry(wheel_radius_m=0.03, ticks_per_revolution=1000, track_width_m=0.15)
engine = DeadReckoningEngine(EngineConfig(geometry, update_rate_hz=10, max_tick_delta=None))
ticks_per_s = 0.25 / geometry.metres_per_tick


def script():
    yield 0.0, 0.0, 0.0
    for i in range(30): yield 0.4, 0.4, 0.0
    for i in range(20): yield -0.4, 0.4, i * 4.5
    for i in range(30): yield 0.4, 0.4, 90.0
    for i in range(15): yield -0.4, -0.4, 90.0
    for i in range(20): yield 0.4, -0.4, 90 - i * 9.0
    for i in range(30): yield 0.4, 0.4, 270.0


left = right = 0.0
t = 0
expected = []
for index, (l, r, heading) in enumerate(script()):
    left += l * ticks_per_s * 0.1
    right += r * ticks_per_s * 0.1
    state = engine.update(EncoderSample(t, round(left), round(right)), ImuSample(t, heading))
    t += 100
    if index:
        expected.append([state.x_m, state.y_m, state.heading_deg, state.distance_m, state.drift_since_anchor_m])

assert len(rows) == len(expected), (len(rows), len(expected))
worst = 0.0
for got, want in zip(rows, expected):
    for g, w in zip(got, want):
        worst = max(worst, abs(g - w))
print(f"cross-check: {len(rows)} steps, worst difference {worst:.5f}")
assert worst < 0.01, "firmware dead reckoning disagrees with the engine"
