# Gas Sensor Demo Plan (safety-driven, already decided)

## Methane — demo live, safely

Trigger the MQ-4 with:
- Isopropyl alcohol / hand sanitizer vapor, or
- An unlit lighter's released gas, from a safe distance in a ventilated room

A commercial **"gas leak detector calibration spray"** (sold for testing household LPG detectors) is a more polished option if sourced in advance.

## H2S — do not attempt to generate real gas, live or otherwise

Real calibration-grade H2S comes in pressurized cylinders sold to industrial buyers (regulator required, HazMat shipping) — not realistically sourceable by a student team in India. There is no safe DIY substitute worth attempting. **This is a genuine safety line, not just a scope one.**

### H2S demo instead uses a firmware "test mode"

- Injects a synthetic H2S voltage curve (based on the sensor's public datasheet response curve) into the same live pipeline: **sensor input → ML classification → hazard alert → map marker**.
- Requires an explicit, spoken disclaimer to evaluators that this is a simulated event.

## Reporting honesty

The ML model for H2S hazard classification is trained on public/reference sensor response data, not on self-collected real-gas exposure. State this plainly in the report rather than implying otherwise.

## Pre-demo checklist

- [ ] Calibrate MQ-4 and MQ-136 same day as the demo, same room
- [ ] Confirm clean-air baseline (R0) for both sensors
- [ ] Verify MQ-136 load resistor (~20kΩ)
- [ ] Confirm preheat time has elapsed (MQ-4 ~20 min; MQ-136 per module guide, up to 24 hr before first use)
- [ ] Source methane trigger (calibration spray or sanitizer vapor) in advance
- [ ] Rehearse the spoken H2S simulation disclaimer
