# Confined-Space Sewer/Pipe Inspection Crawler

## Use case

Manual scavenging — humans entering sewers by hand — is illegal in India but still happens and still kills people. It's a stated government elimination priority. A crawler that can navigate uneven, debris-filled pipe interiors gives a genuine, defensible reason to keep a human operator out of the pipe.

This is the justification the mechanical design has to keep earning at every step — not "tracks/legs are cool," but "this is why a wheeled robot alone wouldn't work here."

## Project constraints

- College minor project — not a hackathon, not an SIH submission.
- Team of 4.
- Course requirement: must include IoT (data collection), ML (processing/analysis), and computer graphics, with roughly equal contribution from each. This is the constraint every design decision gets checked against.

## System at a glance

| Subsystem | Approach |
|---|---|
| Chassis | Tracked vehicle — handles wet debris and uneven pipe interiors without gait-control complexity |
| Debris head | Auger/clearing-style nose, ML-recommended and operator-confirmed, never auto-fires |
| Camera + controller | Live video to a custom operator console; tether recommended over wireless (open decision) |
| Gas sensing | MQ-4 (methane) + MQ-136 (H2S), calibrated same-day as any demo |
| Mapping | 2D top-down map on mobile operator application (dead reckoning) — *supersedes older 3D tube concept per Mapping Split Revision 2* |

> [!IMPORTANT]
> **Revision Note (2026-09-21)**: Per team decision in `Mapping Split.docx` (Revision 2), the 3D tube visualization in older docs has been superseded by a 2D top-down map rendered in a dedicated mobile operator application. See [`docs/superpowers/specs/2026-09-21-person2-mobile-app-design.md`](docs/superpowers/specs/2026-09-21-person2-mobile-app-design.md) for the active operator application design.

## Docs index

- [`docs/01-architecture.md`](docs/01-architecture.md) — locked system design: chassis, debris head, camera + controller, gas sensors
- [`docs/02-pillars.md`](docs/02-pillars.md) — IoT / ML / CG breakdown and how each pillar earns its weight
- [`docs/03-mapping-cg.md`](docs/03-mapping-cg.md) — 3D tube path map, dead reckoning, drift mitigation
- [`docs/04-gas-sensor-demo-plan.md`](docs/04-gas-sensor-demo-plan.md) — safety-driven demo strategy for methane + H2S
- [`docs/05-rejected-concepts.md`](docs/05-rejected-concepts.md) — hexapod / exoskeleton / legged crawler, and why each was dropped
- [`docs/06-open-items.md`](docs/06-open-items.md) — tether vs. wireless, BOM, roles/timeline, test rig, labeled data plan

## Status

Concept and system design are locked. Open items (tether vs. wireless, BOM, team roles, timeline, test environment, labeled data collection) are tracked in `docs/06-open-items.md` and still need to be closed out.
