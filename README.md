# Confined-Space Sewer/Pipe Inspection Crawler

## Use case

Manual scavenging — humans entering sewers by hand — is illegal in India but still happens and still kills people. It's a stated government elimination priority. A crawler that can navigate uneven, debris-filled pipe interiors gives a genuine, defensible reason to keep a human operator out of the pipe.

This is the justification the mechanical design has to keep earning at every step — not "tracks/legs are cool," but "this is why a wheeled robot alone wouldn't work here."

## Project constraints

- College minor project — not a hackathon, not an SIH submission.
- Team of 4.
- Course requirement: must include IoT (data collection), ML/analytics (deferred in current prototype — see note below), and computer graphics, with roughly equal contribution from each. This is the constraint every design decision gets checked against.

## System at a glance

| Subsystem | Approach |
|---|---|
| Chassis | Tracked vehicle — handles wet debris and uneven pipe interiors without gait-control complexity |
| Debris head | Auger/clearing-style nose, manually operator-switched from the phone console (ESTOP-interlocked; no ML for now) |
| Camera + controller | Live MJPEG video and JSON TCP control over the Raspberry Pi 5 Wi-Fi hotspot (decided Nov 2026; no tether for now) |
| Gas sensing | MQ-4 (methane) + MQ-136 (H2S), calibrated same-day as any demo; threshold alerts (no ML for now) |
| Mapping | 2D top-down map on mobile operator application (dead reckoning) — *supersedes older 3D tube concept per Mapping Split Revision 2* |

> [!IMPORTANT]
> **Revision Note (2026-09-21)**: Per team decision in `Mapping Split.docx` (Revision 2), the 3D tube visualization in older docs has been superseded by a 2D top-down map rendered in a dedicated mobile operator application. See [`docs/superpowers/specs/2026-09-21-person2-mobile-app-design.md`](docs/superpowers/specs/2026-09-21-person2-mobile-app-design.md) for the active operator application design.

## Docs index

- [`HANDOVER.md`](HANDOVER.md) — current project status, bring-up checklist, and open items
- [`robot/README.md`](robot/README.md) — Raspberry Pi 5 gateway, simulator, camera, and wiring notes
- [`01-architecture.md`](01-architecture.md) — locked system design: chassis, debris head, camera + controller, gas sensors
- [`02-pillars.md`](02-pillars.md) — IoT / ML / CG breakdown and how each pillar earns its weight
- [`03-mapping-cg.md`](03-mapping-cg.md) — 3D tube path map (superseded by 2D mobile map), dead reckoning, drift mitigation
- [`04-gas-sensor-demo-plan.md`](04-gas-sensor-demo-plan.md) — safety-driven demo strategy for methane + H2S
- [`05-rejected-concepts.md`](05-rejected-concepts.md) — hexapod / exoskeleton / legged crawler, and why each was dropped
- [`06-open-items.md`](06-open-items.md) — hardware BOM, roles/timeline, test rig, and deferred ML notes

## Status

Software simulation and Android console integration are implemented; see [`HANDOVER.md`](HANDOVER.md) for current bring-up status and [`06-open-items.md`](06-open-items.md) for remaining hardware/team items. (Wireless Wi-Fi hotspot on Raspberry Pi 5 is chosen over a tether; ML features are deferred — gas alerts use calibrated thresholds and the debris head is manually operated.)
