# Gas Sensor Demo Plan (safety-driven, already decided)

## Methane — demo live, safely

Trigger the MQ-4 with:
- Isopropyl alcohol / hand sanitizer vapor, or
- An unlit lighter's released gas, from a safe distance in a ventilated room

A commercial **"gas leak detector calibration spray"** (sold for testing household LPG detectors) is a more polished option if sourced in advance.

## H2S — do not attempt to generate real gas, live or otherwise

Real calibration-grade H2S comes in pressurized cylinders sold to industrial buyers (regulator required, HazMat shipping) — not realistically sourceable by a student team in India. There is no safe DIY substitute worth attempting. **This is a genuine safety line, not just a scope one.**

### H2S demo instead uses a firmware "test mode"

- Injects a synthetic H2S voltage curve into the same live pipeline: **sensor input → threshold check → hazard alert → map marker** (**no ML is used for now** — plain threshold alert).
- The current H2S test curve in `robot/config/robot.yaml` is a **made-up placeholder curve** (not fitted from the MQ-136 datasheet); replace it with a datasheet curve before evaluation or state plainly that it is synthetic.
- Requires an explicit, spoken disclaimer to evaluators that this is a simulated event.

## Reporting honesty

**No ML is used for now** (Dec 2026 decision): both methane and H2S hazard alerts are calibrated threshold checks, and the H2S demo uses a synthetic test-mode curve rather than real-gas exposure. State both points plainly in the report and demo rather than claiming ML classification.

## Pre-demo checklist

- [ ] Calibrate MQ-4 and MQ-136 same day as the demo, same room
- [ ] Confirm clean-air baseline (R0) for both sensors
- [ ] Verify MQ-136 load resistor (~20kΩ)
- [ ] Confirm preheat time has elapsed (MQ-4 ~20 min; MQ-136 per module guide, up to 24 hr before first use)
- [ ] Source methane trigger (calibration spray or sanitizer vapor) in advance
- [ ] Rehearse the spoken H2S simulation disclaimer
