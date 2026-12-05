# Architecture — Locked System Design

## Chassis

Tracked vehicle — not legged, not wheeled-only.

Tracks handle wet debris and uneven pipe interiors without the complexity of gait control. This was chosen over an earlier legged/hybrid version of the same sewer concept specifically to drop the hardest subsystem (gait coordination) while staying more defensible than a purely wheeled design in wet, debris-filled conditions.

## Debris head ("nose")

Inspired by the reference image's drill nose (see `05-rejected-concepts.md` for the reference context), but redesigned for safety and to actually contribute to the graded pillars:

- **Not a rigid drill.** Real sewer blockages are soft/fibrous (grease, wet wipes, sludge), so the head functions more like a clearing/auger head than something boring through solid material.
- **Never auto-fires.** Manually operator-switched (`DEBRIS_ON` / `DEBRIS_OFF`) from the phone console and ESTOP-interlocked so ESTOP or disconnect forces it off. **No ML for now** (Dec 2026 team decision: manual control only, no ML classifier recommendation).
- Framed in the report as a manually-triggered, lower-priority feature — not something the team's grade depends on if it slips.

## Camera + controller

- Live MJPEG video feed and TCP JSON control to the Android operator console.
- **Wireless (Wi-Fi hotspot on Raspberry Pi 5) chosen for the prototype (Nov/Dec 2026)** — no physical tether for now (see `docs/hardware/HARDWARE_PLAN.md` D1). Because RF (Wi-Fi/Bluetooth) degrades underground and inside pipes, Wi-Fi range through the PVC pipe test rig must be tested early.

## Gas sensors

- **MQ-4** (methane) and **MQ-136** (H2S) — cheap semiconductor sensors, not perfectly gas-selective.
- Calibration needed before any reading means anything:
  - Clean-air baseline (R0)
  - Load resistor ~20kΩ for MQ-136
  - Preheat time — MQ-4 modules commonly need ~20 min; some MQ-136 module guides call for up to 24 hr before first use
- Calibrate the same day as any demo, same room.

See `04-gas-sensor-demo-plan.md` for how the gas sensors are demonstrated safely.
