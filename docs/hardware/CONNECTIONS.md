# ARMADRILLO — Connection Table (Pi 4 + Arduino UNO / HW-130 build)

Last updated: 2026-12-22. Raspberry Pi 4 does everything except drive the four belt
motors and read the MQ-4. Those two go to an Arduino UNO with an HW-130 motor shield.
The ESP32 is removed. Older builds are in git history.

**Not yet tested on hardware.**

## 0. Before wiring

- Everything unplugged: Pi supply, motor supply, USB.
- Remove the **PWR jumper** on the HW-130 so motors run from EXT_PWR only.
- Never connect motor supply (+) to any Pi pin or to the UNO 5V pin.
- Pi GPIO is 3.3 V only.

## 1. Parts

| Part | Role |
|---|---|
| Raspberry Pi 4 | Wi-Fi link to the app, camera, IMU, white LED, talks to the UNO |
| Raspberry Pi Camera Module 3 | CSI port on the Pi |
| Arduino UNO + HW-130 shield | 4 belt motors, MQ-4 reading |
| MPU-6050 | Tilt and motion (on the Pi) |
| MQ-4 | Methane (on the UNO) |
| RGB LED module | Always-white light (on the Pi), common ground: pins −, R, G, B |
| Drill motor + 1200 mAh battery | Self-powered, always on. **Not part of this wiring** |

## 2. Diagram

```
 5 V 3 A ──> Pi 4 ── CSI ribbon ──> Camera Module 3
              │  ├── GPIO2/3 (I2C) ──> MPU-6050
              │  └── GPIO17/27/22 ───> RGB LED
              └── USB-A ── USB cable ──> Arduino UNO (data + 5 V logic power)
                                           │  HW-130 shield on top
                                           ├── A0 <── MQ-4 AO   (MQ-4 VCC from UNO 5V)
                                           └── M1..M4 ──> 4 belt motors

 5 V 2 A ─ jack adapter (+) ─────────────> HW-130 EXT_PWR  M+
           jack adapter (−) ───────────────> HW-130 EXT_PWR  GND
```

## 3. Power and the Pi-to-UNO link

| From | To | Notes |
|---|---|---|
| 5 V 3 A supply | Pi 4 USB-C | A power bank must deliver 3 A |
| Pi 4 USB-A port | UNO USB-B port | Data cable, not charge-only. Powers the UNO and carries commands |
| Adapter (+) | HW-130 EXT_PWR **M+** | |
| Adapter (−) | HW-130 EXT_PWR **GND** | |

- Motors run from their **own supply**, never from the Pi or the UNO.
- Ground is common through the USB cable and the shield. No separate Pi-to-UNO ground wire.
- **No kill switch and no fuse.** Stopping is by software ESTOP or unplugging the adapter. Keep tracks off the ground and motor power wires short.
- The HW-130's L293D drivers drop about 1 V, so motors see roughly 4 V from a 5 V supply.
  The 2 A supply is for light tests only.

## 4. Drive motors (HW-130 terminals)

| Motor | HW-130 terminal |
|---|---|
| Left front | M1 |
| Left rear | M2 |
| Right front | M3 |
| Right rear | M4 |

A motor that runs backwards: swap its two wires. The shield uses UNO pins D3–D8, D11, D12
(shift register and PWM). Do not use them for anything else. The servo headers are unused.

## 5. MQ-4 gas sensor (on the UNO)

| MQ-4 | UNO |
|---|---|
| VCC | 5V |
| GND | GND |
| AO | A0 |
| DO | not connected |

- UNO analog inputs are 5 V tolerant, so no divider is needed.
- The heater draws about 150 mA and the sensor needs a few minutes to warm up.

## 6. MPU-6050 (on the Pi)

| MPU-6050 | Pi 4 header |
|---|---|
| VCC | pin 1 (3V3) |
| GND | pin 9 (GND) |
| SDA | pin 3 (GPIO2) |
| SCL | pin 5 (GPIO3) |
| AD0 | GND (address 0x68) |
| XDA, XCL, INT | not connected |

Mount it flat and away from the motors. Check with `i2cdetect -y 1`.

## 7. RGB LED module (on the Pi)

| LED | Pi 4 header |
|---|---|
| − | pin 14 (GND) |
| R | pin 11 (GPIO17) |
| G | pin 13 (GPIO27) |
| B | pin 15 (GPIO22) |

Put 220 ohm in series with R, G and B unless the board has its own resistors.
Assumes a common-ground module (labelled −). The firmware sets it to white and leaves it there; it is the only light on the robot.

## 8. Camera Module 3

With the Pi off, lift the latch on the Pi 4's **CAMERA** port (between HDMI and the audio
jack), insert the ribbon with the blue side facing the Ethernet and USB ports, and press
the latch down.

## 9. Not connected

Drill (own battery, always on), encoders (dropped), MQ-136 (dropped), DRV8833 drivers (removed), ESP32 (removed), kill switch (none).
The phone links to the Pi over Wi-Fi.

## 10. Checks before power

1. No short between adapter (+) and (−), or between UNO 5V and GND.
2. HW-130 PWR jumper removed.
3. Motor supply (+) goes only to EXT_PWR M+.
4. RGB R, G and B each go through a resistor.
