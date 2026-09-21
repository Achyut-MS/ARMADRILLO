# Person 2 — Mobile Operator Application & 2D Map Renderer Design Specification

**Project**: ARMADRILLO (Confined-Space Sewer/Pipe Inspection Crawler)  
**Document**: Architecture and Technical Specification for Person 2  
**Date**: 2026-09-21  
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
  * App-side transport client abstraction with dual implementations: offline Golden Session replayer and live WebSocket/TCP socket client.
  * Robust monotonic packet parser, schema version validation (`v: 1`), sequence validation, reboot recovery, and direction-tagged JSONL logging.
  * Dual staleness monitoring (link age vs. position age) using the app's monotonic clock (`AppClock`).
  * Generic telemetry grid with stale indicators and dynamic unit display.
  * Opaque hazard event rendering, clustering, haptic/banner alerts, and simulation indicators.
* **Strict Non-Ownership (Out of Scope / Off-Limits)**:
  * **No Dead Reckoning / Localization Arithmetic**: Person 1's `(x_m, y_m, heading_deg, distance_m)` is authoritative. The app never computes a second position estimate, never smooths values back into the state, and never extrapolates forward in time.
  * **No 3D / Mesh Rendering**: No Three.js, TubeGeometry, OpenGL meshes, or SLAM.
  * **No Hazard Classification / ML**: The app renders hazard events exactly as received; confidence scoring and ML models belong to the Sensing/ML workstream.
  * **No Motor Drivers / Firmware Execution**: The app emits command packets; execution is handled by Robot Control.
  * **Live Video Feed**: Camera feed is handled via a separate dedicated tether/RTSP pipeline or secondary monitor; packet transport is strictly telemetry and control.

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

val ContractJson = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
    classDiscriminator = "type"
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

### 2.3 Sealed Packet Hierarchy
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
    val drift_since_anchor_m: Double? = null,
    val session_id: String? = null,    // Recommended from Person 1 for reboot detection
    val estop_active: Boolean? = null  // Recommended from Robot Control for hardware e-stop state
) : ContractPacket

@Serializable
@SerialName("event")
data class EventPacket(
    override val v: Int = 1,
    override val sequence: Long,
    override val timestamp_ms: Long,
    val event: LandmarkAppliedEvent
) : ContractPacket

@Serializable
data class LandmarkAppliedEvent(
    val name: String,                  // "landmark_applied"
    val id: String,
    val x_m: Double,
    val y_m: Double,
    val correction_m: Double
)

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
    val hazardClass: String,           // Opaque string (TBD-4)
    val confidence: Double,
    val x_m: Double,
    val y_m: Double,
    val simulated: Boolean = false     // Backward-compatible flag for H2S test mode
)

@Serializable
@SerialName("telemetry")
data class TelemetryPacket(
    override val v: Int = 1,
    override val sequence: Long,
    override val timestamp_ms: Long,
    val telemetry: Map<String, JsonElement> // Arbitrary key-value metrics (TBD-6)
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
    val jsonObject = element.jsonObject
    val v = jsonObject["v"]?.jsonPrimitive?.intOrNull
    if (v != 1) {
        return ParseResult.ProtocolMismatch(v, raw)
    }
    return try {
        ParseResult.Success(ContractJson.decodeFromJsonElement<ContractPacket>(element))
    } catch (e: Exception) {
        ParseResult.MalformedJson(e.message ?: "Schema decoding error", raw)
    }
}
```

---

## 3. Transport Layer, Reconnection & Logging

### 3.1 Transport Interfaces & Connection States
```kotlin
sealed interface TransportState {
    data object Disconnected : TransportState
    data object Connecting : TransportState
    data object Connected : TransportState
    data object Reconnecting : TransportState
}

