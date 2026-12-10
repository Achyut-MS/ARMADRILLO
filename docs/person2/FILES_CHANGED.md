# ARMADRILLO Person 2 — Files Created & Modified

All code and documentation created for Person 2's mobile operator console, protocol engine, map renderer, transport adapters, Compose UI application, standalone fake robot testing harness, and hardware handoffs are listed below.

> [!NOTE]
> In accordance with the project rules, **zero files** in `Mapping/` were modified or imported, and **no position math** (extrapolation, dead reckoning, or smoothing written back to coordinates) exists in the application.

---

## 1. Documentation (`docs/person2/`)
- [`docs/person2/PROJECT_BRIEF.md`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/docs/person2/PROJECT_BRIEF.md): Master tracker, hard rules, phase checklists, TBD isolations, and contract conflict records.
- [`docs/person2/world-to-screen.md`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/docs/person2/world-to-screen.md): Coordinate frames, Y-inversion rationale, mathematical formulas, and pinch invariance proofs.
- [`docs/person2/contract-proposals.md`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/docs/person2/contract-proposals.md): Formal proposals for video stream transport, `simulated` flags, `session_id` reboot recovery, and manual debris/drill actuation.
- [`docs/person2/HARDWARE_HANDOFF.md`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/docs/person2/HARDWARE_HANDOFF.md): Microcontroller integration guide, packet schemas, sequence rules, timing, and bring-up checklist.
- [`docs/person2/FILES_CHANGED.md`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/docs/person2/FILES_CHANGED.md): Complete project inventory.

---

## 2. Standalone Robot Simulator (`tools/fake_robot/`)
- [`tools/fake_robot/fake_robot_server.py`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/tools/fake_robot/fake_robot_server.py): Standalone Python TCP server replaying golden sessions, synthetic multi-turn route, dynamic hazard coordinates matching robot position, MJPEG HTTP video stream (`/stream` on port 8081), responding to commands, and injecting faults.
- [`tools/fake_robot/generate_synthetic_route.py`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/tools/fake_robot/generate_synthetic_route.py): Standalone synthetic route generator (pure JSON, no `Mapping/` imports) with multiple 90° turns, landmark `LM-02`, telemetry, and hazards.
- [`tools/fake_robot/synthetic_test_route.json`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/tools/fake_robot/synthetic_test_route.json): Synthetic multi-turn test session data.
- [`tools/fake_robot/README.md`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/tools/fake_robot/README.md): Usage guide for running the mock server and synthetic test route.

---

## 3. Android Build & Manifest Configuration (`android/`)
- [`android/build.gradle.kts`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/build.gradle.kts): Root build configuration with AGP and Kotlin plugins.
- [`android/settings.gradle.kts`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/settings.gradle.kts): Plugin management and dependency resolution repositories.
- [`android/gradle.properties`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/gradle.properties): UTF-8 JVM flags and project settings.
- [`android/gradlew`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/gradlew) / [`android/gradlew.bat`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/gradlew.bat): Gradle wrapper scripts.
- [`android/gradle/wrapper/gradle-wrapper.properties`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/gradle/wrapper/gradle-wrapper.properties): Gradle 8.10 wrapper distribution.
- [`android/app/build.gradle.kts`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/build.gradle.kts): Android application module with Jetpack Compose, Material3, Robolectric, and JUnit testing.
- [`android/app/src/main/AndroidManifest.xml`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/AndroidManifest.xml): Manifest with Wi-Fi/Internet permissions, foreground service declaration, and network security configuration.
- [`android/app/src/main/res/xml/network_security_config.xml`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/res/xml/network_security_config.xml): Cleartext traffic whitelist limited to crawler/robot local subnets.
- [`android/app/src/main/res/values/strings.xml`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/res/values/strings.xml): App string resources.
- [`android/app/src/main/assets/golden_sessions/`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/assets/golden_sessions/): Golden sessions and synthetic multi-turn route packaged for in-app testing.

---

