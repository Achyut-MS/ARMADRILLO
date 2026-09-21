# Person 2 — Mobile Operator App & 2D Map Renderer Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the complete native Android mobile operator application and 2D map renderer for Person 2 of the ARMADRILLO pipe inspection robot, delivering contract-compliant packet ingestion, resilient sequence validation, golden-session replay, hardware-accelerated 2D canvas mapping, and safety-critical teleoperation controls.

**Architecture:** Modular Unidirectional Data Flow (UDF) with Kotlin Coroutines and Jetpack Compose. Separates domain logic (`core/model`, `core/packet`, `core/transport`, `core/control`, `core/math`) from UI composables (`feature/map`, `feature/controls`, `feature/telemetry`, `feature/console`). Isolates unresolved protocols and timing strategies behind clean interfaces (`TransportClient`, `CommandTimingStrategy`).

**Tech Stack:** Kotlin 2.0+, Android SDK (Jetpack Compose, Material 3), `kotlinx.serialization.json`, `kotlinx.coroutines`, OkHttp 4.12+ (WebSocket), JUnit 5 / JUnit 4, Kotlin Coroutines Test (`runTest`).

**Spec:** [`docs/superpowers/specs/2026-09-21-person2-mobile-app-design.md`](docs/superpowers/specs/2026-09-21-person2-mobile-app-design.md)

## Global Constraints

- **Language & Runtime:** Kotlin 2.0+, Target JVM 21, Android Min SDK 26 (Android 8.0), Target SDK 34.
- **Contract Conformance:** All network serialization uses `ContractJson` with `encodeDefaults = true`, `ignoreUnknownKeys = true`, and `classDiscriminator = "type"`. Version must be `v: 1`.
- **Authoritative Position Rule:** The app treats Person 1's `(x_m, y_m, heading_deg, distance_m)` as ground truth; it never calculates position, dead reckons, smooths values into state, or extrapolates forward.
- **Zero Modals During Operation:** No `Dialog` or `ModalBottomSheet` composables may obscure driving controls or the Emergency Stop button during an active run.
- **Safety Priority:** E-Stop is unqueued, repeated at 20 Hz for 1.5s, and latched until an explicit 2-second hold to re-arm. Keep-alive driving halts on pointer-cancel or link congestion $> 200\text{ ms}$.

## Review Focus

1. **Reconnection vs. Reboot Path Disruption:** A brief Wi-Fi drop and reconnect must baseline the validator without splitting the map path or showing a restart banner; an MCU reboot (changed `session_id` or sequence rollback) must split the path and warn the operator.
2. **Crash-Proof Deserialization:** Bare numbers, empty arrays, malformed JSON lines, or unknown version fields (`v: 2`) must never crash the application; they must increment diagnostic counters and display non-blocking warnings.
3. **Non-Overlapping Safety HUD:** Floating or sliding hazard detail sheets and simulation banners must never overlap or disable the fixed bottom control bar containing the D-pad and ESTOP.
4. **Coordinate Frame & Heading Inversion:** Screen $Y$ points down while World $Y$ points 90° left; world headings ($0^\circ$ right, $90^\circ$ up, $180^\circ$ left, $270^\circ$ down) must rotate the robot marker accurately around its screen pivot.
5. **Loss-of-Link Driving Halts:** If the transport socket disconnects while a directional button is pressed, all command emission must immediately cease, and reconnecting must initialize in IDLE state (never resuming motion automatically).

---

## File Map & Planned Structure

