# Person 2 — Mobile Operator Application & 2D Map Renderer Design Specification

**Project**: ARMADRILLO (Confined-Space Sewer/Pipe Inspection Crawler)  
**Document**: Architecture and Technical Specification for Person 2  
**Date**: 2026-09-21 (Revision 3)  
**Status**: Approved Design Specification (Pre-Implementation)  
**Authoritative Reference**: `Mapping Split.docx` (Revision 2), superseding older 3D mapping proposals in `03-mapping-cg.md`.

---

## 1. System Context, Boundaries & Scope

### 1.1 Role & Responsibility Boundaries
ARMADRILLO is a remotely operated sewer inspection crawler. The operator interface is a dedicated Android mobile application built with **Kotlin and Jetpack Compose**.

* **Person 2 Ownership (In Scope)**:
  * Mobile operator application shell, responsive UI layout (portrait stacked & landscape split-console).
  * 2D top-down map renderer with hardware-accelerated Compose Canvas and pure world-to-screen coordinate math.
  * Motion controls (FORWARD, REVERSE, LEFT, RIGHT, STOP), latched Emergency Stop (ESTOP), and stationary Landmark reset (LANDMARK_SET).
  * Feature-flagged `DEBRIS_ACTUATE` two-step safety control (hidden by default pending owner ratification).
  * App-side transport client abstraction with dual implementations: offline Golden Session replayer (supporting both bare JSON and wrapped JSONL) and live WebSocket client (proposed v1 transport).
  * Robust monotonic packet parser, schema version validation (`v: 1`), sequence validation, reboot recovery, and direction-tagged JSONL logging.
  * Dual staleness monitoring (link age vs. position age) using the app's monotonic clock (`AppClock`).
  * Generic telemetry grid with stale indicators, dynamic units, and uncalibrated sensor disclaimers.
  * Opaque hazard event rendering, clustering, haptic/banner alerts, and simulation indicators.
* **Strict Non-Ownership (Out of Scope / Off-Limits)**:
  * **No Dead Reckoning / Localization Arithmetic**: Person 1's `(x_m, y_m, heading_deg, distance_m)` is authoritative. The app never computes a second position estimate, never smooths values back into the state, and never extrapolates forward in time.
  * **No 3D / Mesh Rendering**: No Three.js, TubeGeometry, OpenGL meshes, or SLAM.
  * **No Hazard Classification / ML**: The app renders hazard events exactly as received; confidence scoring and ML models belong to the Sensing/ML workstream.
  * **No Motor Drivers / Firmware Execution**: The app emits command packets; execution is handled by Robot Control.
  * **Live Video Feed (Working Assumption)**: Camera feed is assumed to be handled out-of-band via a separate dedicated tether/RTSP pipeline or secondary monitor. If the team requires video inside this app, an RTSP/MJPEG video surface overlay must be added as an explicit scope expansion (tracked as an open proposal in Section 8).

### 1.2 Upstream Project Documentation Notes
* `Mapping Split.docx` Revision 2 supersedes `03-mapping-cg.md`. All references to 3D tube extrusion in older repo documentation are obsolete.
* The team must secure formal instructor sign-off for evaluating the Computer Graphics pillar on a real-time 2D spatial canvas with matrix transformations, dynamic viewport scaling, coordinate frame inversion, and safety-critical HUD diagnostics instead of the rejected 3D tube.

---

## 2. Frozen Contract Data Models & Serialization

All network interchange uses strict polymorphic JSON with `encodeDefaults = true`, `ignoreUnknownKeys = true`, and `classDiscriminator = "type"`.

### 2.1 Central Serializer Configuration
```kotlin
package org.armadillo.mobile.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

val ContractJson = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
    classDiscriminator = "type"
}

object FeatureFlags {
    var ENABLE_DEBRIS_CONTROL: Boolean = false // Hidden until ratified in contract by Person 1 & Robot Control
}
```

### 2.2 Common Types & Command Enum
```kotlin
@Serializable
enum class CommandType {
    FORWARD, REVERSE, LEFT, RIGHT, STOP, ESTOP, LANDMARK_SET, DEBRIS_ACTUATE
}

@Serializable
data class PositionM(
    val x_m: Double,
    val y_m: Double
)
```

