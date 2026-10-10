# ARMADRILLO Person 2 - Project Brief

## 1. Hard Rules (Mapping Split Rev 2)
- Person 1's `x`, `y`, `heading` are authoritative. The app never computes a second position estimate: no extrapolation, no smoothing written back as position.
- Render hazards exactly as received; hazard class is an opaque string; unknown classes and unknown telemetry keys render explicitly, never dropped.
- A stale position must never look live. Stale = connected but no fresh state packet within a configurable timeout (TBD-5).
- ESTOP is never queued, never depends on sequence ordering, always reachable, unaffected by map state.
- Fail safe: link drop during a motion command stops emitting motion commands and shows "control lost".
- Conventions: origin = robot pose at session start; +X initial forward; +Y 90° left; heading_deg 0 at +X, CCW, [0,360); metres, degrees, timestamp_ms; screen Y grows down so the transform must invert Y.
- No 3D, SLAM, TubeGeometry, or visual odometry.
- Unresolved items must sit behind an interface or config value (see table below).
- Never invent a field. Needed-but-unowned fields go in `docs/person2/contract-proposals.md` as PROPOSALS, not into `Mapping/`.
- Golden JSON files are a single JSON array, not JSONL. Floats have noise, so tests must use tolerances.

## 2. Module / Package Layout
Following the Person 2 plan, the application will reside in the `android/` directory:

```text
android/
├── app/
│   ├── build.gradle.kts
│   ├── src/
│   │   ├── main/
│   │   │   ├── AndroidManifest.xml
│   │   │   ├── res/
│   │   │   ├── assets/
│   │   │   └── java/org/armadillo/mobile/
│   │   │       ├── core/
│   │   │       │   ├── model/       (Contract models)
│   │   │       │   ├── packet/      (Parsing, Sequence, Staleness)
│   │   │       │   ├── transport/   (Clients, WebSocket)
│   │   │       │   ├── control/     (Dispatcher, Timing)
│   │   │       │   └── math/        (ViewportState, Transforms)
│   │   │       └── feature/
│   │   │           ├── map/         (MapCanvas, Layers, MapControls)
│   │   │           ├── controls/    (DrivePad, Estop, LandmarkButton)
│   │   │           ├── telemetry/   (TelemetryGrid, HazardPanel)
│   │   │           └── console/     (MainActivity, OperatorConsoleScreen)
│   │   └── test/java/org/armadillo/mobile/
├── build.gradle.kts
└── settings.gradle.kts
```

## 3. Phase Checklist
- [x] Phase 1: scaffold+contract
- [x] Phase 2: parsing/validation
- [x] Phase 3: transport+replay+log
- [x] Phase 4: map viewport math
- [x] Phase 5: map rendering
- [x] Phase 6: controls+commands
- [x] Phase 7: connection/stale/failsafe
- [x] Phase 8: console UI+hazard/telemetry/video seam
- [ ] Phase 9: fake robot + end-to-end + hardware handoff

## 4. TBD Isolations

| TBD Item | Isolation Strategy / Interface |
| :--- | :--- |
| **TBD-1 transport** | Abstracted behind the `TransportClient` interface (`ReplayTransportClient` vs. `SocketTransportClient`). |
| **TBD-2 motion command semantics** | Abstracted behind `CommandTimingStrategy` (e.g., `KeepAliveTimingStrategy` for continuous driving). |
| **TBD-4 hazard classes** | Represented as an opaque `String` in data models. The UI renders unknown strings as-is without crashing. |
| **TBD-5 stale timeout** | A configurable duration threshold injected into `StalenessTracker`. |
| **TBD-6 telemetry keys** | Deserialized as a generic `Map<String, JsonElement>`. The UI iterates all pairs safely. |
| **TBD-7 landmark workflow** | Handled by state machines inside `CommandDispatcher` and isolated component logic in `LandmarkButton`. |
| **TBD-8 command acks** | Validation behavior handled via `SequenceValidator` separating outbound emissions from inbound state. |

## 5. Identified Conflicts

1. **Golden Session Format (JSON vs JSONL):** 
   - *Conflict:* The mobile app design spec (Sec 3.2) and plan (Task 4) dictate parsing bare golden sessions as "Line-by-line bare objects" (JSONL). 
   - *Truth:* The exported files in `Mapping/golden_sessions/` are formatted as a single JSON array (e.g. `[{"v":1,...}, ...]`). `test_golden_sessions.py` verifies them by parsing the entire string into a list via `json.loads()`.

2. **Missing Packet Schemas:** 
   - *Conflict:* The app design spec models `CommandPacket`, `HazardPacket`, and `TelemetryPacket`.
   - *Truth:* `Mapping/schema/robot_to_app_v1.schema.json` strictly defines only the `state` and `event` (landmark_applied) packets. The other three packets simply do not exist in the official contract.

3. **Strict Validation and "Invented" Fields:** 
   - *Conflict:* The design spec proposes adding `session_id`, `estop_active`, and `simulated` directly to the `StatePacket` (Sec 2.3).
   - *Truth:* `robot_to_app_v1.schema.json` applies `"additionalProperties": false` to the State packet. If the mobile app begins serializing or expecting these extra fields without formal inclusion in Person 1's schema, it violates the contract. These must be drafted as PROPOSALS.

4. **Event Packet Rigidity:** 
   - *Conflict:* The spec attempts to make `EventPacket.event` a generic `JsonObject` to gracefully tolerate future event variants. 
   - *Truth:* The official schema enforces that `event` *must* be `"name": "landmark_applied"` with exactly `id`, `x_m`, `y_m`, and `correction_m`, denying `additionalProperties`. Parsing it as generic will not conform to the documented schema boundaries if strict validation is run upstream.
