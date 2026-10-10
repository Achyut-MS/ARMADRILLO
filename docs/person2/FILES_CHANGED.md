# ARMADRILLO Person 2 — Files Created & Modified

All code and documentation created for Person 2's mobile operator console, protocol engine, map renderer, transport adapters, and standalone fake robot testing harness are listed below.

> [!NOTE]
> In accordance with the project rules, **zero files** in `Mapping/` were modified or imported, and **no position math** (extrapolation, dead reckoning, or smoothing written back to coordinates) exists in the application.

---

## 1. Documentation (`docs/person2/`)
- [`docs/person2/PROJECT_BRIEF.md`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/docs/person2/PROJECT_BRIEF.md): Master tracker, hard rules, phase checklists, TBD isolations, and contract conflict records.
- [`docs/person2/world-to-screen.md`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/docs/person2/world-to-screen.md): Coordinate frames, Y-inversion rationale, mathematical formulas, and pinch invariance proofs.
- [`docs/person2/contract-proposals.md`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/docs/person2/contract-proposals.md): Formal proposals for video stream transport, `simulated` flags, `session_id` reboot recovery, and ML debris actuation.
- [`docs/person2/HARDWARE_HANDOFF.md`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/docs/person2/HARDWARE_HANDOFF.md): Microcontroller integration guide, packet schemas, sequence rules, timing, and bring-up checklist.
- [`docs/person2/FILES_CHANGED.md`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/docs/person2/FILES_CHANGED.md): This inventory.

---

## 2. Standalone Robot Simulator (`tools/fake_robot/`)
- [`tools/fake_robot/fake_robot_server.py`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/tools/fake_robot/fake_robot_server.py): Standalone Python TCP server replaying golden sessions, responding to commands, and injecting faults.
- [`tools/fake_robot/README.md`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/tools/fake_robot/README.md): Usage guide for running the mock server.

---

