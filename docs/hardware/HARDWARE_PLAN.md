# ARMADRILLO — Hardware Plan (Prototype)

Status: **Prototype, decisions in progress.** Last updated: 2026-12-22.

This document records what we decided, why, and what is still open. It is the single place to check before buying or wiring anything. Wiring detail lives in `CONNECTIONS.md`.

---

## 1. Project in one paragraph

A small tracked crawler that goes inside a sewer or pipe, so a human does not have to. It drives through the pipe, measures methane, estimates its own position on a 2D map, and streams that map, the camera and sensor data to an Android phone app. The operator can drive it, press an emergency stop, and set landmarks to correct position drift. A drill is on board, on its own battery, outside the control system.

---

## 2. Decisions made so far

| # | Topic | Decision | Notes |
|---|---|---|---|
| D1 | Link to operator | **Wireless (Wi-Fi)** | Phone connects to the Pi's Wi-Fi. Docs warned RF degrades underground; test this early. |
| D2 | Main computer | **Raspberry Pi 4** | Runs the Python localization engine, network server, camera, IMU and white LED. Replaces the Pi 5 plan. |
| D3 | Microcontroller | **Arduino UNO + HW-130 motor shield** | Drives the 4 belt motors and reads the MQ-4. Linked to the Pi by USB. Replaces "none" and the ESP32 (removed entirely). |
| D4 | Operator UI | **Android phone app** (existing repo app) | |
| D5 | Position estimate | **Commanded speed × time + IMU heading** (dead reckoning) | No GPS, no encoders. Speed per command level must be calibrated on the rig. Landmarks reset drift. |
| D6 | IMU | **MPU-6050**, on the Pi I2C bus | Gyro and accelerometer only, no compass. Heading drifts; landmark reset corrects it. |
| D7 | Track motors | **4 × 5 V DC gear motors, 200 RPM, 1:48 gearbox** (micro:bit TT style) | Gear ratio read from the listing as "1.48"; assumed 1:48. Confirm. |
| D8 | Encoders | **Dropped** | Replaced by D5. |
| D9 | Motor drivers | **HW-130 shield** (L293D) on the UNO, terminals M1–M4 | DRV8833 dropped. L293D drops about 1 V, so motors see roughly 4 V from a 5 V supply. |
| D10 | Gas sensor | **MQ-4 (methane) only**, on UNO A0 | MQ-136 dropped. No external ADC. UNO 10-bit ADC at 5 V is used directly, no divider. |
| D11 | Camera | **Raspberry Pi Camera Module 3**, on the Pi CSI port | Streams to the phone. |
| D12 | Light | **RGB LED module on Pi GPIO, always white** | Serves as the pipe light. No status colors. |
| D13 | Drill | **Own 1200 mAh battery, always on, outside this wiring** | App drill control is dropped. |
| D14 | Chassis | **Self-built, PLA** (3D printed) | PLA is brittle and softens around 55–60 °C; PETG or ASA is stronger if reprints are needed. |
| D15 | Test environment | **Self-built PVC pipe rig** | Tape markers serve as landmarks. |
| D16 | Power — Pi 4 | **5 V 3 A supply** on USB-C | Pi only. The UNO is powered from the Pi over USB. |
| D17 | Power — motors | **5 V 2 A adapter** straight into HW-130 EXT_PWR | Light tests only. PWR jumper removed. |
| D18 | Battery | **None for the main system** | Direct supply from the wall. |
| D19 | Kill switch | **None** | Stop by software ESTOP or unplugging the adapter. |

---

## 3. Power plan

Two separate supplies, joined by a common ground through the USB cable and the shield. The drill has its own battery and is not part of this plan.

```
Wall socket
  ├── 5 V 3 A supply → Raspberry Pi 4 ──USB──> Arduino UNO (logic, MQ-4)
  └── 5 V 2 A adapter → HW-130 EXT_PWR → 4 motors
```

### Expected current draw (estimates — verify against datasheets)

| Load | Normal | Stall / peak |
|---|---|---|
| 4 × 5 V motors | about 2 A total | about 4–6 A total |
| Pi 4 | about 1.5–3 A at 5 V | higher under heavy load |
| MQ-4 heater | about 150 mA | — |
| UNO, LED, MPU-6050 | under 1 W | — |