interface TransportClient {
    val state: StateFlow<TransportState>
    val incomingPackets: SharedFlow<ContractPacket>
    val incomingRawLines: SharedFlow<String>
    suspend fun connect()
    suspend fun disconnect()
    suspend fun sendCommand(packet: CommandPacket): Boolean
}
```

### 3.2 Dual Transport Implementations
1. **`ReplayTransportClient`**:
   * Reads `.jsonl` session files (bundled golden sessions or logged field runs).
   * Parses line wrappers `{"dir":"rx","t_app_ms":...,"raw":...}`.
   * Replays packets according to relative `t_app_ms` timing (or 1x, 2x, 5x, and step-by-step modes).
   * Pauses staleness monitoring when paused or stepping.
2. **`SocketTransportClient`**:
   * Connects to configured IP/port (default ESP32 Soft-AP: `192.168.4.1:8080`) using OkHttp WebSocket or direct TCP socket.
   * Configured with `pingInterval(3, TimeUnit.SECONDS)` to catch half-open TCP links within 6 seconds.
   * On link drop: transitions to `Reconnecting`, applies exponential backoff capped at 2.5 seconds.
   * Android Network Binding: Uses `ConnectivityManager.requestNetwork` to bind process to Wi-Fi so local traffic is not dropped or routed over mobile data.
   * Cleartext Configuration: `network_security_config.xml` explicitly authorizes cleartext traffic to `192.168.4.1`.

### 3.3 Monotonic Sequence Validation & Reboot Recovery
Tracks `lastSeenSequence: Long?`. Robot-to-app packets share a single monotonic counter across all packet types.

* **Normal Arrival ($S > \text{lastSeenSequence}$)**:
  * Accept packet. Update $\text{lastSeenSequence} = S$.
* **Duplicate Arrival ($S == \text{lastSeenSequence}$)**:
  * Drop packet. Increment `sessionDuplicateCount` and `cumulativeDuplicateCount`.
* **Reboot / Session Reset ($S < \text{lastSeenSequence}$ or first packet after reconnect with changed `session_id`)**:
  * Log session reset event.
  * Update $\text{lastSeenSequence} = S$.
  * Start new `PathSegment` on map (do not draw diagonal bridge from previous position).
  * Clear pending landmark confirmation.
  * Present notification banner: `"Robot restarted — position reset"`.
  * Accept packet.

### 3.4 Direction-Tagged JSONL Logging
All incoming and outgoing traffic is logged to private internal storage (`sessions/session_YYYYMMDD_HHmmss.jsonl`):
```json
{"dir":"rx","t_app_ms":1720000000100,"raw":"{\"v\":1,\"type\":\"state\",\"sequence\":100,...}"}
{"dir":"tx","t_app_ms":1720000000150,"raw":"{\"v\":1,\"type\":\"command\",\"sequence\":10,...}"}
```
Logging executes on an IO coroutine dispatcher with buffered writing to prevent UI stutter.

---

## 4. Command Pipeline, Timing Strategies & Safety

### 4.1 Dispatcher & Monotonic Outgoing Sequence
Outgoing commands use a dedicated atomic counter starting at `0L` per app session.
* **Polymorphic Serialization Rule**: Always encoded via `ContractJson.encodeToString<ContractPacket>(cmd)` to ensure `"type":"command"` is serialized.
* **Firmware Contract Invariant**: The robot firmware MUST NOT gate STOP or ESTOP on sequence monotonicity, ensuring commands succeed even after an app restart.

### 4.2 Swappable Timing Strategies (Isolating TBD-2)
```kotlin
interface CommandTimingStrategy {
    fun onMotionStart(command: CommandType, emit: suspend (CommandType) -> Boolean, scope: CoroutineScope): Job
    suspend fun onMotionStop(emit: suspend (CommandType) -> Boolean)
}
```
* **`KeepAliveTimingStrategy` (Default & Only Permitted Live Driving Mode)**:
  * While directional button is pressed: Emits active command at `20 Hz` (every 50ms).
  * Non-buffering send: If `ws.queueSize() > 0`, frame is immediately dropped and loop halts.
  * On release: Emits a burst of 3 `STOP` commands.
* **`PulseTimingStrategy` & `LatchedTimingStrategy`**: Retained strictly as internal mock test fixtures. Latched mode is forbidden during live teleoperation.

### 4.3 High-Assurance Emergency Stop (ESTOP)
* **Unqueued Priority Lane**: Tapping ESTOP immediately cancels any active motion coroutine and sends the packet.
* **Rapid-Fire Repeat**: Emits ESTOP at `20 Hz` for 1.5 seconds (30 packets) using virtual-time test verification.
* **Latched Safety Lock**: Upon ESTOP actuation, driving controls enter `LATCHED_ESTOP` mode. D-pad presses are ignored. Driving can only resume after an intentional 2-second hold on the "Re-arm Controls" button.
* **Honest Safety Messaging**: The UI displays `"E-STOP SENT (software stop, not confirmed by robot hardware)"` unless confirmed by a future `estop_active` robot state field. In documentation and reports, this is labeled a software stop, noting that true safety requires an electromechanical hardware cutoff.

### 4.4 Touch & Lifecycle Motion Cancellation
The held-button driving loop terminates immediately under any of the following conditions:
* Pointer-cancel event or finger sliding outside button bounding box.
* Multi-touch on D-pad (last-pressed direction cancels previous direction).
* Activity lifecycle events (`ON_PAUSE`, `ON_STOP`).
* Window focus loss.
* Screen orientation change (screen orientation is locked while a run is active).

### 4.5 Stationary Landmark Confirmation
* Landmark button is disabled while driving commands are active.
* When tapped:
  * Emits `CommandPacket(command = CommandType.LANDMARK_SET)`.
  * Enters `PENDING` state with an active spinner; ignores subsequent taps.
  * Starts a 3.0-second timeout.
* On `EventPacket(event.name == "landmark_applied")`:
  * Clears pending state, shows brief green confirmation badge.
  * Plots landmark pin at event `(x_m, y_m)`.
* On timeout or link loss:
  * Transitions to `"Unconfirmed (Retry)"`. Does not plot landmark pin until verified.

### 4.6 Safety-Critical Debris Head Confirmation (`DEBRIS_ACTUATE`)
* Never triggered automatically by ML classification.
* Two-step confirmation: Operator taps "Arm Debris Head", then must tap "Confirm Clear" within 5 seconds.
* Disabled while moving; blocked while ESTOP is latched.

---

## 5. 2D Map Renderer & World-to-Screen Math

### 5.1 Coordinate Frame Conventions
* **World Origin $(0, 0)$**: Robot starting pose at session initialization.
* **World Axes**: $+X_w$ points in initial forward heading; $+Y_w$ points 90° to the left (CCW).
* **World Heading $\theta_w$**: 0° along $+X_w$, positive counter-clockwise, $[0, 360)$.
* **Screen Coordinates**: Origin $(0, 0)$ top-left; $+X_s$ points right; $+Y_s$ points **down**.

### 5.2 World-Space Viewport Model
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

### 5.3 Viewport Dynamics & Invariants
* **Rotation Invariance**: Canvas resize or device orientation change preserves `(centerWorldXm, centerWorldYm)`. The map never jumps.
* **Focal Pinch-Zoom**: Zoom operations calculate focal world position via `screenToWorld` and adjust center so the point under the user's fingers remains stationary.
* **Adaptive 1-2-5 Grid**: Grid spacing $G \in \{0.1, 0.2, 0.5, 1, 2, 5, 10, 20\}\text{ m}$ dynamically selected so lines stay between 40 px and 100 px apart.
* **Safe Reset View**: Bounding box calculation enforces a minimum $2\text{ m} \times 2\text{ m}$ extent, preventing divide-by-zero on single-point paths.
* **Follow-Robot Animation**: Smoothly interpolates viewport center to robot position over 150ms on each `StatePacket` arrival without forward extrapolation. Manual drag-to-pan immediately disables Follow mode.

### 5.4 Map Rendering Layers (Bottom to Top)
1. **Grid & Scale Bar**: Adaptive meter grid lines with live scale indicator (e.g. `"1 m"`).
2. **Multi-Segment Path Polyline**:
   * Incremental buffer: Points appended only when $\Delta d \ge 2\text{ cm}$ (latest point is always exact).
   * Post-landmark corrections render as dashed jump lines indicating $+Δ\text{ correction_m}$.
   * Previous session segments after a reboot render ghosted at 30% opacity.
3. **Start Anchor Marker**: Green origin bullseye at $(0, 0)$ per segment.
4. **Landmark Markers**: Solid pins at confirmed $(x_m, y_m)$ with ID and correction label.
5. **Clustered Hazard Markers**:
   * Same-class hazards within 0.5m cluster into a single pin showing count and highest confidence.
   * Simulated events display explicit `[SIM]` badge. Unrecognized classes render `"UNKNOWN: <class>"`.
   * Minimum 48dp touch targets opening a detail modal sheet.
6. **Off-Screen Edge Pointers**: When Follow-Robot is OFF, directional arrows on canvas edges point toward the off-screen robot and new hazards.
7. **Uncertainty Radius**: Translucent circle around robot with radius $r = \text{drift\_since\_anchor\_m} \cdot \text{scalePxPerM}$ (clipped to viewport).
8. **Robot Marker & Heading**:
   * Directed crawler chevron rotated around screen pivot via `normalizedScreenHeadingDeg`.
   * **Staleness Degradation**: If `positionAgeMs > 1500ms`, marker fades to 40% grayscale with dashed heading and displays `"POSITION STALE (${age}s)"`.

---

## 6. UI Layout, Telemetry & Operational HUD

### 6.1 Adaptive Layout Architecture
* **Screen Flag**: `FLAG_KEEP_SCREEN_ON` enabled to prevent sleep during inspection.
* **Landscape Mode (Split Console)**: Map on left (60%); Controls, Telemetry, and Hazard Alerts in a structured column on right (40%).
* **Portrait Mode (Stacked Console)**:
  * Map on top (45%).
  * Telemetry & Hazard list in scrollable middle section.
  * Driving D-pad and ESTOP permanently pinned in a fixed bottom bar (preventing gesture contention with scrolling).
* **Non-Modal Design**: Zero blocking modal dialogs during operation.

### 6.2 Telemetry Panel & Gas Sensor Presentation
* **Dynamic Grid**: Displays arbitrary keys from `TelemetryPacket` with units.
* **Sensor Honesty**: MQ-4 and MQ-136 values are explicitly labeled `"Methane (MQ-4): ~120 ppm (uncalibrated)"`.
* **Telemetry Staleness**: If telemetry updates cease for $> 1500\text{ ms}$, values fade to gray with an age counter.
* **Sticky Simulation Banner**: If `simulated == true` is received on any packet or telemetry stream, a high-visibility yellow header displays `"SIMULATION ACTIVE — SYNTHETIC SENSOR DATA"`.

### 6.3 Diagnostic Bar & Command Disparity Detection
* **Link Status**: `Connected`, `Connecting`, `Reconnecting`, `Disconnected`.
* **Staleness Latency**: Displays link age and position age in tenths of a second.
* **TX Feedback**: Shows last commanded direction and active TX pulse.
* **Disparity Warning**: If motion command is active for $> 500\text{ ms}$ while state packets report stationary distance, UI displays `"Commanded FORWARD — robot not moving (check obstruction/tether)"`.
* **Hazard Alerting**: New hazards trigger haptic pulse vibration and a dismissible top banner.

---

## 7. Automated Testing, Fixtures & Verification

### 7.1 Golden Session Fixtures (Contract Compliance)
1. **Golden Session 1 (Straight Line)**: 10m forward along $+X$. Verified: final $y \approx 0$, heading $= 0^\circ$.
2. **Golden Session 2 (90° Left Turn)**: 5m forward, 90° CCW turn, 5m forward. Verified: final heading $= 90^\circ$, visual upward path.
3. **Golden Session 3 (S-Turn)**: Alternating curves. Verified: smooth polyline without coordinate distortion.
4. **Golden Session 4 (Stop/Start & Unequal Travel)**: Start/stop sequence. Verified: zero drift during stationary periods.
5. **Golden Session 5 (Landmark Reset)**: Path drift followed by `landmark_applied`. Verified: dashed correction bridge, landmark marker plotted, uncertainty radius reset.

### 7.2 Edge-Case Fixtures & Failure Mode Tests
All failure modes verified via automated JUnit tests:
1. **Mid-Run Reboot**: Ingest sequence $50 \to 50 \to 49 \to 51$.
   * Assert: Duplicate 50 dropped (rejected $+1$). Sequence 49 accepted as session reset, starts `PathSegment(2)`, cumulative rejected count retained, banner displayed. Sequence 51 accepted.
2. **Position Staleness vs. Link Staleness**:
   * Advance test clock past 1500ms with telemetry arriving but no `StatePacket`.
   * Assert: Link remains Connected, but Map marker transitions to degraded grayscale with position age indicator.
3. **Link Drop During Motion**:
   * Disconnect socket while `FORWARD` is active.
   * Assert: Emission halts immediately. UI displays `"LINK LOST — robot should stop via its watchdog (not confirmed)"`. Reconnection initializes in IDLE state.
4. **Virtual-Time ESTOP Repeat**:
   * Using `runTest` and `TestDispatcher`, trigger ESTOP.
   * Assert: Emits 30–31 packets at 20 Hz over 1.5s; transitions controls to `LATCHED_ESTOP`.
5. **Geometry & Heading Normalization**:
   * Assert `screenToWorld(worldToScreen(p)) == p` across varied scales and pan offsets.
   * Assert headings ($0^\circ, 45^\circ, 90^\circ, 180^\circ, 270^\circ, 359.9^\circ$) normalize and orient correctly.
6. **Protocol Mismatch & Malformed JSON**:
   * Feed `v: 2` packet and malformed strings.
   * Assert: App increments error counter, displays protocol warning, and does not crash.

---

## 8. Open Questions & Interface Proposals for Person 1 / Robot Control

To ensure seamless integration at Milestone M5, Person 2 records the following formal requests:

1. **`session_id` in `StatePacket`**: Request a random UUID or hex string generated on robot MCU boot. This enables deterministic reboot detection across network reconnects without relying on sequence heuristics.
2. **`estop_active` / `mode` in `StatePacket`**: Request a boolean or status string confirming motor power cutoff so the operator app can upgrade `"E-STOP SENT"` to `"E-STOP CONFIRMED"`.
3. **`simulated` flag on Telemetry stream**: Request that synthetic sensor test data (e.g. H2S datasheet curve) be flagged as simulated in `TelemetryPacket` so the UI can flag both the hazard alert and the numerical readout.
4. **`DEBRIS_ACTUATE` command**: Formally ratify `DEBRIS_ACTUATE` in Section 6.5 of the contract before Milestone M4.
5. **Video Feed Clarification**: Confirm that video transmission is handled over a separate dedicated tether/RTSP pipeline and does not share the telemetry WebSocket link.
