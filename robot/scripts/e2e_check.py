#!/usr/bin/env python3
"""Drive a running robot the way the app does and check what comes back.

    python -m robot.scripts.e2e_check [--host 127.0.0.1]

THIS SENDS DRIVE COMMANDS AND LATCHES ESTOP. Against a non-local host it needs
--moves-the-robot. Clear the latch afterwards with robot/scripts/clear_estop.sh.
Assumes the fully simulated config (landmarks SIM-01 and SIM-02 exist).
"""

import argparse
import json
import socket
import sys
import threading
import time
import urllib.request


class Link:
    def __init__(self, host, port):
        self.socket = socket.create_connection((host, port), timeout=5)
        self.packets = []
        self.sequence = 0
        threading.Thread(target=self._read, daemon=True).start()

    def _read(self):
        try:
            for line in self.socket.makefile("r", encoding="utf-8"):
                self.packets.append(json.loads(line))
        except OSError:
            pass

    def send(self, command, **extra):
        packet = {"v": 1, "type": "command", "sequence": self.sequence,
                  "timestamp_ms": time.time_ns() // 1_000_000, "command": command, **extra}
        self.sequence += 1
        self.socket.sendall((json.dumps(packet) + "\n").encode())

    def last(self, kind):
        return next((p for p in reversed(self.packets) if p["type"] == kind), None)

    def count(self, kind):
        return sum(p["type"] == kind for p in self.packets)

    def hold(self, command, seconds):
        for _ in range(round(seconds * 10)):
            self.send(command)
            time.sleep(0.1)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=8080)
    parser.add_argument("--video-port", type=int, default=8081)
    parser.add_argument("--moves-the-robot", action="store_true")
    args = parser.parse_args()
    if args.host not in ("127.0.0.1", "localhost") and not args.moves_the_robot:
        sys.exit("refusing: this drives the robot. Add --moves-the-robot if that is safe.")

    failures = []

    def check(name, ok, detail=""):
        print(f"{'PASS' if ok else 'FAIL'}  {name} {detail}")
        if not ok:
            failures.append(name)

    link = Link(args.host, args.port)
    time.sleep(2.0)
    states = link.count("state")
    check("state at about 10 Hz while idle", 17 <= states <= 23, f"({states} in 2 s)")

    link.hold("FORWARD", 2.0)
    link.send("STOP")
    time.sleep(0.3)
    moved = link.last("state")["distance_m"]
    check("FORWARD keep-alive moves the robot", moved > 0.05, f"({moved:.3f} m)")

    link.send("FORWARD")  # a single command, then silence
    time.sleep(0.7)
    first = link.last("state")["distance_m"]
    time.sleep(0.5)
    second = link.last("state")["distance_m"]
    check("watchdog stops after silence", first == second and first - moved < 0.08,
          f"(+{first - moved:.3f} m)")

    def applied(**extra):
        before = link.count("event")
        link.send("LANDMARK_SET", **extra)
        time.sleep(0.4)
        return link.last("event")["event"]["id"] if link.count("event") > before else None

    check("LANDMARK_SET with id applies it", applied(landmark_id="SIM-01") == "SIM-01")
    check("LANDMARK_SET without id applies the next one", applied() == "SIM-02")
    check("LANDMARK_SET with unknown id emits nothing", applied(landmark_id="NOPE") is None)

    link.send("DEBRIS_ACTUATE")
    link.send("ESTOP")
    time.sleep(0.3)
    stopped = link.last("state")["distance_m"]
    link.hold("FORWARD", 1.0)
    link.send("STOP")
    link.hold("FORWARD", 0.5)
    time.sleep(1.2)
    check("ESTOP survives STOP and FORWARD", link.last("state")["distance_m"] == stopped)
    check("telemetry reports the latch", link.last("telemetry")["telemetry"]["estop_latched"] is True)

    sequences = [p["sequence"] for p in link.packets]
    check("one sequence from 0 with no gaps", sequences == list(range(len(sequences))))

    try:
        from jsonschema import Draft202012Validator

        from ..config.loader import ROBOT_DIR

        schema = json.loads((ROBOT_DIR.parent / "Mapping/schema/robot_to_app_v1.schema.json").read_text())
        validator = Draft202012Validator(schema)
        checked = [p for p in link.packets if p["type"] in ("state", "event")]
        for packet in checked:
            validator.validate(packet)
        check("state/event match the schema", True, f"({len(checked)} packets)")
    except ImportError:
        print("SKIP  schema validation (jsonschema not installed)")

    try:
        url = f"http://{args.host}:{args.video_port}/stream"
        with urllib.request.urlopen(url, timeout=5) as response:
            head = response.read(4000)
        check("MJPEG stream serves JPEG frames",
              "boundary=frame" in response.headers["Content-Type"] and b"\xff\xd8" in head)
    except OSError as error:
        check("MJPEG stream serves JPEG frames", False, str(error))

    link.socket.close()
    print("FAILED: " + ", ".join(failures) if failures else "ALL CHECKS PASSED")
    print("The ESTOP latch is still set: run robot/scripts/clear_estop.sh")
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    main()
