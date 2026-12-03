# ARMADRILLO — Connection Table (MVP build)

Last updated: 2026-12-03. Covers only the parts owned. The earlier full-prototype
table (encoders, ADS1115, MQ-136, 2 W LED) is in git history.

**Nothing here has been tested on hardware.** Pi pin numbers were checked against
gpiozero's Pi 5 pin map and the GPIO numbers against `robot/config/mvp.yaml`.
Module pin names vary by maker: match them to your board's silkscreen.

## 0. Before wiring

- Everything unplugged: Pi supply, motor supply and Glyph USB.
- Confirm the motor drivers are **DRV8833**. Section 3 applies only to that chip.
- Never connect the motor supply (+) to any Pi pin.
- Pi GPIO and Glyph pins take 3.3 V at most.

## 1. Diagram

```
 Pi 5 supply ──> Pi 5 ──CSI ribbon──> Camera
                  │ ├── I2C (pins 3, 5) ──> MPU-6050
                  │ ├── GPIO 10/9/11 ─────> RGB LED
                  │ ├── 8 GPIO ───────────> DRV8833 #1 and #2 inputs
                  │ └── USB ──────────────> Glyph S3 <── divider <── MQ-4 AO
                  │ GND (pin 39) ──┐
                  │                │
 5 V 2 A ──jack adapter (+)──> KILL SWITCH ──> VCC/VM of both drivers
           jack adapter (−)────────┴─────────> GND of both drivers
 DRV8833 #1 ──> 2 left motors        DRV8833 #2 ──> 2 right motors
```

## 2. Motor power

| From | To | Notes |
|---|---|---|
| Adapter (+) | Kill switch in | Switch must open the circuit when pressed (NC contact) |
| Kill switch out | VCC (or VM) on both drivers | |
| Adapter (−) | GND on both drivers | |
| Adapter (−) | Pi pin 39 (GND) | Common ground, required |

There is no fuse. Keep tracks off the ground and the kill switch in reach.
Keep the motor power wires short and firmly seated.

## 3. Motor drivers (DRV8833 module)

| Pi | Driver pin | Motor |
|---|---|---|
| GPIO12 (pin 32) | #1 IN1 | Left front |
| GPIO5 (pin 29) | #1 IN2 | Left front |
| GPIO13 (pin 33) | #1 IN3 | Left rear |
| GPIO6 (pin 31) | #1 IN4 | Left rear |
| GPIO18 (pin 12) | #2 IN1 | Right front |
| GPIO16 (pin 36) | #2 IN2 | Right front |
| GPIO19 (pin 35) | #2 IN3 | Right rear |
| GPIO20 (pin 38) | #2 IN4 | Right rear |
| 3V3 (pin 17) | EEP (nSLEEP) on both | Low or floating = driver asleep |

| Driver outputs | Motor |
|---|---|
| #1 OUT1, OUT2 | Left front |
| #1 OUT3, OUT4 | Left rear |
| #2 OUT1, OUT2 | Right front |
| #2 OUT3, OUT4 | Right rear |

ULT (fault) is not connected. A motor that runs backwards: swap its two wires.
The DRV8833 chip has internal pull-downs on its inputs.

## 4. MPU-6050

| MPU-6050 | Pi |
|---|---|
| VCC | 3V3 (pin 1) |
| GND | pin 9 |
| SDA | GPIO2 (pin 3) |
| SCL | GPIO3 (pin 5) |
| AD0 | GND (address 0x68) |
| XDA, XCL, INT | not connected |

Mount it flat and away from the motors.

## 5. MQ-4 through the Glyph S3

| From | To |
|---|---|
| Glyph USB port | Pi USB port (data cable) |
| Glyph 5V / USB pin | MQ-4 VCC |
| Glyph GND | MQ-4 GND |
| MQ-4 AO | first 10K, one end |
| first 10K, other end | Glyph GPIO4 |
| Glyph GPIO4 | second 10K, one end |
| second 10K, other end | GND |
| MQ-4 DO | not connected |

- The maker's pinout page names the 5 V pin **USB**; your board shows 5V.
  Measure it: about 5 V with USB plugged in.
- GPIO4 is also the Glyph's I2C SDA pin: connect nothing else to it or its
  Glink connector.
- The divider halves the voltage (`divider_ratio: 0.5`).

## 6. RGB LED module

| LED | Pi |
|---|---|
| − | pin 25 (GND) |
| R | GPIO10 (pin 19) |
| G | GPIO9 (pin 21) |
| B | GPIO11 (pin 23) |

Put 220 ohm in series with R, G and B unless the board has its own resistors.
Assumes a common-ground module (labelled −).

## 7. Camera

Pi 5 CAM/DISP connector to the camera, with the Pi off. Use the Pi 5 ribbon
(narrow end at the Pi).

## 8. Not connected

Drill motor (rating and driver not settled). Encoders, MQ-136, debris driver and
fuse are not owned. The phone links over Wi-Fi.

## 9. Checks before power

1. With a multimeter, if available: no short between adapter (+) and (−).
2. Kill switch: continuity when released, open when pressed.
3. Divider: GPIO4 reaches GND through 10K, and AO through the other 10K.
4. No wire from the motor supply (+) or MQ-4 to a Pi pin.