## 4. Core Domain & Infrastructure (`android/app/src/main/java/org/armadillo/mobile/core/`)
- [`core/model/ContractPacket.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/model/ContractPacket.kt): Kotlin serialization data models for `StatePacket`, `EventPacket`, `HazardPacket`, `TelemetryPacket`, and `CommandPacket`.
- [`core/packet/PacketParser.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/packet/PacketParser.kt): Robust JSON parser with strict field/range validation and unknown-version warning.
- [`core/packet/SequenceGate.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/packet/SequenceGate.kt): Sequence gate tracking accepted, duplicate, out-of-order, and malformed counts, with session reset capability.
- [`core/transport/TransportClient.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/transport/TransportClient.kt): TransportClient interface and LinkEvent sealed hierarchy isolating TBD-1.
- [`core/transport/FaultSimulationConfig.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/transport/FaultSimulationConfig.kt): Config for packet drop, duplicate, reorder, stall, and disconnect fault injection.
- [`core/transport/ReplayTransportClient.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/transport/ReplayTransportClient.kt): Golden session file replayer with timestamp delta pacing and pause/resume/seek controls.
- [`core/transport/StreamTransportClient.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/transport/StreamTransportClient.kt): Live TCP stream adapter with newline-delimited JSON framing.
- [`core/transport/PacketLogger.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/transport/PacketLogger.kt): JSONL recording of accepted/rejected inbound packets and outbound commands.
- [`core/transport/LogReplayClient.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/transport/LogReplayClient.kt): Replayer for recorded JSONL logs through the TransportClient interface.
- [`core/session/AppState.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/session/AppState.kt): Immutable state model holding received path points, landmarks, hazards, and counters.
- [`core/session/SessionRepository.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/session/SessionRepository.kt): Unidirectional pipeline: TransportClient $\to$ PacketParser $\to$ SequenceGate $\to$ AppState.
- [`core/math/ViewportState.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/math/ViewportState.kt): World-to-screen coordinate transforms, inverse screen-to-world, pinch focal invariance, and fit-to-bounds.
- [`core/control/CommandEmitter.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/control/CommandEmitter.kt): Thread-safe monotonic sequence generator and command builder restricted strictly to valid contract commands.
- [`core/control/MotionStrategy.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/control/MotionStrategy.kt): Motion strategy interface with `RepeatedKeepAlive`, `TimedPulse`, and `LatchedUntilStop`.
- [`core/control/CommandAckStrategy.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/control/CommandAckStrategy.kt): Command acknowledgment strategy (`IntentOnlyAckStrategy`).
- [`core/control/LandmarkSource.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/control/LandmarkSource.kt): Landmark ID source interface (`PreSurveyedLandmarkSource`, `ManualEntryLandmarkSource`).
- [`core/control/CommandDispatcher.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/control/CommandDispatcher.kt): Motion dispatcher, priority ESTOP burst (20Hz) with operator unlatch confirmation and "ESTOP NOT DELIVERED" indicator.
- [`core/connection/ConnectionStateMachine.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/connection/ConnectionStateMachine.kt): Connection state machine (`DISCONNECTED`, `CONNECTING`, `CONNECTED`, `STALE`), fix age tracking, and auto-reconnect backoff.
- [`core/connection/SystemAlert.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/connection/SystemAlert.kt): System alert sealed classes for operational warnings.
- [`core/network/NetworkBinder.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/network/NetworkBinder.kt): Wi-Fi hotspot socket binding via `ConnectivityManager.bindProcessToNetwork`.
- [`service/RobotConnectionService.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/service/RobotConnectionService.kt): Foreground service maintaining continuous link and notification.

---

## 5. UI Architecture, Features & Jetpack Compose (`android/app/src/main/java/org/armadillo/mobile/`)
- [`feature/seams/VideoSource.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/feature/seams/VideoSource.kt): `VideoSource` interface, `MjpegVideoSource` streaming HTTP `multipart/x-mixed-replace`, JPEG boundary parser, and `PlaceholderVideoSource`.
- [`feature/seams/DebrisAssist.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/feature/seams/DebrisAssist.kt): Debris assistance seam clearly marked "not wired".
- [`feature/map/HazardClusterer.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/feature/map/HazardClusterer.kt): Pure function over screen-space distances clustering nearby hazards with count badges at low zoom while never mutating underlying hazard coordinates.
- [`feature/map/MapRenderer.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/feature/map/MapRenderer.kt): Dynamic stale timeout injection from state machine, layer rendering, and hazard clustering integration.
- [`ui/MainActivity.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/ui/MainActivity.kt): Activity setup, keep-screen-on, lifecycle observer for STOP fail-safe.
- [`ui/theme/Theme.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/ui/theme/Theme.kt), [`Color.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/ui/theme/Color.kt), [`Type.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/ui/theme/Type.kt): High-contrast dark industrial theme.
- [`ui/components/MapCanvas.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/ui/components/MapCanvas.kt): Canvas map renderer (polyline, directional robot marker, landmarks, clustered hazard badges, drift circle, scale bar, disclaimer, stale degradation, gestures).
- [`ui/components/CameraFeedPanel.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/ui/components/CameraFeedPanel.kt): Dedicated MJPEG camera feed panel with "NO VIDEO" fallback that never blocks map or drive controls.
- [`ui/components/DriveControls.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/ui/components/DriveControls.kt): Directional D-pad with press/hold/release pointer events, big always-visible **ESTOP** button with latch clear dialog, and landmark button.
- [`ui/components/ConnectionBanner.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/ui/components/ConnectionBanner.kt): Connection state badge (`CONNECTED`, `STALE`, `CONNECTING`, `DISCONNECTED`), fix age display, and "ESTOP NOT DELIVERED" alert.
- [`ui/components/TelemetryPanel.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/ui/components/TelemetryPanel.kt): Dynamic telemetry cards and distance display.
- [`ui/components/HazardListPanel.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/ui/components/HazardListPanel.kt): Chronological hazard list with confidence badges and tap-to-focus.
- [`ui/components/PacketStatsPanel.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/ui/components/PacketStatsPanel.kt): Sequence counter monitors (Accepted, Malformed, Duplicate, Out-of-Order).
- [`ui/components/AlertsBar.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/ui/components/AlertsBar.kt): System alert banner.
- [`ui/screens/ConsoleScreen.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/ui/screens/ConsoleScreen.kt): Master operator screen supporting Portrait stacked and Landscape split layouts, with video feed integration.
- [`ui/screens/ReplayScreen.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/ui/screens/ReplayScreen.kt): Session selector, speed slider, pause/play/seek controls, and fault toggles.
- [`ui/screens/SettingsScreen.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/ui/screens/SettingsScreen.kt): Transport selection, host/port, stale timeout, motion strategy, repeat interval, and camera feed URL configuration.

