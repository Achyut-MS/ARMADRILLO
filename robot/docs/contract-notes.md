# Contract notes: proposals and gaps (robot side)

Nothing here changes `Mapping/` or the frozen packet shapes. Each item needs
agreement from **Person 1 (schema/engine)** and **sensing/ML**, and most also
need **Person 2 (app)**.

## 1. `landmark_id` on `LANDMARK_SET` (blocks landmark reset with the real app)

The robot accepts an optional string `landmark_id` on `LANDMARK_SET` only.
**The current app never sends it**: `CommandDispatcher.sendLandmarkSet(id)`
validates the id and then emits a bare `LANDMARK_SET`. Until the app sends the
id, pressing the button in the app does nothing on the robot except a log line,
and the app keeps the landmark "pending".

```json
{"v":1,"type":"command","sequence":7,"timestamp_ms":0,"command":"LANDMARK_SET","landmark_id":"LM-01"}
```

## 2. `simulated` flag

`hazard.simulated` is already parsed by the app and is in HARDWARE_HANDOFF.md,
but it is not part of `robot_to_app_v1.schema.json`, which covers only `state`
and `event`. The robot sends `simulated: true` for H2S test mode and for any
hazard built from simulated sensors, and omits it otherwise. `state` packets
carry no flag, so **a simulated position cannot be told apart in the app**.
Proposal: add `hazard` and `telemetry` shapes to the schema, including the flag.

## 3. Clearing ESTOP

The app's "CLEAR LATCH" only stops its ESTOP burst and sends `STOP`. The robot
deliberately does not treat `STOP` as a clear (the app also sends `STOP` in
normal use, including just before `ESTOP`). The robot latch is cleared only
locally (`robot/scripts/clear_estop.sh`). After clearing in the app, drive
buttons look live but the robot stays still until someone runs the script.
Proposal: an explicit `CLEAR_ESTOP` command, if the team wants a remote clear.
The robot publishes `telemetry.estop_latched` so the state is visible.

## 4. Telemetry keys (free-form map, listed for agreement)

| Key | Unit / type | When present |
|---|---|---|
| `methane_v`, `h2s_v` | volts at the sensor output | sensor configured |
| `methane_ppm`, `h2s_ppm` | ppm (uncertified estimate) | preheated and calibrated |
| `methane_preheat_remaining_s`, `h2s_preheat_remaining_s` | seconds | during preheat |
| `methane_simulated`, `h2s_simulated` | boolean | simulated or test-mode values |
| `battery_v` | volts | a battery source exists |
| `estop_latched` | boolean | always |

## 5. Hazard `class` and `confidence`

Gas hazards are plain threshold trips, not ML classifications. Classes are
`methane` and `H2S` (as in `tools/fake_robot`). `confidence` is a fixed value
from config (default 1.0). The demo plan describes "sensor input -> ML
classification -> hazard"; no classifier is in this code. Sensing/ML must say
how a model plugs in and what `confidence` should then mean.

## 6. `DEBRIS_ACTUATE`

Listed in `tools/fake_robot` and contract-proposals.md, not in Mapping Split
section 6. The robot rejects it and logs it. The debris head is not driven.