```
android/
├── app/
│   ├── build.gradle.kts
│   ├── src/
│   │   ├── main/
│   │   │   ├── AndroidManifest.xml
│   │   │   ├── res/xml/network_security_config.xml
│   │   │   ├── assets/golden_sessions/
│   │   │   │   ├── session_01_straight.json
│   │   │   │   ├── session_02_turn90.json
│   │   │   │   ├── session_03_sturn.json
│   │   │   │   ├── session_04_stopstart.json
│   │   │   │   └── session_05_landmark.json
│   │   │   └── java/org/armadillo/mobile/
│   │   │       ├── core/
│   │   │       │   ├── model/
│   │   │       │   │   ├── ContractPacket.kt
│   │   │       │   │   ├── CommonTypes.kt
│   │   │       │   │   └── FeatureFlags.kt
│   │   │       │   ├── packet/
│   │   │       │   │   ├── PacketParser.kt
│   │   │       │   │   ├── SequenceValidator.kt
│   │   │       │   │   ├── StalenessTracker.kt
│   │   │       │   │   └── PacketLogger.kt
│   │   │       │   ├── transport/
│   │   │       │   │   ├── TransportClient.kt
│   │   │       │   │   ├── ReplayTransportClient.kt
│   │   │       │   │   └── SocketTransportClient.kt
│   │   │       │   ├── control/
│   │   │       │   │   ├── CommandDispatcher.kt
│   │   │       │   │   └── CommandTimingStrategy.kt
│   │   │       │   ├── math/
│   │   │       │   │   └── ViewportState.kt
│   │   │       │   └── util/
│   │   │       │       └── AppClock.kt
│   │   │       └── feature/
│   │   │           ├── map/
│   │   │           │   ├── MapCanvas.kt
│   │   │           │   ├── MapLayers.kt
│   │   │           │   └── MapControls.kt
│   │   │           ├── controls/
│   │   │           │   ├── DrivePad.kt
│   │   │           │   ├── EstopButton.kt
│   │   │           │   └── LandmarkButton.kt
│   │   │           ├── telemetry/
│   │   │           │   ├── TelemetryPanel.kt
│   │   │           │   └── HazardInspectionPanel.kt
│   │   │           └── console/
│   │   │               ├── OperatorConsoleScreen.kt
│   │   │               ├── ConsoleViewModel.kt
│   │   │               └── MainActivity.kt
│   │   └── test/java/org/armadillo/mobile/
│   │       ├── core/
│   │       │   ├── model/ContractSerializationTest.kt
│   │       │   ├── packet/PacketParserTest.kt
│   │       │   ├── packet/SequenceValidatorTest.kt
│   │       │   ├── packet/StalenessTrackerTest.kt
│   │       │   ├── transport/ReplayTransportClientTest.kt
│   │       │   ├── control/CommandDispatcherTest.kt
│   │       │   └── math/ViewportStateTest.kt
│   │       └── feature/map/GoldenSessionsGeometryTest.kt
├── build.gradle.kts
├── settings.gradle.kts
└── scripts/
    └── mock_robot_server.py
```

---

## Tasks

### Task 1: Android Project Scaffolding & Contract Models

**Files:**
- Create: `android/settings.gradle.kts`
- Create: `android/build.gradle.kts`
- Create: `android/app/build.gradle.kts`
- Create: `android/app/src/main/java/org/armadillo/mobile/core/model/ContractPacket.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/core/model/CommonTypes.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/core/model/FeatureFlags.kt`
- Test: `android/app/src/test/java/org/armadillo/mobile/core/model/ContractSerializationTest.kt`

**Interfaces:**
- Produces: `ContractPacket`, `StatePacket`, `EventPacket`, `HazardPacket`, `TelemetryPacket`, `CommandPacket`, `CommandType`, `PositionM`, `ContractJson`.

- [ ] **Step 1: Write the failing unit tests for contract serialization**
  - Verify `ContractJson.encodeToString<ContractPacket>(cmd)` outputs `"type":"command"`.
  - Verify `StatePacket`, `HazardPacket`, `TelemetryPacket`, and `EventPacket` serialize and deserialize with polymorphic discriminator.
  - Verify `encodeDefaults = true` retains `v: 1`.

- [ ] **Step 2: Run test to verify it fails**
  - Run: `./gradlew :app:test --tests "*ContractSerializationTest*"`
  - Expected: FAIL (classes not defined).

