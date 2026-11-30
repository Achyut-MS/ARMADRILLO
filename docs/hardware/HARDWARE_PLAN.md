# ARMADRILLO — Hardware Plan (Prototype)

Status: **Prototype, decisions in progress.** Last updated: 2026-11-30.

This document records what we decided, why, and what is still open. It is the single place to check before buying or wiring anything.

---

## 1. Project in one paragraph

A small tracked crawler that goes inside a sewer or pipe, so a human does not have to. It drives through the pipe, measures gas (methane and H2S), estimates its own position on a 2D map, and streams that map and sensor data to an Android phone app. The operator can drive it, press an emergency stop, and set landmarks to correct position drift. A manually operated debris head is included. Same concept as the repo docs.

---

## 2. Decisions made so far

| # | Topic | Decision | Notes |
|---|---|---|---|
| D1 | Link to operator | **Wireless (Wi-Fi)** | Phone connects to the Pi's Wi-Fi. Docs warned RF degrades underground; test this early. |
| D2 | Main computer | **Raspberry Pi 5** | Runs the Python localization engine, network server, camera, and motor control. Replaces the earlier ESP32-S3 plan. |
| D3 | Microcontroller | **None** | Pi 5 handles motors and encoders directly. Timing risk accepted; test early. |
| D4 | Operator UI | **Android phone app** (existing repo app) | |
| D5 | Position estimate | **Encoders + IMU** (dead reckoning) | No GPS. GPS does not work underground, and phone GPS is only accurate to several metres. |
| D6 | IMU | **MPU-6050** | Gyro and accelerometer only, no compass. Heading drifts; landmark reset corrects it. |
| D7 | Track motors | **4 × 5 V DC gear motors, 200 RPM, 1:48 gearbox** (micro:bit TT style) | Gear ratio read from the listing as "1.48"; assumed 1:48. Confirm. No encoder, so we add one. |
| D8 | Encoders | **IR optical slot sensor + 40-slot PLA disc**, one per motor shaft | Two sensors per motor are needed for direction (8 sensors total). Medium disc chosen over simple or fine. |
| D9 | Motor drivers | **2 × DRV8833** (SKU 699498, ₹79 each, in stock) | 1.2 A continuous, 2 A peak per channel. Little margin at motor stall; avoid long stalls. |
| D10 | Gas sensors | **MQ-4 (methane) + MQ-136 (H2S)** | H2S demo uses firmware test mode only. No real H2S gas. |
| D11 | Camera | **Raspberry Pi camera module, in first build** | Streams to the phone. |
| D12 | Light | **One bright white LED with heatsink, pointed forward with the camera** | Part still being searched (2 W target). |
| D13 | Debris head | **Included, manually operated** | Operator switches it on from the phone. No ML recommendation. |
| D14 | Chassis | **Self-built, PLA** (3D printed) | Pre-built kits found but not chosen. PLA is brittle and softens around 55–60 °C; PETG or ASA is stronger if reprints are needed. |
| D15 | Test environment | **Self-built PVC pipe rig** | Tape markers serve as landmarks. |
| D16 | Power — Pi 5 | **Official Pi 5 supply** (5.1 V, 5 A) | Pi only. |
| D17 | Power — motors | **Bench supply, 5 V**, started with the **2 A box** on hand | Light tests only. Upgrade to 5 A or 8 A when stock returns. |
| D18 | Battery | **None for now** | Direct supply from bench. Battery is a later decision. |

---

## 3. Power plan

Two separate supplies. They share ground, not power.

```
Wall socket
  ├── Pi 5 official supply (5.1 V, 5 A)  → Raspberry Pi 5 only
  └── Motor supply (5 V)                 → DRV8833 ×2 → 4 motors
                                          → LED and sensors (via Pi 5V rail or separate small supply)
```

### Expected current draw (estimates — verify against datasheets)

| Load | Normal | Stall / peak |
|---|---|---|
| 4 × 5 V motors | about 2 A total | about 4–6 A total |
| Pi 5 | about 2–3 A at 5 V | higher under heavy load |
| Gas sensor heaters (×2) | about 1 W each | — |
| LED, MPU-6050, ADC | under 1 W | — |

### Supply status

| Supply | Rating | Status | Use |
|---|---|---|---|
| Pi 5 official PSU | 5.1 V, 5 A | Owned | Pi only |
| Motor box | 5 V, 2 A | Owned | Light motor tests only |
| NHP 5 V 8 A SMPS (SKU 564860) | 8 A | Out of stock (₹1,072) | Upgrade target |
| NHP 5 V 5 A SMPS (SKU 1608082) | 5 A | Out of stock (₹851) | Upgrade target |
| 5 V 10 A | 10 A | Not found on robu.in | — |