### 2.3 Tolerant Sealed Packet Hierarchy
```kotlin
@Serializable
sealed interface ContractPacket {
    val v: Int
    val sequence: Long
    val timestamp_ms: Long
}

@Serializable
@SerialName("state")
data class StatePacket(
    override val v: Int = 1,
    override val sequence: Long,
    override val timestamp_ms: Long,
    val position: PositionM,
    val heading_deg: Double,           // [0, 360) CCW from +X
    val distance_m: Double,
    val anchor_id: String? = null,
    val drift_since_anchor_m: Double? = null, // Advisory uncertainty or distance (tracked in Section 8)
    val session_id: String? = null,    // Proposed to Person 1: MCU boot UUID for deterministic reboot detection
    val estop_active: Boolean? = null, // Proposed to Robot Control: confirmation of motor cutoff from robot
    val simulated: Boolean = false     // Proposed to Sensing/ML: session-level simulation indicator
) : ContractPacket

@Serializable
@SerialName("event")
data class EventPacket(
    override val v: Int = 1,
    override val sequence: Long,
    override val timestamp_ms: Long,
    val event: JsonObject              // Tolerant to future event types; inspected safely by event["name"]
) : ContractPacket

// Helper to safely extract landmark_applied data. If mandatory fields are missing, returns null (counted as malformed)
data class LandmarkAppliedData(
    val id: String,
    val x_m: Double,
    val y_m: Double,
    val correction_m: Double
)

fun EventPacket.asLandmarkApplied(): LandmarkAppliedData? {
    val name = (event["name"] as? JsonPrimitive)?.content ?: return null
    if (name != "landmark_applied") return null
    val id = (event["id"] as? JsonPrimitive)?.content ?: return null
    val xm = (event["x_m"] as? JsonPrimitive)?.doubleOrNull ?: return null
    val ym = (event["y_m"] as? JsonPrimitive)?.doubleOrNull ?: return null
    val corr = (event["correction_m"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
    return LandmarkAppliedData(id, xm, ym, corr)
}

@Serializable
@SerialName("hazard")
data class HazardPacket(
    override val v: Int = 1,
    override val sequence: Long,
    override val timestamp_ms: Long,
    val hazard: HazardData
) : ContractPacket

@Serializable
data class HazardData(
    @SerialName("class")
    val hazardClass: String,           // Opaque string (TBD-4 in Section 8)
    val confidence: Double,
    val x_m: Double,
    val y_m: Double,
    val simulated: Boolean = false     // Flag for H2S test mode
)

@Serializable
@SerialName("telemetry")
data class TelemetryPacket(
    override val v: Int = 1,
    override val sequence: Long,
    override val timestamp_ms: Long,
    val telemetry: Map<String, JsonElement>, // Arbitrary key-value metrics (TBD-6 in Section 8)
    val simulated: Boolean = false
) : ContractPacket

@Serializable
@SerialName("command")
data class CommandPacket(
    override val v: Int = 1,
    override val sequence: Long,
    override val timestamp_ms: Long,
    val command: CommandType
) : ContractPacket
```

### 2.4 Pre-Decode Version Inspection & Safe Parsing
Crash-proof against non-object JSON (`123`, `[]`, strings) and non-primitive `v`:
```kotlin
sealed interface ParseResult {
    data class Success(val packet: ContractPacket) : ParseResult
    data class ProtocolMismatch(val foundVersion: Int?, val raw: String) : ParseResult
    data class MalformedJson(val error: String, val raw: String) : ParseResult
}

fun parseIncomingPacket(raw: String): ParseResult {
    val element = try {
        Json.parseToJsonElement(raw)
    } catch (e: Exception) {
        return ParseResult.MalformedJson(e.message ?: "Malformed JSON", raw)
    }
    val obj = element as? JsonObject ?: return ParseResult.MalformedJson("Root is not a JSON object", raw)
    val v = (obj["v"] as? JsonPrimitive)?.intOrNull
    if (v != 1) {
        return ParseResult.ProtocolMismatch(v, raw)
    }
    return try {
        ParseResult.Success(ContractJson.decodeFromJsonElement<ContractPacket>(obj))
    } catch (e: Exception) {
        ParseResult.MalformedJson(e.message ?: "Schema decoding error", raw)
    }
}
```

---

## 3. Transport Layer, Reconnection & Logging