- [ ] **Step 3: Implement Gradle configuration and contract models**
  - Setup Gradle with Compose, `kotlinx.serialization.json`, and Coroutines.
  - Implement `ContractPacket` sealed hierarchy and `ContractJson` as specified in §2.1–§2.3 of design spec.

- [ ] **Step 4: Run test to verify it passes**
  - Run: `./gradlew :app:test --tests "*ContractSerializationTest*"`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add android/`
  - `git commit -m "feat(mobile): scaffold project and contract packet models"`

---

### Task 2: Crash-Proof Packet Parser & Tolerant Event Handling

**Files:**
- Create: `android/app/src/main/java/org/armadillo/mobile/core/packet/PacketParser.kt`
- Test: `android/app/src/test/java/org/armadillo/mobile/core/packet/PacketParserTest.kt`

**Interfaces:**
- Consumes: `ContractPacket`, `ContractJson`.
- Produces: `parseIncomingPacket(raw: String): ParseResult`, `EventPacket.asLandmarkApplied(): LandmarkAppliedData?`.

- [ ] **Step 1: Write failing unit tests for parsing and edge-case fixtures**
  - Test valid `StatePacket` JSON string $\to$ `ParseResult.Success`.
  - Test bare primitive `123`, `[]`, `""` $\to$ `ParseResult.MalformedJson` (assert no unhandled exceptions).
  - Test version mismatch `{"v": 2, ...}` $\to$ `ParseResult.ProtocolMismatch`.
  - Test `EventPacket` with `landmark_applied` missing `x_m` $\to$ `asLandmarkApplied()` returns `null`.
  - Test `EventPacket` with unknown future event name `"estop_triggered"` $\to$ parses successfully without exception.

- [ ] **Step 2: Run test to verify it fails**
  - Run: `./gradlew :app:test --tests "*PacketParserTest*"`
  - Expected: FAIL.

- [ ] **Step 3: Implement safe `parseIncomingPacket` and event helpers**
  - Implement safe casting `element as? JsonObject` and `(obj["v"] as? JsonPrimitive)?.intOrNull`.
  - Implement `asLandmarkApplied()` helper validating `id`, `x_m`, `y_m`.

- [ ] **Step 4: Run test to verify it passes**
  - Run: `./gradlew :app:test --tests "*PacketParserTest*"`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add android/app/src/main/java/org/armadillo/mobile/core/packet/ android/app/src/test/`
  - `git commit -m "feat(mobile): implement crash-proof packet parser and tolerant event decoding"`

---

### Task 3: Monotonic Sequence Validator & Tri-State Reconnect/Reboot Logic

**Files:**
- Create: `android/app/src/main/java/org/armadillo/mobile/core/packet/SequenceValidator.kt`
- Test: `android/app/src/test/java/org/armadillo/mobile/core/packet/SequenceValidatorTest.kt`

**Interfaces:**
- Consumes: `ContractPacket`, `StatePacket`.
- Produces: `SequenceValidator(onSessionReset: (String) -> Unit, onSuspectedReset: (String) -> Unit)`.

- [ ] **Step 1: Write failing unit tests for the three reconnect/reboot fixtures**
  - **Fixture A (Reconnect without reboot):** Sequence $50 \to$ `onReconnect()` $\to$ sequence $51$. Assert: accepted as baseline, `onSessionReset` NOT called.
  - **Fixture B (Reboot with `session_id`):** Sequence $50$ (session "A") $\to$ sequence $1$ (session "B"). Assert: accepted, `onSessionReset` called with reason.
  - **Fixture C (Reboot without `session_id` fallback):** Sequence $50$ (dist 12m) $\to$ `onReconnect()` $\to$ sequence $60$ (dist 0.1m). Assert: accepted, `onSuspectedReset` called with distance drop warning.
  - **Duplicate Handling:** Sequence $50 \to 50$. Assert: dropped, duplicate count increments.
  - **Established Link Rollback:** Sequence $50 \to 49$ (no reconnect). Assert: `onSessionReset` called.