---

## 6. Automated Test Suite (`android/app/src/test/java/org/armadillo/mobile/`)
All **67 automated unit tests** across 13 test suites pass cleanly:
- [`core/packet/PacketParserTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/packet/PacketParserTest.kt): 9 tests (schema, golden sessions, malformed, ranges, unknown keys).
- [`core/transport/ReplayTransportClientTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/transport/ReplayTransportClientTest.kt): 6 tests (pacing, faults, controls, commands).
- [`core/transport/PacketLoggerAndReplayTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/transport/PacketLoggerAndReplayTest.kt): 2 tests (JSONL logging and playback).
- [`core/transport/StreamTransportClientEndToEndTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/transport/StreamTransportClientEndToEndTest.kt): 4 tests (golden sessions over TCP loopback, commands, landmark, stall, ESTOP).
- [`core/session/SessionRepositoryTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/session/SessionRepositoryTest.kt): 6 tests (all 5 golden session end-to-end assertions, sequence gate resets, fault injections).
- [`core/math/ViewportStateTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/math/ViewportStateTest.kt): 7 tests (world-to-screen transforms, Y-inversion, focal invariance, follow mode).
- [`core/control/CommandDispatcherTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/control/CommandDispatcherTest.kt): 8 tests (all 7 contract commands, restricted command set, 3 motion strategies, ESTOP burst, fail-safe, unlatch confirmation).
- [`core/connection/ConnectionStateMachineTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/connection/ConnectionStateMachineTest.kt): 4 tests (configurable staleness threshold, auto-reconnect backoff, alerts).
- [`feature/seams/MjpegVideoSourceTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/feature/seams/MjpegVideoSourceTest.kt): 4 tests (multipart/x-mixed-replace parsing, frame emission, error handling, non-blocking lifecycle).
- [`feature/map/HazardClustererTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/feature/map/HazardClustererTest.kt): 3 tests (pure screen-space clustering, zoom unclustering, immutability of stored hazard coordinates).
- [`feature/map/MapRendererTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/feature/map/MapRendererTest.kt): 7 tests (configurable stale timeout, render layers, 5k decimation, gestures, golden session renders, hazard cluster badges).
- [`feature/console/ConsoleViewModelTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/feature/console/ConsoleViewModelTest.kt): 3 tests (ESTOP omnipresence, generic telemetry, settings).
- [`ui/ConsoleComposeUiTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/ui/ConsoleComposeUiTest.kt): 4 tests (ESTOP presence/clicks across all connection states and essential UI rendering).

---

## 7. Boundary Audit Verification
- **No Position Math in `android/`**: VERIFIED. No dead reckoning, smoothing, or coordinate recalculation is written back to positions. All positions rendered are directly and solely authoritative data from received `StatePacket` instances.
- **No Imports from `Mapping/`**: VERIFIED. Neither `android/` nor `tools/fake_robot/` import any module, file, or class from `Mapping/` or `Localization/`. All test sessions and schemas are standalone JSON or contract definitions.
