# Architecture — Locked System Design

## Chassis

Tracked vehicle — not legged, not wheeled-only.

Tracks handle wet debris and uneven pipe interiors without the complexity of gait control. This was chosen over an earlier legged/hybrid version of the same sewer concept specifically to drop the hardest subsystem (gait coordination) while staying more defensible than a purely wheeled design in wet, debris-filled conditions.

## Debris head ("nose")

Inspired by the reference image's drill nose (see `05-rejected-concepts.md` for the reference context), but redesigned for safety and to actually contribute to the graded pillars:

- **Not a rigid drill.** Real sewer blockages are soft/fibrous (grease, wet wipes, sludge), so the head functions more like a clearing/auger head than something boring through solid material.
- **Never auto-fires from the proximity sensor alone.** Proximity + camera feed into a classifier that *recommends* an action; the human operator confirms from the console before it actuates. This ties the debris head to the ML pillar instead of leaving it as a purely mechanical add-on.
- Framed in the report as a manually-triggered, lower-priority feature — not something the team's grade depends on if it slips.

## Camera + controller

- Live video feed to a custom-built operator controller/console.
- **Tether recommended over wireless.** RF (WiFi/Bluetooth) degrades badly underground and through manholes; a physical tether carrying video and power is what real commercial sewer-inspection crawlers use, avoids RF range debugging, and removes battery-life risk mid-pipe.
- **Open decision:** tether vs. wireless is not yet finally confirmed by the team. Tether is the honest default recommendation, not yet a locked choice — tracked in `06-open-items.md`.

## Gas sensors

- **MQ-4** (methane) and **MQ-136** (H2S) — cheap semiconductor sensors, not perfectly gas-selective.
- Calibration needed before any reading means anything:
  - Clean-air baseline (R0)
  - Load resistor ~20kΩ for MQ-136
  - Preheat time — MQ-4 modules commonly need ~20 min; some MQ-136 module guides call for up to 24 hr before first use
- Calibrate the same day as any demo, same room.

See `04-gas-sensor-demo-plan.md` for how the gas sensors are demonstrated safely.