- [ ] **Step 2: Run test to verify it fails**
  - Run: `./gradlew :app:test --tests "*SequenceValidatorTest*"`
  - Expected: FAIL.

- [ ] **Step 3: Implement `SequenceValidator`**
  - Implement baseline reset on `onReconnect()`.
  - Implement `session_id` comparison and fallback distance drop check.
  - Implement duplicate and rollback handling per §3.3.

- [ ] **Step 4: Run test to verify it passes**
  - Run: `./gradlew :app:test --tests "*SequenceValidatorTest*"`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add android/app/src/main/java/org/armadillo/mobile/core/packet/SequenceValidator.kt android/app/src/test/`
  - `git commit -m "feat(mobile): implement sequence validator with reconnect baseline and reboot detection"`

---

### Task 4: Dual-Format Session Replayer & Five Golden Sessions

**Files:**
- Create: `android/app/src/main/assets/golden_sessions/session_01_straight.json`
- Create: `android/app/src/main/assets/golden_sessions/session_02_turn90.json`
- Create: `android/app/src/main/assets/golden_sessions/session_03_sturn.json`
- Create: `android/app/src/main/assets/golden_sessions/session_04_stopstart.json`
- Create: `android/app/src/main/assets/golden_sessions/session_05_landmark.json`
- Create: `android/app/src/main/java/org/armadillo/mobile/core/transport/TransportClient.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/core/transport/ReplayTransportClient.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/core/packet/StalenessTracker.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/core/util/AppClock.kt`
- Test: `android/app/src/test/java/org/armadillo/mobile/core/transport/ReplayTransportClientTest.kt`
- Test: `android/app/src/test/java/org/armadillo/mobile/core/packet/StalenessTrackerTest.kt`

**Interfaces:**
- Produces: `TransportClient`, `ReplayTransportClient`, `StalenessTracker`, `AppClock`.

- [ ] **Step 1: Write failing unit tests for session replayer and dual format ingestion**
  - Test replaying a bare contract JSON file emits packets matching timestamp intervals.
  - Test replaying a wrapped `.jsonl` file (`{"dir":"rx","t_app_ms":...}`) ignores `"dir":"tx"` and emits `"rx"` lines.
  - Test that pausing replay signals `StalenessTracker` to pause, preventing false stale triggers.
  - Test that `StalenessTracker` flags `positionAge` independently from `linkAge`.

- [ ] **Step 2: Run test to verify it fails**
  - Run: `./gradlew :app:test --tests "*ReplayTransportClientTest*"`
  - Expected: FAIL.

- [ ] **Step 3: Generate five golden session JSON fixtures and implement replayer**
  - Generate contract-compliant synthetic fixtures for Sessions 1–5 in `assets/golden_sessions/`.
  - Implement `ReplayTransportClient` with speed multipliers (1x, 2x, 5x, step).
  - Implement `StalenessTracker` with injectable `AppClock`.

- [ ] **Step 4: Run test to verify it passes**
  - Run: `./gradlew :app:test --tests "*ReplayTransportClientTest*" --tests "*StalenessTrackerTest*"`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add android/app/src/main/assets/ android/app/src/main/java/ android/app/src/test/`
  - `git commit -m "feat(mobile): add golden session fixtures, replay transport client, and staleness tracker"`

---

### Task 5: World-to-Screen Math & ViewportState

**Files:**
- Create: `android/app/src/main/java/org/armadillo/mobile/core/math/ViewportState.kt`
- Test: `android/app/src/test/java/org/armadillo/mobile/core/math/ViewportStateTest.kt`

**Interfaces:**
- Produces: `ViewportState`, `worldToScreen`, `screenToWorld`, `normalizedScreenHeadingDeg`.

