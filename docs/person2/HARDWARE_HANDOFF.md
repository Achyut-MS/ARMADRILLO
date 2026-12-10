# ARMADRILLO Person 2 — Hardware Handoff & Microcontroller Integration Guide

## 1. Overview & Architecture
This document provides the authoritative integration specification for the microcontroller, ESP32 bridge, companion computer, and onboard software engineers interfacing with Person 2's native Android mobile operator console.

### 1.1 Gateway / Companion Computer Requirement
Person 1's dead reckoning localization and mapping engine is implemented in Python (`Mapping/Localization/engine.py`). A bare microcontroller (such as an ESP32, STM32, or Arduino) cannot run the full Python runtime or json schema validation pipeline directly.

Therefore, the onboard robot hardware architecture **requires an onboard companion computer / edge gateway** (e.g., Raspberry Pi Compute Module, Jetson Nano, or equivalent embedded Linux SBC) to perform the following core responsibilities:
1. **Execute Localization Engine**: Host and run Person 1's Python dead reckoning mapping engine, processing raw wheel encoder ticks and IMU data.
2. **Multiplex Streams onto Single Inbound Link**: Ingest `state` fixes from the dead reckoning engine, `landmark_applied` events, threshold-based `hazard` detections, and hardware `telemetry` readings, serializing and merging them into the unified single-carrier JSON lines socket stream consumed by the mobile app.
3. **Route Inbound Commands**: Ingest outbound command packets (`FORWARD`, `REVERSE`, `LEFT`, `RIGHT`, `STOP`, `ESTOP`, `LANDMARK_SET`) from the mobile app, acknowledge/log them, and route motor actuation signals down to the real-time microcontroller (MCU) via low-latency UART / SPI / CAN / PWM.

---

## 2. Framing & Transport Layer (TBD-1)
* **Framing**: Newline-delimited JSON (`\n`). Every packet must be serialized as a single-line JSON string followed by `\n` (`0x0A`).
* **Encoding**: UTF-8.
* **Carrier**: TCP socket stream (default `ws://192.168.4.1:8080` or raw TCP port `8080`), Serial UART, or Bluetooth SPP. The mobile app's `TransportClient` abstracts the underlying byte carrier completely.

---

## 3. Robot-to-App Contract (Inbound to App)

All packets sent from the robot to the mobile app must include:
* `"v"`: Schema version integer (must be `1`).
* `"sequence"`: Monotonically increasing `Long` integer starting at `0` for each session.
* `"timestamp_ms"`: Epoch time in integer milliseconds.

### 3.1 State Packet (`type: "state"`)
Expected emission rate: **5–10 Hz (every 100–200ms)**.
```json
{
  "v": 1,
  "type": "state",
  "sequence": 42,
  "timestamp_ms": 1720000000100,
  "position": {
    "x_m": 1.250,
    "y_m": 0.350
  },
  "heading_deg": 45.0,
  "distance_m": 1.298,
  "anchor_id": "LM-01",
  "drift_since_anchor_m": 0.015
}
```
* **Coordinate Frame**:
  - Origin $(0, 0)$: Robot start pose at session initialization.
  - $+X_w$ (Forward): Initial line of travel (points rightward on map).
  - $+Y_w$ (Left): 90° CCW from $+X_w$ (points upward on map).
  - `heading_deg`: Counter-clockwise angle $\theta_w \in [0, 360)^\circ$ from $+X_w$.
  - All distances in metres (`m`), angles in degrees (`deg`).

### 3.2 Landmark Applied Event (`type: "event"`)
Emitted immediately after a landmark anchor is processed.
```json
{
  "v": 1,
  "type": "event",
  "sequence": 43,
  "timestamp_ms": 1720000000150,
  "event": {
    "name": "landmark_applied",
    "id": "LM-01",
    "x_m": 1.250,
    "y_m": 0.350,
    "correction_m": 0.028
  }
}
```