**Rule for now:** with the 2 A box, keep motors at low speed, do not push them against obstacles, and keep stall time short.

---

## 4. Wiring summary (to verify when wiring)

- **Pi 5 GPIO (3.3 V logic)** → DRV8833 inputs (2 boards, 4 motor channels).
- **Pi 5 GPIO** → 8 IR encoder sensor outputs (2 per motor).
- **Pi 5 I2C** → MPU-6050 (IMU) and ADS1115 (gas ADC).
- **Gas sensors (analog out)** → ADS1115 inputs. MQ-136 needs about 20 kΩ load resistor (check the module's onboard value). Both need preheating before use.
- **Pi 5 camera port (CSI)** → camera module.
- **LED** → Pi 5 5 V rail or small supply, through a driver or resistor per the LED's data sheet.
- **Kill switch:** hardwired, in the motor power line, upstream of the DRV8833s. **Not yet decided.**
- **Grounds:** common ground between Pi, motor supply, and sensors. **Confirm before wiring.**

---

## 5. Software-visible facts that drive hardware choices

- Position comes from encoder ticks + IMU heading. Person 1's engine needs the wheel/track radius, ticks per revolution, and track width. **These must be measured on the built chassis** (open item).
- Motor watchdog in the robot docs is 250 ms. Pi 5 is Linux, so timing jitter is possible; measure it on the real rig.
- Camera video is out-of-band from the control link, per the repo docs.

---

## 6. Open items (not decided)

| # | Item | Why it matters |
|---|---|---|
| O1 | Power cable size and length (bench to crawler) | Cable must carry motor current without big voltage drop at 5 V. |
| O2 | Hardwired kill switch part and position | Required by the robot docs. Software ESTOP is not safety-rated. |
| O3 | Motor supply upgrade (5 A or 8 A) | 2 A box is not enough for full stall. |
| O4 | Gear ratio confirmation (1:48) | Affects encoder counts per track distance. |
| O5 | Encoder sensor part and mounting | Sensor part not picked yet. |
| O6 | MPU-6050, MQ-4, MQ-136, ADS1115 prices and stock | Not checked yet. |
| O7 | LED part (2 W with heatsink, driver?) | Search still open. |
| O8 | Debris head motor and driver | Not picked yet. |
| O9 | Chassis material for real build (PLA vs PETG/ASA) | Durability in wet pipe. |
| O10 | Battery (later) | Deferred by decision D18. |
| O11 | Wi-Fi range test through pipe rig | Docs warn RF degrades underground. |
| O12 | Real track radius and track width measurements | Needed for position estimate. |

---

## 7. Next steps

1. Finish buying remaining parts (see `SHOPPING_LIST.md`).
2. Build the chassis and mount motors and encoders.
3. Bench-test: Pi drives motors through DRV8833, reads encoders, reads IMU and gas sensors.
4. Measure encoder counts per track distance on the rig.
5. Test Wi-Fi link and camera stream to the phone app.
6. Decide O1 (cable) and O2 (kill switch) before any powered run.

---

## 8. Decision log

- **Nov 2026:** Wireless link chosen over tether.
- **Nov 2026:** Raspberry Pi 5 chosen as the main computer; ESP32-S3 and ESP32-C6 dropped.
- **Nov 2026:** GPS rejected for position (no signal underground; phone GPS too coarse).
- **Nov 2026:** MPU-6050 chosen over BNO055/BNO085.
- **Nov 2026:** Self-built PLA chassis chosen; pre-built kits reviewed (Dagu Rover 5 discontinued; Black Gladiator ₹2,849 Robocraze; Tamiya ₹14–20 abroad, no India price found).
- **Nov 2026:** 4 × 5 V motors chosen for prototype over 12 V/24 V.
- **Nov 2026:** Motors need encoders added; IR slot sensor chosen; medium 40-slot disc chosen.
- **Nov 2026:** DRV8833 chosen over TB6612FNG (₹489, in stock) and L298N (runs hot).
- **Nov 2026:** Battery deferred; direct bench supply instead.
- **Nov 2026:** Motor supply: 2 A box for now; 5 A/8 A out of stock.
- **Nov 2026:** One bright white LED chosen over LED strip.