- [ ] **Step 1: Write failing unit tests for coordinate transforms and heading invariants**
  - Test round-trip: `screenToWorld(worldToScreen(p)) == p` across varied scales and pan offsets.
  - Test Y-inversion: $y_{world} > 0$ results in visually upward screen movement ($s_y < \text{origin}_y$).
  - Test heading normalization:
    - $0^\circ \to 0^\circ$ (screen right)
    - $45^\circ \to 315^\circ$ (screen up-right)
    - $90^\circ \to 270^\circ$ (screen straight up)
    - $180^\circ \to 180^\circ$ (screen left)
    - $270^\circ \to 90^\circ$ (screen straight down)
    - $359.9^\circ \to 0.1^\circ$
  - Test focal pinch-zoom: world coordinate under focal point remains constant after scale change.
  - Test safe bounding box: single-point path enforces minimum $2\text{m} \times 2\text{m}$ to prevent divide-by-zero.

- [ ] **Step 2: Run test to verify it fails**
  - Run: `./gradlew :app:test --tests "*ViewportStateTest*"`
  - Expected: FAIL.

- [ ] **Step 3: Implement `ViewportState`**
  - Implement pure Kotlin world-space center `(centerWorldXm, centerWorldYm)` and scale logic per §5.1–§5.2.
  - Implement dynamic 1-2-5 grid interval selector.

- [ ] **Step 4: Run test to verify it passes**
  - Run: `./gradlew :app:test --tests "*ViewportStateTest*"`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add android/app/src/main/java/org/armadillo/mobile/core/math/ android/app/src/test/`
  - `git commit -m "feat(mobile): implement world-to-screen viewport math and heading normalization"`

---

### Task 6: Network Transport, Wi-Fi Binding & Mock Server Integration Milestone

**Files:**
- Create: `android/app/src/main/res/xml/network_security_config.xml`
- Modify: `android/app/src/main/AndroidManifest.xml`
- Create: `android/app/src/main/java/org/armadillo/mobile/core/transport/SocketTransportClient.kt`
- Create: `scripts/mock_robot_server.py`
- Test: `android/app/src/test/java/org/armadillo/mobile/core/transport/SocketTransportClientTest.kt`

**Interfaces:**
- Produces: `SocketTransportClient` (OkHttp WebSocket), local mock Python test server.

- [ ] **Step 1: Write Python mock server and socket test harness**
  - Create `scripts/mock_robot_server.py`: a lightweight Python WebSocket server (using `websockets`) that listens on `0.0.0.0:8080`, responds to ping frames, streams simulated state packets, and logs received command packets.
  - Write unit test validating `SocketTransportClient` connection, ping handling, and command send.

- [ ] **Step 2: Run test to verify it fails**
  - Run: `./gradlew :app:test --tests "*SocketTransportClientTest*"`
  - Expected: FAIL.

- [ ] **Step 3: Implement `SocketTransportClient`, network security config, and Wi-Fi binding**
  - Configure `network_security_config.xml` allowing cleartext for `192.168.4.1` and `10.0.2.2` (Android emulator host).
  - Implement `ConnectivityManager.requestNetwork` Wi-Fi process binding.
  - Implement `SocketTransportClient` using OkHttp WebSocket with auto-reconnect backoff (capped at 2.5s).

- [ ] **Step 4: Run test to verify it passes**
  - Run: `./gradlew :app:test --tests "*SocketTransportClientTest*"`
  - Expected: PASS.

- [ ] **Step 5: Real Phone / Mock Server Milestone Verification**
  - Run `python scripts/mock_robot_server.py` on development machine.
  - Verify emulator or device connects, ingests packets, and exchanges commands.

- [ ] **Step 6: Commit**
  - `git add android/app/src/main/res/ android/app/src/main/AndroidManifest.xml android/app/src/main/java/ scripts/`
  - `git commit -m "feat(mobile): implement socket transport client, Wi-Fi network binding, and mock server harness"`

---

### Task 7: Command Dispatcher, Timing Strategies & Latched E-Stop

**Files:**
- Create: `android/app/src/main/java/org/armadillo/mobile/core/control/CommandDispatcher.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/core/control/CommandTimingStrategy.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/core/packet/PacketLogger.kt`
- Test: `android/app/src/test/java/org/armadillo/mobile/core/control/CommandDispatcherTest.kt`

**Interfaces:**
- Produces: `CommandDispatcher`, `CommandTimingStrategy`, `KeepAliveTimingStrategy`, `PacketLogger`.

- [ ] **Step 1: Write failing unit tests for command dispatch and safety invariants**
  - Test keep-alive loop: emits motion command at 20 Hz while active.
  - Test queue congestion drop: when `queueSize() > 0`, frame is skipped; after 4 consecutive drops ($> 200\text{ ms}$), loop halts and alerts.
  - Test ESTOP burst: triggers immediate send + 30 repeat packets over 1.5s in virtual time (`runTest`), enters `LATCHED_ESTOP` mode.
  - Test ESTOP re-arm: D-pad presses rejected while latched; unlocks only after 2.0s hold.
  - Test link loss cutoff: disconnecting transport immediately cancels active motion job; reconnect initializes in IDLE state.
  - Test stationary Landmark flow: landmark command emits; button enters PENDING; resolves on `landmark_applied`; late event post-timeout still resolves.

- [ ] **Step 2: Run test to verify it fails**
  - Run: `./gradlew :app:test --tests "*CommandDispatcherTest*"`
  - Expected: FAIL.

- [ ] **Step 3: Implement `CommandDispatcher`, `KeepAliveTimingStrategy`, and `PacketLogger`**
  - Implement unqueued ESTOP priority loop and latched state machine.
  - Implement non-buffering keep-alive loop with congestion detection.
  - Implement direction-tagged JSONL logging.

- [ ] **Step 4: Run test to verify it passes**
  - Run: `./gradlew :app:test --tests "*CommandDispatcherTest*"`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add android/app/src/main/java/org/armadillo/mobile/core/control/ android/app/src/test/`
  - `git commit -m "feat(mobile): implement command dispatcher, keep-alive timing, and latched emergency stop"`