### Supply status

| Supply | Rating | Status | Use |
|---|---|---|---|
| Pi 4 supply | 5 V, 3 A | Owned | Pi and UNO only |
| Motor adapter | 5 V, 2 A | Owned | Light motor tests only |
| NHP 5 V 8 A SMPS (SKU 564860) | 8 A | Out of stock (₹1,072) | Upgrade target |
| NHP 5 V 5 A SMPS (SKU 1608082) | 5 A | Out of stock (₹851) | Upgrade target |

**Rule for now:** with the 2 A supply, keep motors at low speed, do not push them against obstacles, and keep stall time short. The HW-130 has no current limit and there is no fuse or kill switch.

---

## 4. Wiring summary

See `CONNECTIONS.md` for pins and checks.

- **Pi 4 USB** → UNO USB-B (commands and power).
- **UNO + HW-130** → 4 belt motors on M1–M4, MQ-4 analog output on A0.
- **Pi 4 I2C** → MPU-6050.
- **Pi 4 GPIO** → RGB LED (through resistors), always white.
- **Pi 4 CSI** → Camera Module 3.
- **Motor supply** straight to HW-130 EXT_PWR. No kill switch.

---

## 5. Software-visible facts that drive hardware choices

- Position comes from commanded speed × time + IMU heading. Speed at each command level **must be measured on the built chassis** (open item).
- Motor watchdog in the robot docs is 250 ms. The Pi sends drive commands to the UNO over USB serial, so the UNO should stop the motors if commands stop arriving.
- Camera video is out-of-band from the control link, per the repo docs.
- Gas reading is a 10-bit value from A0: good for threshold alerts, not calibrated ppm.

---

## 6. Open items (not decided)

| # | Item | Why it matters |
|---|---|---|
| O1 | Power cable size and length (supply to crawler) | Cable must carry motor current without big voltage drop at 5 V. |
| O2 | No hardware kill switch | The robot docs require one; software ESTOP is not safety-rated. |
| O3 | Motor supply upgrade (5 A or 8 A) | 2 A supply is not enough for full stall. |
| O4 | Gear ratio confirmation (1:48) | Affects speed calibration. |
| O5 | Speed calibration | Measure real speed per command level to make dead reckoning usable. |
| O6 | Pi-to-UNO serial protocol | Needs defining when we reach the codebase. |
| O7 | RGB LED as pipe light | Check on the rig that the camera image is usable. |
| O8 | Chassis material for real build (PLA vs PETG/ASA) | Durability in wet pipe. |
| O9 | Wi-Fi range test through pipe rig | Docs warn RF degrades underground. |
| O10 | Real track width measurement | Needed for turning estimate. |

---

## 7. Next steps

1. Wire the build per `CONNECTIONS.md`.
2. Bench-test: Pi talks to the UNO, UNO drives motors, MQ-4 reads, IMU reads.
3. Update the codebase for the new split (separate task).
4. Test Wi-Fi link and camera stream to the phone app.
5. Measure speed per command level (O5).

---

## 8. Decision log

- **Nov 2026:** Wireless link chosen over tether.
- **Nov 2026:** GPS rejected for position (no signal underground; phone GPS too coarse).
- **Nov 2026:** MPU-6050 chosen over BNO055/BNO085.
- **Nov 2026:** Self-built PLA chassis chosen; pre-built kits reviewed.
- **Nov 2026:** 4 × 5 V motors chosen for prototype over 12 V/24 V.
- **Nov 2026:** Motors need encoders added; IR slot sensor chosen; medium 40-slot disc chosen.
- **Nov 2026:** Battery deferred; direct supply instead.
- **Dec 2026:** Pi 5 and ESP32 plans replaced by Pi 4 plus Arduino UNO with HW-130 shield.
- **Dec 2026:** DRV8833 drivers, MQ-136 and the external ADC dropped. MQ-4 moved to UNO A0.
- **Dec 2026:** Drill kept, on its own battery, outside the wiring.
- **Dec 2026:** RGB LED, always white, replaces the bright white LED and status colors.
- **Dec 2026:** Encoders dropped; position from commanded speed × time + IMU heading.
- **Dec 2026:** Kill switch removed; App drill control dropped; Pi-to-UNO link is USB.
