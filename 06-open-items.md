# Open Items — Not Yet Decided

These are tracked separately from the locked design so it's clear what's still movable.

## Tether vs. wireless

**Decided (Nov 2026): Wireless Wi-Fi hotspot from Raspberry Pi 5** (no physical tether for now; see `docs/hardware/HARDWARE_PLAN.md` D1). Open test item: verify Wi-Fi range inside the PVC pipe test rig (`O11`).

## Role breakdown, BOM, and timeline

Not yet built out for this specific final scope. Needs:
- Who owns IoT / ML / CG / mechanical integration across the 4-person team
- Full parts list against the locked design (chassis, tracks, debris head, camera, controller, MQ-4, MQ-136, encoders, IMU)
- A timeline working backward from the demo date

## Test environment for the demo

Need a real or built pipe section — either campus access to a suitable pipe, or a self-built demo rig — to actually run the crawler through before the final demo.

## Labeled data collection plan

**Deferred (Dec 2026 — No ML for now):**
- Debris head is manually operator-switched from the phone console (no ML recommendation).
- Gas hazards use calibrated threshold alerts (methane from real calibration / safe vapor test; H2S from synthetic test mode only — see `04-gas-sensor-demo-plan.md`).