### 3.3 Hazard Packet (`type: "hazard"`)
Emitted whenever the gas monitoring thresholds detect a hazard anomaly.
```json
{
  "v": 1,
  "type": "hazard",
  "sequence": 44,
  "timestamp_ms": 1720000000200,
  "hazard": {
    "class": "crack",
    "confidence": 0.94,
    "x_m": 1.250,
    "y_m": 0.350,
    "simulated": false
  }
}
```
* Unknown hazard classes are accepted as opaque strings and rendered explicitly (`UNKNOWN: <class>`) without crashing.

### 3.4 Telemetry Packet (`type: "telemetry"`)
Emitted at 1–2 Hz for diagnostic monitoring.
```json
{
  "v": 1,
  "type": "telemetry",
  "sequence": 45,
  "timestamp_ms": 1720000000300,
  "telemetry": {
    "battery_v": 12.4,
    "temp_c": 28.5,
    "current_a": 1.2
  }
}
```

---

## 4. App-to-Robot Contract (Outbound Commands)

All commands emitted from the mobile app follow the format:
```json
{
  "v": 1,
  "type": "command",
  "sequence": 0,
  "timestamp_ms": 1720000000000,
  "command": "FORWARD"
}
```

### 4.1 Supported Command Enums
| Command | Behavior Expected on Robot Microcontroller |
| :--- | :--- |
| `FORWARD` | Drive crawler forward along current heading. |
| `REVERSE` | Drive crawler backward. |
| `LEFT` | Pivot/steer left (CCW). |
| `RIGHT` | Pivot/steer right (CW). |
| `STOP` | Stop drive motors immediately. |
| `ESTOP` | **EMERGENCY STOP**: Cut all motor power instantly, latch safety state, acknowledge immediately. |
| `LANDMARK_SET` | Inform robot localization engine that a landmark anchor has been reached. |

### 4.2 Emergency Stop (ESTOP) Critical Rules
1. **Immediate & Repeated Burst**: `ESTOP` bypasses all queues and motion strategies, is sent immediately, and is repeated at 20 Hz (every 50ms) by the mobile app until the latch is cleared.
2. **Latch-Clear Behavior**: ESTOP latches the app in an emergency stop state. To resume driving, the operator must explicitly trigger "CLEAR LATCH" and confirm via a safety confirmation dialog ("Clear Emergency Stop?").
3. **Delivery Feedback ("ESTOP NOT DELIVERED")**: If the link is disconnected or socket send operations fail while ESTOP is latched, the app displays a prominent pulsing `ESTOP NOT DELIVERED` banner to warn the operator that the stop packet could not be verified over the network.
4. **Hardware Execution**: The microcontroller/companion computer must prioritize `ESTOP` packet reception in an ISR or high-priority task. Once received, motor power must be killed in hardware/PWM within $< 20\text{ ms}$.

### 4.3 Robot-Side Motion Watchdog Requirement
* **Autonomous Fail-Safe**: The robot microcontroller and motor driver firmware **MUST** implement a hardware/software motion watchdog timer (recommended threshold: **$250\text{ ms}$**).
* **Watchdog Rule**: In the default `RepeatedKeepAlive` driving strategy, the app emits motion command pulses continuously at 10 Hz (every 100ms). If the robot ceases receiving motion command packets for $> 250\text{ ms}$ (due to Wi-Fi disconnect, packet loss, app suspension, or socket stall), the robot must **autonomously halt all drive motors immediately**. The robot must NEVER continue moving blindly on stale commands.

### 4.4 Physical Kill Switch Recommendation (Safety Disclaimer)
* **Non-Safety-Rated Notice**: The mobile application's software ESTOP operates over wireless/TCP network links and is **NOT a safety-rated (SIL / PL) stop mechanism**. Network latency, socket buffer stalls, or RF interference can delay packet arrival.
* **Physical Kill Switch Recommendation**: The physical robot crawler hardware **MUST** incorporate a hardwired physical emergency kill switch / power interrupter on the chassis or umbilical tether that physically cuts power to all drive actuators and hazardous loads independently of software state.

---