## 3. Core Domain & Infrastructure (`android/app/src/main/java/org/armadillo/mobile/core/`)
- [`core/model/ContractPacket.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/model/ContractPacket.kt): Kotlin serialization data models for `StatePacket`, `EventPacket`, `HazardPacket`, `TelemetryPacket`, and `CommandPacket`.
- [`core/packet/PacketParser.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/packet/PacketParser.kt): Robust JSON parser with strict field/range validation and unknown-version warning.
- [`core/packet/SequenceGate.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/packet/SequenceGate.kt): Sequence gate tracking accepted, duplicate, out-of-order, and malformed counts.
- [`core/transport/TransportClient.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/transport/TransportClient.kt): TransportClient interface and LinkEvent sealed hierarchy isolating TBD-1.
- [`core/transport/FaultSimulationConfig.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/transport/FaultSimulationConfig.kt): Config for packet drop, duplicate, reorder, stall, and disconnect fault injection.
- [`core/transport/ReplayTransportClient.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/transport/ReplayTransportClient.kt): Golden session file replayer with timestamp delta pacing and pause/resume/seek controls.
- [`core/transport/StreamTransportClient.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/transport/StreamTransportClient.kt): Live TCP stream adapter with newline-delimited JSON framing.
- [`core/transport/PacketLogger.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/transport/PacketLogger.kt): JSONL recording of accepted/rejected inbound packets and outbound commands.
- [`core/transport/LogReplayClient.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/transport/LogReplayClient.kt): Replayer for recorded JSONL logs through the TransportClient interface.
- [`core/session/AppState.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/session/AppState.kt): Immutable state model holding received path points, landmarks, hazards, and counters.
- [`core/session/SessionRepository.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/session/SessionRepository.kt): Unidirectional pipeline: TransportClient $\to$ PacketParser $\to$ SequenceGate $\to$ AppState.
- [`core/math/ViewportState.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/math/ViewportState.kt): World-to-screen coordinate transforms, inverse screen-to-world, pinch focal invariance, and fit-to-bounds.
- [`core/control/CommandEmitter.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/control/CommandEmitter.kt): Thread-safe monotonic sequence generator and command builder.
- [`core/control/MotionStrategy.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/control/MotionStrategy.kt): Motion strategy interface with `RepeatedKeepAlive`, `TimedPulse`, and `LatchedUntilStop`.
- [`core/control/CommandAckStrategy.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/control/CommandAckStrategy.kt): Command acknowledgment strategy (`IntentOnlyAckStrategy`).
- [`core/control/LandmarkSource.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/control/LandmarkSource.kt): Landmark ID source interface (`PreSurveyedLandmarkSource`, `ManualEntryLandmarkSource`).
- [`core/control/CommandDispatcher.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/control/CommandDispatcher.kt): Motion dispatcher, priority ESTOP burst (20Hz), landmark resolution, and link-drop fail-safe.
- [`core/connection/ConnectionStateMachine.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/connection/ConnectionStateMachine.kt): Connection state machine (`DISCONNECTED`, `CONNECTING`, `CONNECTED`, `STALE`), fix age tracking, and auto-reconnect backoff.
- [`core/connection/SystemAlert.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/core/connection/SystemAlert.kt): System alert sealed classes for operational warnings.

---

## 4. Feature Modules (`android/app/src/main/java/org/armadillo/mobile/feature/`)
- [`feature/map/MapRenderModel.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/feature/map/MapRenderModel.kt): Declarative render models for polyline, robot marker, landmarks, hazards, grid, and scale bar.
- [`feature/map/PathDecimator.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/feature/map/PathDecimator.kt): Radial distance path decimation for 60fps rendering without modifying stored data.
- [`feature/map/MapRenderer.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/feature/map/MapRenderer.kt): Pure rendering function, adaptive grid generation, and stale marker degradation.
- [`feature/map/MapGestureController.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/feature/map/MapGestureController.kt): Gesture handler for pan, pinch zoom, reset view, and follow toggle.
- [`feature/controls/ControlsModels.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/feature/controls/ControlsModels.kt): State models for drive pad, ESTOP button, and landmark button.
- [`feature/telemetry/TelemetryModels.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/feature/telemetry/TelemetryModels.kt): Telemetry panel with dynamic key formatting, hazard list, and packet stats.
- [`feature/seams/VideoSource.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/feature/seams/VideoSource.kt): Video source interface and placeholder implementation.
- [`feature/seams/DebrisAssist.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/feature/seams/DebrisAssist.kt): Debris assist ML recommendation seam (disabled).
- [`feature/console/ConsoleModels.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/feature/console/ConsoleModels.kt): Console UI state, layout modes (portrait stacked / landscape split), replay mode, and settings.
- [`feature/console/ConsoleViewModel.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/main/java/org/armadillo/mobile/feature/console/ConsoleViewModel.kt): Unified ViewModel orchestrating domain repositories, connection, and controls.

---

## 5. Automated Test Suite (`android/app/src/test/java/org/armadillo/mobile/`)
- [`core/packet/PacketParserTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/packet/PacketParserTest.kt): 9 tests (schema, golden sessions, malformed, ranges, unknown keys).
- [`core/transport/ReplayTransportClientTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/transport/ReplayTransportClientTest.kt): 6 tests (pacing, faults, controls, commands).
- [`core/transport/PacketLoggerAndReplayTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/transport/PacketLoggerAndReplayTest.kt): 2 tests (JSONL logging and playback).
- [`core/transport/StreamTransportClientEndToEndTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/transport/StreamTransportClientEndToEndTest.kt): 4 tests (golden sessions over TCP loopback, commands, landmark, stall, ESTOP).
- [`core/session/SessionRepositoryTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/session/SessionRepositoryTest.kt): 6 tests (all 5 golden session end-to-end assertions, fault injections).
- [`core/math/ViewportStateTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/math/ViewportStateTest.kt): 7 tests (world-to-screen transforms, Y-inversion, focal invariance, follow mode).
- [`core/control/CommandDispatcherTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/control/CommandDispatcherTest.kt): 7 tests (all commands, 3 motion strategies, ESTOP burst, fail-safe).
- [`core/connection/ConnectionStateMachineTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/core/connection/ConnectionStateMachineTest.kt): 3 tests (staleness, auto-reconnect backoff, alerts).
- [`feature/map/MapRendererTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/feature/map/MapRendererTest.kt): 5 tests (render layers, 5k decimation, gestures, golden session renders).
- [`feature/console/ConsoleViewModelTest.kt`](file:///c:/Users/bhaga/OneDrive/文档/GitHub/ARMADRILLO/android/app/src/test/java/org/armadillo/mobile/feature/console/ConsoleViewModelTest.kt): 3 tests (ESTOP omnipresence, generic telemetry, settings).
