# ARMADRILLO Person 2 — Contract & Interface Proposals

## 1. Context & Authority Order
As established in *Mapping Split (Revision 2)*:
- Person 1 owns `robot_to_app_v1.schema.json` and the dead reckoning mapping engine.
- Person 2 owns the mobile operator application and UI.
- Required-but-unowned fields must be drafted as **PROPOSALS** here rather than modified unilaterally in `Mapping/`.

---

## 2. Proposed Contract Extensions (Separate from Section 11 TBDs)
*Note: The official TBDs (TBD-1 through TBD-8) are defined in Mapping Split Section 11. Video streaming, simulated flags, and session IDs are separate architectural proposals.*

### 2.1 Video Stream Transport (Architectural Proposal)
Live camera inspection requires high-bandwidth, low-latency video streaming. The mobile operator console architecture isolates this via the `VideoSource` interface.
Two candidate transport architectures are proposed for Person 1 / Hardware evaluation:
1. **Candidate A (Out-of-Band HTTP MJPEG / RTSP Stream)**:
   - Camera module on ESP32-CAM / companion SBC runs a dedicated web server on `http://192.168.4.1:81/stream`.
   - Leaves the primary JSON control/telemetry socket unburdened by binary video payloads.
2. **Candidate B (Multiplexed Tether Framing)**:
   - Single TCP/WebSocket stream multiplexing binary video frames and JSON contract packets with a 1-byte packet type prefix.

### 2.2 `simulated` Flag on State and Hazard Packets
- **Proposed Field**: `simulated: boolean (optional, default false)` on `StatePacket`, `HazardPacket`, and `TelemetryPacket`.
- **Purpose**: When replaying simulated test fixtures (e.g. H2S gas leak demo or synthetic sewer anomalies), the UI displays a high-visibility yellow header `"SIMULATION ACTIVE — SYNTHETIC SENSOR DATA"` to prevent operator confusion with live field data.

### 2.3 `session_id` for Explicit Reboot Recovery
- **Proposed Field**: `session_id: string (optional)` on `StatePacket`.
- **Purpose**: Enables the mobile app's `SequenceGate` and `SessionRepository` to authoritatively distinguish a robot microcontroller reboot (which resets packet sequence to 0) from temporary Wi-Fi reconnection without restarting the operator's survey path.

### 2.4 ML Debris Actuation Workflow
- **Proposed Workflow**: 
  - Robot ML model emits `hazard` or `recommendation` for debris actuation.
  - UI displays recommendation and enables manual operator confirmation.
  - Upon operator tap, app emits `{"v":1,"type":"command","command":"DEBRIS_ACTUATE"}`.
  - Safety rule: Robot ML never auto-fires without operator confirmation.