## 5. Sequence & Staleness Rules
1. **Sequence Monotonicity**: Sequences must start at 0 and increase strictly monotonically (`0, 1, 2, ...`).
2. **No Duplicates**: The mobile app's `SequenceGate` rejects duplicates and out-of-order packets.
3. **Heartbeat / Stale Threshold**: If the app receives no state packet for $> 1500\text{ ms}$ while connected, the robot marker is visually degraded (dashed/grayscale) and flagged as `"POSITION STALE"`. The robot must maintain 5–10 Hz state transmissions even while stationary.

---

## 6. Open Contract Proposals (Pending Formal Sign-off)

The following proposals are documented in `docs/person2/contract-proposals.md` and await inclusion in Person 1's schema:
1. **`simulated` boolean field**: Optional flag on state/hazard packets to distinguish synthetic lab tests from real pipe inspections.
2. **`session_id` string field**: Enables the mobile app to automatically detect microcontroller reboots versus temporary network drops without resetting the survey path.
3. **Video Stream Transport**: Out-of-band HTTP MJPEG stream (`http://192.168.4.1:81/stream`) to prevent JSON socket saturation.

---

## 7. Step-by-Step Bring-Up Checklist

Follow these exact steps when integrating real hardware:
1. **Network Connection**:
   - Connect mobile device to ESP32 Wi-Fi AP (`ARMADRILLO_ROBOT`, IP `192.168.4.1`).
2. **Transport Configuration**:
   - In App Settings, select `StreamTransportClient` and verify target IP `192.168.4.1:8080`.
3. **Golden Trajectory Validation**:
   - Stream one golden trajectory (e.g. `straight_line.json`) through the microcontroller bridge.
   - Verify on-screen path matches the reference coordinates $(x=0.5\text{m}, y=0.0\text{m})$.
4. **Hazard Marker Confirmation**:
   - Inject a test hazard packet; verify the badge appears at the metric coordinates.
5. **ESTOP Verification**:
   - Press the big red ESTOP button while driving; confirm motors stop instantly and ESTOP burst packets are received on the microcontroller UART/console.
6. **Staleness on Cable Pull**:
   - Disconnect communication cable; verify the app transitions to `DISCONNECTED`, displays `Link Lost`, and shows `CONTROL LOST`.

---

## 8. Integration Checklist (Section 8.2)

| Subsystem / Interface | Integration Requirement | Status |
| :--- | :--- | :--- |
| **TCP / WebSocket Framing** | Newline-delimited JSON (`\n`) streaming over TCP port 8080 | **READY** (Verified via `StreamTransportClient`) |
| **State Packet Telemetry** | 5–10 Hz rate, $x, y, \theta$ in metres & degrees, sequence starting at 0 | **READY** (Verified across 5 Golden Sessions) |
| **Zero Extrapolation Rule** | App stores only received state positions; no local dead reckoning | **VERIFIED** (100% pure received path polyline) |
| **Unknown Hazard / Telemetry** | Unknown strings rendered explicitly without crashing | **VERIFIED** (Tested with custom classes & keys) |
| **Staleness Tracking** | Stale status triggered after 1.5s timeout with fix age counter | **VERIFIED** (Tested via stall injection) |
| **ESTOP Priority** | Immediate emission at 20 Hz, unblocked by navigation or queue | **VERIFIED** (Tested with saturated loopback stream) |
| **Fail-Safe Control** | Link drop stops command emission and displays `CONTROL LOST` | **VERIFIED** (Tested on disconnect) |
| **Camera Feed Seam** | Placeholder panel with proposed HTTP stream endpoint | **READY** (Documented in proposals) |
| **Debris Assist Seam** | Manual operator drill/debris panel (disabled when not fitted) | **READY** (Documented in proposals) |
| **Companion Computer** | Linux SBC (RPi/Jetson) running Python engine & stream multiplexer | **SPECIFIED** (Section 1.1) |
| **Motion Watchdog** | Robot halts autonomously if keep-alives stop for $> 250\text{ ms}$ | **REQUIRED** (Section 4.3) |
| **Physical Kill Switch** | Hardwired chassis / tether power interrupter (App ESTOP is non-SIL) | **RECOMMENDED** (Section 4.4) |
