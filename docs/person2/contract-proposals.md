# ARMADRILLO Person 2 — Contract & Interface Proposals

## 1. Context & Authority Order
As established in *Mapping Split (Revision 2)*:
- Person 1 owns `robot_to_app_v1.schema.json` and the dead reckoning mapping engine.
- Person 2 owns the mobile operator application and UI.
- Required-but-unowned fields must be drafted as **PROPOSALS** here rather than modified unilaterally in `Mapping/`.

---

## 2. Proposed Contract Extensions (Separate from Section 11 TBDs)
*Note: The official TBDs (TBD-1 through TBD-8) are defined in Mapping Split Section 11. Video streaming, simulated flags, and session IDs are separate architectural proposals.*

### 2.1 Video Stream Transport (MJPEG over HTTP)
Live camera inspection requires high-bandwidth, low-latency video streaming. The mobile operator console architecture isolates this via the `VideoSource` interface.
- **Chosen Standard: Out-of-Band MJPEG over HTTP**:
  - The camera module / companion SBC runs a lightweight HTTP streaming endpoint on `http://192.168.4.1:81/stream` (or configurable host/port).
  - Stream framing format: `multipart/x-mixed-replace; boundary=frame`.
  - Leaves the primary JSON control/telemetry socket completely unburdened by binary video payloads.
  - Fail-safe isolation: If the video stream drops or fails, the mobile app displays `"NO VIDEO"` without impacting map rendering or motor drive controls.

### 2.2 `simulated` Flag on State and Hazard Packets
- **Proposed Field**: `simulated: boolean (optional, default false)` on `StatePacket`, `HazardPacket`, and `TelemetryPacket`.
- **Purpose**: When replaying simulated test fixtures (e.g. H2S gas leak demo or synthetic sewer anomalies), the UI displays a high-visibility yellow header `"SIMULATION ACTIVE — SYNTHETIC SENSOR DATA"` to prevent operator confusion with live field data.

### 2.3 `session_id` for Explicit Reboot Recovery
- **Proposed Field**: `session_id: string (optional)` on `StatePacket`.
- **Purpose**: Enables the mobile app's `SequenceGate` and `SessionRepository` to authoritatively distinguish a robot microcontroller reboot (which resets packet sequence to 0) from temporary Wi-Fi reconnection without restarting the operator's survey path.

### 2.4 Manual Debris Head (Superseded by Drill Proposal)
- Earlier design docs proposed ML-recommended `DEBRIS_ACTUATE`; **no ML is used for now**. Manual control is implemented via the hold-to-run `DRILL_ON` / `DRILL_OFF` commands below.

### 2.5 `landmark_id` on `LANDMARK_SET`
- **Status**: PROPOSAL, not agreed. Needs sign-off from **Person 1 (schema/engine)**. The app side is implemented so the two ends can be integrated; `Mapping/` and `robot_to_app_v1.schema.json` are unchanged.
- **Proposed Field**: `landmark_id: string (optional)` on `CommandPacket`, sent on `LANDMARK_SET` only. The key is omitted (never `null`) on every other command.
- **Purpose**: Tells the robot which surveyed landmark the operator is at. Optional: without it the robot software applies the next landmark (see `robot/docs/contract-notes.md` item 1).
- **Example**: `{"v":1,"type":"command","sequence":7,"timestamp_ms":0,"command":"LANDMARK_SET","landmark_id":"LM-01"}`
- **Open point**: App and robot must use the same surveyed landmark ids; nothing in the protocol shares that list.
- **Update (Dec 2026)**: the app's landmark button now sends `LANDMARK_SET` without `landmark_id`, and the robot applies the next surveyed landmark in listed order.

## Proposal: drill, LED, and landmark reset commands

New app-to-robot commands: `DRILL_ON` (repeated every 100 ms while held),
`DRILL_OFF`, `LED_ON`, `LED_OFF`, and `LANDMARK_RESET`. The robot stops the drill
250 ms after the last `DRILL_ON`, on `STOP`, `ESTOP`, any drive command or a lost
link, and refuses it while driving or latched. A lost link also switches the LED
off. `LANDMARK_RESET` restarts the sequential landmark pointer at index `0`.
Telemetry adds `led_on`, `drill_on`, `drill_simulated`, `landmark_ignored`,
`landmark_ignored_reason`, `landmark_ignored_count`, `landmark_reset`,
`landmark_next_index`, and `landmark_total`.
