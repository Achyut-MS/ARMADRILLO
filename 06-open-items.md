# Open Items — Not Yet Decided

These are tracked separately from the locked design so it's clear what's still movable.

## Tether vs. wireless

Final call still pending. Tether is the current honest default recommendation (see `01-architecture.md`), not yet a locked choice.

## Role breakdown, BOM, and timeline

Not yet built out for this specific final scope. Needs:
- Who owns IoT / ML / CG / mechanical integration across the 4-person team
- Full parts list against the locked design (chassis, tracks, debris head, camera, controller, MQ-4, MQ-136, encoders, IMU)
- A timeline working backward from the demo date

## Test environment for the demo

Need a real or built pipe section — either campus access to a suitable pipe, or a self-built demo rig — to actually run the crawler through before the final demo.

## Labeled data collection plan

Not yet defined for either classifier:
- Debris-vs-not (for the debris head recommendation)
- Gas-hazard classification (methane real-sample-driven; H2S from public/reference sensor response data only — see `04-gas-sensor-demo-plan.md`)