### 3.1 Proposed Primary Transport: RFC 6455 WebSocket
* **Primary Protocol (Proposed for v1)**: OkHttp WebSocket connecting to `ws://192.168.4.1:8080` (or configured IP).
* **Ping / Keep-Alive**: Configurable `pingInterval(3, TimeUnit.SECONDS)`. *Pre-requisite: Verify that the ESP32 WebSocket library answers RFC 6455 ping frames with pong frames before enabling.*
* **Fallback TCP Framing**: If raw TCP is used, framing is strictly newline-delimited (`\n`).
* **Network Binding**: Uses `ConnectivityManager.requestNetwork` with `NetworkRequest.Builder().addTransportType(TRANSPORT_WIFI).build()` and calls `connectivityManager.bindProcessToNetwork(network)`. OkHttpClient is built using `network.socketFactory`.
* **Cleartext Config**: `network_security_config.xml` explicitly permits cleartext for domain `192.168.4.1`.

### 3.2 Dual-Format Session Replayer (`ReplayTransportClient`)
Supports both recording formats transparently:
1. **Bare Contract JSON**: Line-by-line bare objects (`{"v":1,"type":"state",...}`). Paced using relative differences in packet `timestamp_ms`. (Standard for Person 1's Golden Sessions 1–5).
2. **Wrapped JSONL**: Recorded field logs `{"dir":"rx","t_app_ms":1720000000100,"raw":"..."}`. Paced using `t_app_ms` deltas.
* In step-by-step or paused mode, the replayer signals `StalenessTracker` to pause elapsed time checks, preventing false stale triggers.

### 3.3 Sequence Validation, Baseline Reset & Reboot Recovery
To prevent breaking continuous paths during plain Wi-Fi drops, the reconnection logic cleanly separates validator baselining from map session resets:

```kotlin
class SequenceValidator(
    private val onSessionReset: (reason: String) -> Unit,
    private val onSuspectedReset: (warning: String) -> Unit
) {
    var lastSeenSequence: Long? = null
        private set
    var currentSessionId: String? = null
        private set
    var sessionDuplicateCount: Long = 0
        private set
    var cumulativeDuplicateCount: Long = 0
        private set
    private var lastReportedDistance: Double? = null

    /**
     * Rule 1: Validator baseline after reconnect.
     * Prevents wrongly dropping packets after a temporary network drop,
     * WITHOUT splitting the path or resetting the session.
     */
    fun onReconnect() {
        if (currentSessionId == null) {
            lastSeenSequence = null
        }
    }

    /**
     * Validates incoming packet and determines session continuity.
     */
    fun validate(packet: ContractPacket): Boolean {
        // 1. Authoritative reboot detection via proposed session_id
        if (packet is StatePacket && packet.session_id != null) {
            if (currentSessionId != null && packet.session_id != currentSessionId) {
                currentSessionId = packet.session_id
                lastSeenSequence = packet.sequence
                lastReportedDistance = packet.distance_m
                onSessionReset("Robot rebooted (session_id changed)")
                return true
            }
            currentSessionId = packet.session_id
        }

        // 2. Fallback heuristic when session_id is absent: sharp distance drop or origin jump
        if (packet is StatePacket && currentSessionId == null) {
            val prevDist = lastReportedDistance
            if (prevDist != null && prevDist > 5.0 && packet.distance_m < 0.5) {
                onSuspectedReset("Possible robot restart detected (distance reset from ${prevDist}m to ${packet.distance_m}m)")
            }
            lastReportedDistance = packet.distance_m
        }

        val last = lastSeenSequence
        if (last == null) {
            lastSeenSequence = packet.sequence
            return true
        }

        return when {
            packet.sequence > last -> {
                lastSeenSequence = packet.sequence
                true
            }
            packet.sequence == last -> {
                sessionDuplicateCount++
                cumulativeDuplicateCount++
                false // Drop duplicate
            }
            else -> { // packet.sequence < last on established connection
                lastSeenSequence = packet.sequence
                onSessionReset("Sequence rolled back on link ($last -> ${packet.sequence})")
                true
            }
        }
    }
}
```

---

## 4. Command Pipeline, Timing Strategies & Safety

### 4.1 Invariants & Proposed Firmware Requirements
* **Polymorphic Serialization**: Outgoing commands always encoded via `ContractJson.encodeToString<ContractPacket>(cmd)`.
* **Proposed Firmware Watchdog**: *Robot firmware must halt all motor actuation if no valid motion command arrives within a configurable timeout (300 to 500 ms) while moving.*
* **Sequence-Agnostic E-Stop**: *Robot firmware must never gate STOP or ESTOP commands on sequence monotonicity.* Commands are accepted even after an app restart resets the outgoing sequence to 0.

### 4.2 Resilient Keep-Alive Driving Loop
* **Cadence**: Emits active motion command every 50ms (`20 Hz`).
* **Queue Congestion Filtering**:
  * If `ws.queueSize() > 0`, the current frame is dropped (skipped without buffering).
  * If queue congestion persists continuously for $> 200\text{ ms}$ (4 consecutive dropped frames), the loop halts, motion stops, and the UI displays `"Motion command dropped (link congested)"`.
* **Touch & Lifecycle Safety**:
  * Halts immediately on pointer-cancel, finger drag outside button bounds, multi-touch (last press wins), window focus loss, or Activity lifecycle events (`ON_PAUSE`, `ON_STOP`).
  * On clean button release: Emits a rapid burst of 3 `STOP` commands.

### 4.3 High-Assurance Emergency Stop (ESTOP)
* **Immediate Priority Send**: Bypasses all queues.
* **Burst Repetition**: Emits ESTOP at `20 Hz` for 1.5 seconds (30 packets) verified using virtual-time unit tests.
* **Software Latching**: After ESTOP, driving controls enter `LATCHED_ESTOP` mode. D-pad presses are ignored. Requires a deliberate 2-second hold on "Re-arm Controls" to unlock.
* **Safety Honesty**: UI displays `"E-STOP SENT (software stop, not confirmed by robot hardware)"` unless `estop_active == true` is reported by the robot. Reports explicitly note that true safety requires an electromechanical hardware power cutoff.

### 4.4 Stationary Landmark Confirmation & Late Arrival Handling
* Disabled while moving.
* On press: Emits `LANDMARK_SET`, transitions button to `PENDING` with spinner, starts 3.0s timer. Subsequent taps debounced.
* **Normal Resolution**: When `landmark_applied` event arrives within 3.0s, pin is plotted and button confirms green.
* **Late Resolution**: If `landmark_applied` arrives *after* the 3.0s timeout, the app still plots the landmark pin and clears the unconfirmed warning. The UI notes that manual retries may cause duplicate landmarks.
* **Missing Fields**: If an incoming `landmark_applied` event lacks `id`, `x_m`, or `y_m`, it is counted as a malformed event, an error is incremented, and no pin is plotted.

### 4.5 Safety-Critical Debris Head Confirmation (`DEBRIS_ACTUATE`)
* Hidden behind `FeatureFlags.ENABLE_DEBRIS_CONTROL` until ratified.
* Never triggered automatically by ML classification.
* Two-step confirmation: Operator taps "Arm Debris Head", then must tap "Confirm Clear" within 5 seconds. Disabled while moving; blocked while ESTOP is latched.

---

## 5. 2D Map Renderer & World-to-Screen Math

### 5.1 Coordinate Frames & World-Space Viewport
* World Frame: $+X_w$ forward, $+Y_w$ 90° CCW (left), heading $\theta_w \in [0, 360)$ CCW from $+X_w$.
* Screen Frame: Top-left $(0, 0)$, $+X_s$ right, $+Y_s$ down.

```kotlin
data class ViewportState(
    val centerWorldXm: Double = 0.0,
    val centerWorldYm: Double = 0.0,
    val scaleDpPerM: Float = 50f,
    val canvasWidthPx: Float = 0f,
    val canvasHeightPx: Float = 0f,
    val density: Float = 1.0f
) {
    val scalePxPerM: Float get() = scaleDpPerM * density

    fun worldToScreen(x_m: Double, y_m: Double): Offset {
        val sx = (canvasWidthPx / 2f) + ((x_m - centerWorldXm) * scalePxPerM).toFloat()
        val sy = (canvasHeightPx / 2f) - ((y_m - centerWorldYm) * scalePxPerM).toFloat()
        return Offset(sx, sy)
    }

    fun screenToWorld(sx: Float, sy: Float): PositionM {
        val xm = centerWorldXm + ((sx - (canvasWidthPx / 2f)) / scalePxPerM)
        val ym = centerWorldYm - ((sy - (canvasHeightPx / 2f)) / scalePxPerM)
        return PositionM(xm, ym)
    }

    fun normalizedScreenHeadingDeg(headingDeg: Double): Float =
        (((-headingDeg % 360.0) + 360.0) % 360.0).toFloat()
}
```

### 5.2 Rendering Dynamics & Invariants
* **Rotation Invariance**: Canvas resize preserves `(centerWorldXm, centerWorldYm)`. Map never jumps.
* **Focal Pinch-Zoom**: Uses `screenToWorld` to ensure the world coordinate under the user's fingers remains stationary during zoom.
* **Adaptive 1-2-5 Grid**: Spacing chosen from $\{0.1, 0.2, 0.5, 1, 2, 5, 10, 20\}\text{ m}$ keeping lines 40–100 px apart.
* **Safe Reset View**: Enforces minimum $2\text{ m} \times 2\text{ m}$ extent to prevent divide-by-zero on single-point paths.
* **Follow-Robot**: Smoothly centers on robot over 150ms on each `StatePacket`. Manual pan disables follow.

### 5.3 Layer Hierarchy & Non-Modal Inspections
1. **Grid & Scale Bar**: Adaptive meter lines and dynamic scale legend.
2. **Multi-Segment Path**: Incremental buffer ($\Delta d \ge 2\text{ cm}$); post-landmark jumps drawn with dashed correction lines; prior reboot segments ghosted at 30% opacity.
3. **Start & Landmark Pins**: Origin bullseye and landmark pins with ID and correction text.
4. **Clustered Hazards**: Hazards of same class within 0.5m merged into a single badge. `[SIM]` tag shown on simulated events; unknown classes render `"UNKNOWN: <class>"`.
5. **Off-Screen Edge Pointers**: Arrows point toward off-screen robot and hazards when Follow mode is OFF.
6. **Robot Marker & Staleness**: Arrow/crawler icon rotated via `normalizedScreenHeadingDeg`. If `positionAgeMs > 1500ms`, fades to 40% grayscale with dashed heading and `"POSITION STALE (${age}s)"`.
7. **Non-Modal Hazard Inspection Panel**: Tapping a hazard marker slides out an embedded HUD panel inside the map area. *Never opens a modal dialog or modal bottom sheet and never obscures the fixed bottom control bar.*

---

## 6. UI Layout, Telemetry & Operational HUD

### 6.1 Adaptive Layout Architecture
* `FLAG_KEEP_SCREEN_ON` enabled. Orientation locked during active driving run.
* **Landscape**: Map on left (60%); Controls, Telemetry, and Hazard Alerts on right (40%).
* **Portrait**: Map on top (45%); scrollable Telemetry & Alerts in middle; Driving D-pad and ESTOP pinned permanently in a fixed bottom bar.
* **Zero Modal Windows**: All dialogs, sheets, and popups are strictly prohibited during operation to ensure driving controls and ESTOP are never obscured.

### 6.2 Telemetry Panel, Gas Sensor Honesty & Simulation Banner
* **Uncalibrated Readings Disclaimer**: Gas sensors explicitly labeled: `"Methane (MQ-4): ~120 ppm (uncalibrated)"`.
* **Telemetry Staleness**: If telemetry packets stop arriving for $> 1500\text{ ms}$, values fade to gray with an age counter.
* **Simulation Banner**: If `simulated == true` is detected on any state, hazard, or telemetry packet (live or replayed), a sticky high-visibility yellow header displays `"SIMULATION ACTIVE — SYNTHETIC SENSOR DATA"`. Clears automatically if no simulated packets arrive for 10 seconds. Replaying the H2S demo triggers this banner so offline review can never be mistaken for real gas.

### 6.3 Diagnostic Bar & Command Disparity
* **Link Status**: `Connected`, `Connecting`, `Reconnecting`, `Disconnected`.
* **Staleness Latency**: Displays link age and position age in tenths of a second.
* **TX Pulse**: Real-time visual feedback of outgoing command emissions.
* **Command Disparity Alert**: If driving command is active for $> 500\text{ ms}$ while state packets report no change in distance, displays: `"Commanded FORWARD — robot not moving (check obstruction/tether)"`.
* **Hazard Alert**: New hazards trigger haptic vibration pulse and a dismissible top banner.

---

## 7. Automated Testing, Fixtures & Verification

### 7.1 Five Contract Golden Sessions
1. **Golden Session 1 (Straight Line)**: 10m forward along $+X$. Verified: final $y \approx 0$, heading $= 0^\circ$.
2. **Golden Session 2 (90° Left Turn)**: 5m forward, 90° CCW turn, 5m forward. Verified: final heading $= 90^\circ$, visual upward path.
3. **Golden Session 3 (S-Turn)**: Alternating curves. Verified: smooth polyline without coordinate distortion.
4. **Golden Session 4 (Stop/Start & Unequal Travel)**: Start/stop sequence. Verified: zero drift during stationary periods.
5. **Golden Session 5 (Landmark Reset)**: Path drift followed by `landmark_applied`. Verified: dashed correction bridge, landmark marker plotted, uncertainty radius reset.

### 7.2 Edge-Case Fixtures & Failure Mode Tests
1. **Three Reconnection & Reboot Fixtures**:
   * **Fixture A (Reconnect without reboot)**: Feed $S=50 \to \text{disconnect} \to S=51$. Assert: validator accepts 51 as fresh baseline, path remains continuous in single segment, no restart banner shown.
   * **Fixture B (Reboot with `session_id`)**: Feed $S=50 (\text{session A}) \to S=1 (\text{session B})$. Assert: validator resets, starts `PathSegment(2)`, cumulative rejected count retained, `"Robot restarted"` banner displayed.
   * **Fixture C (Reboot without `session_id` - fallback)**: Feed $S=50 (\text{dist } 12\text{m}) \to \text{reconnect} \to S=60 (\text{dist } 0.1\text{m})$. Assert: validator accepts sequence, triggers suspected reset warning banner without splitting path.
2. **Bare JSON & Wrapped JSONL Replay**: Assert replayer parses both Person 1 bare packets and app wrapped lines.
3. **Safe Malformed Ingestion**: Ingest bare number `123`, array `[]`, and malformed string. Assert: `ParseResult.MalformedJson`, no unhandled exceptions.
4. **Malformed Landmark Event**: Ingest `EventPacket` with `landmark_applied` missing `x_m`. Assert: `asLandmarkApplied()` returns null, rejected counter increments, pin not plotted.
5. **Protocol Mismatch**: Ingest `v: 2` packet. Assert: `ParseResult.ProtocolMismatch`, UI warning shown, no crash.
6. **Virtual-Time ESTOP Burst**: Ingest ESTOP in `runTest`. Assert 30–31 packets emitted at 20 Hz over 1.5s; controls transition to `LATCHED_ESTOP`.
7. **Heading & Geometry Invariants**: Assert `screenToWorld(worldToScreen(p)) == p`. Assert heading normalization across $0^\circ, 45^\circ, 90^\circ, 180^\circ, 270^\circ, 359.9^\circ$.
8. **Compose UI Tests**: Verify touch pointer-cancel stops motion, lifecycle pause stops motion, and ESTOP remains unobstructed by all HUD alerts.

---

## 8. Open Questions & Interface Proposals for Person 1 / Robot Control

The following items are submitted to Person 1, Robot Control, and Sensing/ML for team evaluation and formal owner ratification:

1. **Proposed Firmware Watchdog (Robot Control)**: Submit requirement that robot firmware must cut motor actuation if no motion command arrives within 300 to 500 ms while moving.
2. **Proposed `session_id` in `StatePacket` (Person 1)**: Request random UUID or hex string generated on robot MCU boot for deterministic reboot detection across network reconnects.
3. **Proposed `estop_active` / `mode` in `StatePacket` (Robot Control)**: Request boolean confirming motor power cutoff to upgrade UI from `"E-STOP SENT"` to `"E-STOP CONFIRMED"`.
4. **Clarification on `drift_since_anchor_m` (Person 1 - TBD-3)**: Request clarification whether this value represents an estimated position uncertainty radius or cumulative distance traveled since the last anchor.
5. **Clarification on Command `timestamp_ms` (Robot Control)**: Request clarification if firmware inspects command timestamp for latency checks or ignores it.
6. **Proposed `simulated` Flag on Telemetry (Sensing/ML)**: Request that synthetic sensor test data be flagged as simulated in `TelemetryPacket`.
7. **Proposed `DEBRIS_ACTUATE` Command (Team Milestone M4)**: Submit two-step command specification for ratification before ML debris-head integration.
8. **Live Video Stream Architecture (Team Milestone M1)**: Request team confirmation whether camera video is routed via a separate dedicated tether/RTSP pipeline or if Person 2 must integrate an in-app RTSP/MJPEG video player.