---

### Task 8: 2D Map Canvas & Layer Hierarchy

**Files:**
- Create: `android/app/src/main/java/org/armadillo/mobile/feature/map/MapCanvas.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/feature/map/MapLayers.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/feature/map/MapControls.kt`
- Test: `android/app/src/test/java/org/armadillo/mobile/feature/map/GoldenSessionsGeometryTest.kt`

**Interfaces:**
- Consumes: `ViewportState`, `StatePacket`, `EventPacket`, `HazardPacket`.
- Produces: `@Composable MapCanvas`, `@Composable MapControls`.

- [ ] **Step 1: Write automated geometry verification tests over all 5 golden sessions**
  - Replay Session 1: Assert final position $x \approx 10\text{m}, y \approx 0\text{m}$, heading $0^\circ$.
  - Replay Session 2: Assert final heading $90^\circ$, visual upward path.
  - Replay Session 3: Assert S-turn curvature is continuous without angular distortion.
  - Replay Session 4: Assert stationary periods introduce zero position displacement.
  - Replay Session 5: Assert landmark correction snaps path with dashed segment and plots pin.

- [ ] **Step 2: Run test to verify it fails**
  - Run: `./gradlew :app:test --tests "*GoldenSessionsGeometryTest*"`
  - Expected: FAIL.

- [ ] **Step 3: Implement Compose `MapCanvas` and rendering layers**
  - Implement adaptive grid and dynamic scale bar.
  - Implement multi-segment incremental path buffer ($\Delta d \ge 2\text{ cm}$) with dashed landmark jump lines and ghosted prior segments (30% opacity).
  - Implement start and landmark pins.
  - Implement clustered hazard markers ($r \le 0.5\text{ m}$) with `[SIM]` tags and $\ge 48\text{ dp}$ touch targets.
  - Implement off-screen directional edge arrows toward off-screen robot and hazards.
  - Implement robot marker with `normalizedScreenHeadingDeg` rotation and 40% grayscale staleness fade.
  - Implement gesture pan/zoom with auto-disable of Follow-Robot mode.

