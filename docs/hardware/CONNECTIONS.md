# ARMADRILLO — Connection Table (Pi 4 + ESP32 build)

Last updated: 2026-12-19. Raspberry Pi 4 with Camera Module 3, joined to an
ESP32-WROOM-32 by one USB cable. Older builds are in git history.

**The wiring to the ESP32 has not been tested on hardware.** GPIO choices avoid the ESP32's
flash pins (6–11), strapping pins (0, 2, 5, 12, 15) and input-only pins except
where noted. Module pin names vary by maker: match them to your board's silkscreen.

## 0. Before wiring

- Everything unplugged: Pi supply, motor supply and USB.
- Confirm the motor drivers are **DRV8833**. Section 3 applies only to that chip.
- Never connect the motor supply (+) to any ESP32 pin.
- ESP32 GPIO pins take 3.3 V at most. The MQ-4 analog output can reach 5 V, so it
  goes through the divider in section 5.

## 1. Parts

| Part | Role |
|---|---|
| Raspberry Pi 4 | Talks to the app over Wi-Fi, streams the camera |
| Raspberry Pi Camera Module 3 | Plugs into the Pi |
| ESP32-WROOM-32 dev board | Controller: motors, IMU, gas sensor, light |
| 2 × DRV8833 | Motor drivers, 2 motors each |
| MPU-6050 | Tilt and motion |
| MQ-4 | Methane |
| RGB LED module | Status light (common ground: pins −, R, G, B) |

## 2. Diagram

```
 5 V 3 A ──> Raspberry Pi 4 ── ribbon ──> Camera Module 3
                  │
                  └── USB cable (data + power) ──> ESP32-WROOM

 WROOM ├── GPIO21/22 (I2C) ───> MPU-6050
       ├── GPIO4/16/17 ───────> RGB LED
       ├── 8 GPIO ────────────> DRV8833 #1 and #2 inputs
       └── GPIO34 <── divider <── MQ-4 AO     (MQ-4 VCC from WROOM VIN)

 5 V 2 A ──jack adapter (+)──> KILL SWITCH ──> VCC/VM of both drivers
           jack adapter (−)────────┴─────────> GND of both drivers, WROOM GND
 DRV8833 #1 ──> 2 left motors        DRV8833 #2 ──> 2 right motors
```

## 3. Power and the Pi to ESP32 link

| From | To | Notes |
|---|---|---|
| Pi 4 USB-A port | WROOM USB port | A data cable, not charge-only. No GPIO wires to the Pi |
| 5 V 3 A supply | Pi 4 USB-C port | A power bank must be able to deliver 3 A |
| Adapter (+) | Kill switch in | Switch must open the circuit when pressed (NC contact) |
| Kill switch out | VCC (or VM) on both drivers | |
| Adapter (−) | GND on both drivers | |
| Adapter (−) | WROOM GND | Common ground, required |

- The motors run from their **own supply**, never from the Pi or the WROOM.
- The kill switch cuts motor power only. The Pi and ESP32 stay on.
- There is no fuse. Keep tracks off the ground and the kill switch in reach.
  Keep the motor power wires short and firmly seated.

## 4. Motor drivers (DRV8833 module)

| WROOM | Driver pin | Motor |
|---|---|---|
| GPIO25 | #1 IN1 | Left front |
| GPIO26 | #1 IN2 | Left front |
| GPIO27 | #1 IN3 | Left rear |
| GPIO33 | #1 IN4 | Left rear |
| GPIO32 | #2 IN1 | Right front |
| GPIO23 | #2 IN2 | Right front |
| GPIO19 | #2 IN3 | Right rear |
| GPIO18 | #2 IN4 | Right rear |
| 3V3 | EEP (nSLEEP) on both | Low or floating = driver asleep |

| Driver outputs | Motor |
|---|---|
| #1 OUT1, OUT2 | Left front |
| #1 OUT3, OUT4 | Left rear |
| #2 OUT1, OUT2 | Right front |
| #2 OUT3, OUT4 | Right rear |

ULT (fault) is not connected. A motor that runs backwards: swap its two wires.
The DRV8833 chip has internal pull-downs on its inputs, so the motors stay off
while the ESP32 boots. Speed is PWM on the IN pins (the ESP32 LEDC peripheral
can drive any of these pins).

## 5. MPU-6050

| MPU-6050 | WROOM |
|---|---|
| VCC | 3V3 |
| GND | GND |
| SDA | GPIO21 |
| SCL | GPIO22 |
| AD0 | GND (address 0x68) |
| XDA, XCL, INT | not connected |

Mount it flat and away from the motors.

## 6. MQ-4 gas sensor

| From | To |
|---|---|
| MQ-4 VCC | WROOM VIN (5 V) |
| MQ-4 GND | GND |
| MQ-4 AO | first 10K, one end |
| first 10K, other end | WROOM GPIO34 |
| WROOM GPIO34 | second 10K, one end |
| second 10K, other end | GND |
| MQ-4 DO | not connected |

- The heater draws about 150 mA at 5 V and the sensor needs a few minutes to warm up.
- Powered over USB, VIN is usually a little under 5 V. Measure it.
- GPIO34 is input-only and on ADC1, which keeps working while Wi-Fi is on. Do not
  move this to an ADC2 pin.
- The divider halves the voltage (`divider_ratio: 0.5`), so AO tops out near 2.5 V.

## 7. RGB LED module

| LED | WROOM |
|---|---|
| − | GND |
| R | GPIO4 |
| G | GPIO16 |
| B | GPIO17 |

Put 220 ohm in series with R, G and B unless the board has its own resistors.
Assumes a common-ground module (labelled −). Colours: green ready, blue driving,
white when the app's LED button is on, red ESTOP or gas alert, yellow while the
robot starts up (keep it still).

## 8. Camera Module 3

With the Pi off, lift the latch on the Pi 4's **CAMERA** port (between HDMI and the
audio jack), insert the ribbon with the blue side facing the Ethernet and USB
ports, and press the latch down. Nothing from the camera goes to the ESP32.

## 9. Not connected

Drill motor (rating and driver not settled; the firmware treats it as simulated),
encoders, MQ-136, debris driver and fuse. The phone links to the Pi over Wi-Fi.

The WROOM board's own BOOT button (GPIO0) is also used: hold it for 3 s while the
robot runs to clear a latched ESTOP. Do not hold it while resetting the board.

## 10. Checks before power

1. With a multimeter, if available: no short between adapter (+) and (−), or
   between 5 V and GND on the WROOM.
2. Kill switch: continuity when released, open when pressed.
3. Divider: GPIO34 reaches GND through 10K, and AO through the other 10K.
4. No wire from the motor supply (+) or MQ-4 AO to a WROOM pin without the divider.
   RGB R, G and B each go through a resistor.
5. Grounds joined: adapter (−), drivers, WROOM (the USB cable joins the Pi).
