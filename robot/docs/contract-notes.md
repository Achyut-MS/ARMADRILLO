# Contract notes: proposals and gaps (robot side)

Nothing here changes `Mapping/` or the frozen packet shapes. Proposals need
agreement from **Person 1 (schema/engine)**, and most also from **Person 2
(app)**.

## 1. `LANDMARK_SET`: the robot chooses the landmark

Team decision (Dec 2026): the app's button sends a bare `LANDMARK_SET` and the
Pi applies the **next surveyed landmark in the order listed** in
`robot/config/landmarks.json`. The `landmark_applied` event tells the app which
one it was. This replaces the earlier rule "missing id: emit nothing".

An optional string `landmark_id` (on `LANDMARK_SET` only) is still accepted and
moves the sequence to the landmark after it. The app code can send it, but the
current button does not. The field is still a proposal for **Person 1**.

The Pi cannot detect where it is: a missed or double press shifts every later
landmark until `LANDMARK_RESET` (or a gateway restart). When a `LANDMARK_SET`
press is ignored (unknown id or exhausted list), the gateway publishes telemetry
keys `landmark_ignored: true`, `landmark_ignored_reason`, and
`landmark_ignored_count` so the app can alert the operator. `LANDMARK_RESET`
restarts the sequence at index `0` and publishes `landmark_reset: true`,
`landmark_next_index`, and `landmark_total`.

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
| `led_on`, `drill_on`, `drill_simulated` | boolean | always (`drill_simulated` only when simulated) |
| `landmark_ignored`, `landmark_ignored_reason`, `landmark_ignored_count` | boolean / string / int | emitted on ignored `LANDMARK_SET` |
| `landmark_reset`, `landmark_next_index`, `landmark_total` | boolean / int / int | emitted on `LANDMARK_RESET` |

## 5. Hazard `class` and `confidence`

**No ML for now** (team decision, Dec 2026). Gas hazards are plain threshold
trips. Classes are `methane` and `H2S` (as in `tools/fake_robot`).
`confidence` is a fixed value from config (default 1.0) and carries no meaning.
`04-gas-sensor-demo-plan.md` still describes an ML classification step, so say
in the demo and report that there is none.

## 6. `DRILL_ON`, `DRILL_OFF`, `LED_ON`, `LED_OFF` (replacing `DEBRIS_ACTUATE`)

`DEBRIS_ACTUATE` (from `tools/fake_robot`) is still rejected and logged. The
debris drill and headlamp use `DRILL_ON` (hold-to-run with 250 ms watchdog),
`DRILL_OFF`, `LED_ON`, and `LED_OFF`, with state reported in `telemetry`
(`drill_on`, `drill_simulated`, `led_on`). Proposal needs sign-off from
**Person 1**.