- [ ] **Step 4: Run test to verify it passes**
  - Run: `./gradlew :app:test --tests "*GoldenSessionsGeometryTest*"`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add android/app/src/main/java/org/armadillo/mobile/feature/map/ android/app/src/test/`
  - `git commit -m "feat(mobile): implement 2D map canvas with hardware-accelerated Compose rendering"`

---

### Task 9: Responsive Operator Console UI, Telemetry & Non-Modal HUD

**Files:**
- Create: `android/app/src/main/java/org/armadillo/mobile/feature/controls/DrivePad.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/feature/controls/EstopButton.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/feature/controls/LandmarkButton.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/feature/telemetry/TelemetryPanel.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/feature/telemetry/HazardInspectionPanel.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/feature/console/OperatorConsoleScreen.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/feature/console/ConsoleViewModel.kt`
- Create: `android/app/src/main/java/org/armadillo/mobile/feature/console/MainActivity.kt`

**Interfaces:**
- Produces: Complete responsive operator console application.

- [ ] **Step 1: Implement D-Pad, Latched ESTOP Button & Touch Safety**
  - Implement `DrivePad` handling pointer-cancel, finger drag outside bounds, and multi-touch last-press-wins.
  - Implement `EstopButton` with permanent red styling, pulse feedback, and 2-second hold-to-rearm UI.
  - Implement `LandmarkButton` with pending spinner and stationary disable.

- [ ] **Step 2: Implement Telemetry Grid, Simulation Banner & Embedded Hazard HUD**
  - Implement dynamic telemetry cards with uncalibrated sensor labels and staleness gray-out.
  - Implement sticky yellow simulation banner (active while simulated data arrives, 10s timeout).
  - Implement embedded non-modal `HazardInspectionPanel` that slides into view inside the map area without overlapping the fixed control bar.

- [ ] **Step 3: Implement Adaptive Responsive Layout & Activity**
  - Implement `OperatorConsoleScreen`: Landscape 60/40 split-screen vs Portrait stacked layout.
  - Pin D-pad and ESTOP permanently in fixed bottom bar in Portrait mode.
  - Set `FLAG_KEEP_SCREEN_ON` and orientation locking during active drives in `MainActivity`.

- [ ] **Step 4: Verify build and unit test suite**
  - Run: `./gradlew :app:assembleDebug :app:test`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add android/app/src/main/java/org/armadillo/mobile/feature/`
  - `git commit -m "feat(mobile): assemble responsive console UI, telemetry grid, and safety controls"`

---

### Task 10: End-to-End Golden Session Replay & Full Verification

**Files:**
- Create: `android/app/src/androidTest/java/org/armadillo/mobile/OperatorConsoleEndToEndTest.kt`

- [ ] **Step 1: Write full end-to-end replay verification tests**
  - Load and replay each of the five golden sessions through `ConsoleViewModel`.
  - Assert that all five trajectories complete, path polylines match expected coordinates, and final positions match Person 1 arithmetic.
  - Verify error diagnostics remain at 0 rejected packets during clean replay runs.
  - Verify that replaying Session 5 plots confirmed landmark `LM-03` and resets uncertainty radius.

- [ ] **Step 2: Run verification test suite**
  - Run: `./gradlew :app:test`
  - Expected: All unit and geometry tests PASS.

- [ ] **Step 3: Final Commit & Documentation Review**
  - `git add .`
  - `git commit -m "test(mobile): complete end-to-end golden session verification suite"`

---

## Plan Self-Review Checklist

- [x] **Spec coverage:** All sections of `2026-09-21-person2-mobile-app-design.md` are covered across the 10 tasks.
- [x] **No Placeholders:** Every task specifies exact file paths, interfaces, and concrete test steps.
- [x] **Type consistency:** Identical naming used for `ContractPacket`, `StatePacket`, `SequenceValidator`, `ViewportState`, and `TransportClient`.
- [x] **Risk-based sequence:** Models & parser $\to$ replayer $\to$ viewport math $\to$ socket transport & mock test milestone $\to$ controls & ESTOP $\to$ canvas $\to$ console UI.
