# ARMADRILLO Fake Robot Server (tools/fake_robot)

A standalone Python 3 mock server for end-to-end testing of Person 2's Android mobile operator console.

## Features
- **Zero Mapping/ Dependencies**: Imports nothing from `Mapping/` to maintain strict boundary isolation.
- **Framing**: Newline-delimited JSON (`\n`) over TCP (stand-in for unresolved TBD-1 carrier).
- **Golden Session Playback**: Streams `straight_line.json`, `ninety_degree_turn.json`, `s_turn.json`, `stop_start.json`, and `landmark_reset.json`.
- **Bidirectional Commands**: Receives operator motion commands, logs them, and answers `LANDMARK_SET` with a `landmark_applied` event.
- **Fault Injection**:
  - `--stall`: Pauses state packet emissions to trigger `STALE` connection state in the app.
  - `--drop <indices>`: Drops specific packets to test `SequenceGate`.
  - `--dup <indices>`: Duplicates specific packets to test duplicate rejection.
  - `--malformed <index>`: Injects corrupted JSON strings.
  - `--disconnect-after <N>`: Drops the socket connection after N packets to test auto-reconnect backoff and control lost fail-safe.

## Usage
```bash
# Replay Golden Session 1 (Straight Line) at 1x speed on port 8080:
python tools/fake_robot/fake_robot_server.py --session Mapping/golden_sessions/straight_line.json --speed 1.0

# Replay with simulated stall:
python tools/fake_robot/fake_robot_server.py --session Mapping/golden_sessions/landmark_reset.json --stall
```
