# ARMADRILLO — Connection Table (Prototype)

Last updated: 2026-11-30.

**Status column:**
- **Proposed** — pin choice made by us, not yet tested.
- **Verify** — check against the module's datasheet or board silkscreen before wiring.
- **Fixed** — follows from the part's design (e.g. power in, ground).

> **Do not power anything until the kill switch (K1) and the common ground are wired and checked.**

---

## 1. Power connections

| # | From | Pin / Terminal | To | Pin / Terminal | Voltage | Wire | Status | Notes |
|---|---|---|---|---|---|---|---|---|
| P1 | Wall socket | — | Pi 5 official PSU | Plug | 230 V AC in | — | Fixed | Official supply |
| P2 | Pi 5 official PSU | USB-C | Raspberry Pi 5 | USB-C power input | 5.1 V, 5 A | — | Fixed | Pi only |
| P3 | Wall socket | — | Motor box (5 V, 2 A) | Plug | 230 V AC in | — | Fixed | Light tests only until upgrade |
| P4 | Motor box | +5 V out | Kill switch K1 | Input | 5 V | Red, 18 AWG (proposed) | Proposed | Fuse F1 on this line |
| P5 | Kill switch K1 | Output | Fuse F1 | Input | 5 V | Red | Proposed | F1: 2 A fuse (matches 2 A box). Raise with supply upgrade |
| P6 | Fuse F1 | Output | DRV8833 #1 | VM | 5 V | Red | Proposed | Motor power, left side |
| P7 | Fuse F1 | Output | DRV8833 #2 | VM | 5 V | Red | Proposed | Motor power, right side |
| P8 | Fuse F1 | Output | Gas sensor heaters (MQ-4, MQ-136) VCC | — | 5 V | Red | Proposed | Heaters are about 1 W each. Verify draw |
| P9 | Fuse F1 | Output | LED driver IN+ | — | 5 V | Red | Proposed | Through its own small fuse if available |
| P10 | Motor box | GND (−) | Pi 5 GND | Any GND pin (e.g. pin 6) | 0 V | Black | Fixed | **Common ground — required** |
| P11 | Motor box | GND (−) | DRV8833 #1 | GND | 0 V | Black | Fixed | |
| P12 | Motor box | GND (−) | DRV8833 #2 | GND | 0 V | Black | Fixed | |
| P13 | Motor box | GND (−) | MPU-6050 | GND | 0 V | Black | Fixed | Via Pi GND is also fine |
| P14 | Motor box | GND (−) | ADS1115 | GND | 0 V | Black | Fixed | |
| P15 | Motor box | GND (−) | Gas sensors GND | GND | 0 V | Black | Fixed | |
| P16 | Motor box | GND (−) | LED driver GND | — | 0 V | Black | Fixed | |
| P17 | Bench supply cable | — | Motor box / K1 | — | — | — | **Open (O1)** | Cable size not decided |

---

## 2. Motor driver connections (DRV8833 ×2)

Each DRV8833 has 2 channels. Each channel drives 1 motor. Board #1 = left track, board #2 = right track.

| # | From | Pin | To | Pin | Signal | Wire | Status | Notes |
|---|---|---|---|---|---|---|---|---|
| D1 | Pi 5 GPIO12 (PWM) | — | DRV8833 #1 | AIN1 | Speed PWM, motor LF | Signal | Proposed | Left-front motor forward |
| D2 | Pi 5 GPIO5 | — | DRV8833 #1 | AIN2 | Direction, motor LF | Signal | Proposed | |
| D3 | Pi 5 GPIO13 (PWM) | — | DRV8833 #1 | BIN1 | Speed PWM, motor LR | Signal | Proposed | Left-rear motor |
| D4 | Pi 5 GPIO6 | — | DRV8833 #1 | BIN2 | Direction, motor LR | Signal | Proposed | |
| D5 | Pi 5 GPIO18 (PWM) | — | DRV8833 #2 | AIN1 | Speed PWM, motor RF | Signal | Proposed | Right-front motor |
| D6 | Pi 5 GPIO16 | — | DRV8833 #2 | AIN2 | Direction, motor RF | Signal | Proposed | |
| D7 | Pi 5 GPIO19 (PWM) | — | DRV8833 #2 | BIN1 | Speed PWM, motor RR | Signal | Proposed | Right-rear motor |
| D8 | Pi 5 GPIO20 | — | DRV8833 #2 | BIN2 | Direction, motor RR | Signal | Proposed | |
| D9 | Pi 5 3.3 V | — | DRV8833 #1 | nSLEEP | Enable (always on) | Signal | Proposed | Tie high for prototype |
| D10 | Pi 5 3.3 V | — | DRV8833 #2 | nSLEEP | Enable (always on) | Signal | Proposed | Tie high for prototype |
| D11 | DRV8833 #1 | OUT1 / OUT2 (channel A) | Motor LF | + / − | Motor power | Motor wire | Fixed | Swap wires if direction is wrong |
| D12 | DRV8833 #1 | OUT3 / OUT4 (channel B) | Motor LR | + / − | Motor power | Motor wire | Fixed | |
| D13 | DRV8833 #2 | OUT1 / OUT2 (channel A) | Motor RF | + / − | Motor power | Motor wire | Fixed | |
| D14 | DRV8833 #2 | OUT3 / OUT4 (channel B) | Motor RR | + / − | Motor power | Motor wire | Fixed | |

> DRV8833 inputs are 3.3 V logic, which matches Pi GPIO. Verify on the board's datasheet.

---

## 3. Motor encoder connections (IR optical sensors ×8)

Each motor has 2 IR sensors (A and B), so direction can be read. Each sensor is wired to the shaft disc (40 slots).

| # | From | Pin | To | Pin | Signal | Wire | Status | Notes |
|---|---|---|---|---|---|---|---|---|
| E1 | Pi 5 3.3 V | — | IR sensor LF-A | VCC | Power | Red | Verify | Some IR sensors need 5 V. Check module |
| E2 | Pi 5 GND | — | IR sensor LF-A | GND | 0 V | Black | Fixed | |
| E3 | IR sensor LF-A | OUT | Pi 5 GPIO21 | — | Encoder A, left-front | Signal | Verify | Level-shift if sensor output is 5 V |
| E4 | IR sensor LF-B | OUT | Pi 5 GPIO26 | — | Encoder B, left-front | Signal | Verify | |
| E5 | IR sensor LR-A | OUT | Pi 5 GPIO22 | — | Encoder A, left-rear | Signal | Verify | |
| E6 | IR sensor LR-B | OUT | Pi 5 GPIO23 | — | Encoder B, left-rear | Signal | Verify | |
| E7 | IR sensor RF-A | OUT | Pi 5 GPIO24 | — | Encoder A, right-front | Signal | Verify | |
| E8 | IR sensor RF-B | OUT | Pi 5 GPIO25 | — | Encoder B, right-front | Signal | Verify | |
| E9 | IR sensor RR-A | OUT | Pi 5 GPIO27 | — | Encoder A, right-rear | Signal | Verify | GPIO27 may be reserved on some Pi HATs |
| E10 | IR sensor RR-B | OUT | Pi 5 GPIO17 | — | Encoder B, right-rear | Signal | Verify | |
| E11 | IR sensors (all 8) | VCC | Pi 5 3.3 V | — | Power | Red | Verify | Shared rail |
| E12 | IR sensors (all 8) | GND | Pi 5 GND | — | 0 V | Black | Fixed | Shared |

> **Level-shift warning:** if an IR sensor outputs 5 V, it must go through a level shifter or divider before the Pi GPIO (3.3 V max).

---

## 4. IMU connection (MPU-6050)

| # | From | Pin | To | Pin | Signal | Wire | Status | Notes |
|---|---|---|---|---|---|---|---|---|
| I1 | Pi 5 3.3 V | Pin 1 | MPU-6050 | VCC | Power | Red | Verify | Use 3.3 V on module if it allows |
| I2 | Pi 5 GND | Pin 6 | MPU-6050 | GND | 0 V | Black | Fixed | |
| I3 | Pi 5 GPIO2 (SDA) | Pin 3 | MPU-6050 | SDA | I2C data | Signal | Fixed | Shared I2C bus |
| I4 | Pi 5 GPIO3 (SCL) | Pin 5 | MPU-6050 | SCL | I2C clock | Signal | Fixed | |
| I5 | MPU-6050 | AD0 | Pi 5 GND | — | Address select (0x68) | Black | Fixed | Ties low for 0x68 |
| I6 | MPU-6050 | INT | — | — | Not connected | — | Fixed | Not used |

Mounting: keep the MPU-6050 away from motors and motor wires to limit noise (open item O12).

---

## 5. Gas sensor connections (via ADS1115)

The ADS1115 reads the gas sensors' analog outputs. Gas sensors need 5 V for heaters, but their analog outputs can reach about 5 V. **The ADS1115 input must stay at 3.3 V or below** when powered from 3.3 V.

| # | From | Pin | To | Pin | Signal | Wire | Status | Notes |
|---|---|---|---|---|---|---|---|---|
| G1 | Fuse F1 (5 V) | — | MQ-4 | VCC | Heater power | Red | Proposed | |
| G2 | MQ-4 | GND | Common GND | — | 0 V | Black | Fixed | |
| G3 | MQ-4 | AO (analog out) | Voltage divider | Input | Methane signal | Signal | Proposed | Divider to keep ≤ 3.3 V |
| G4 | Divider output | — | ADS1115 | A0 | Methane reading | Signal | Proposed | |
| G5 | MQ-4 | DO | — | — | Not connected | — | Fixed | Not used |
| G6 | Fuse F1 (5 V) | — | MQ-136 | VCC | Heater power | Red | Proposed | |
| G7 | MQ-136 | GND | Common GND | — | 0 V | Black | Fixed | |
| G8 | MQ-136 | AO | Voltage divider | Input | H2S signal | Signal | Proposed | Divider to keep ≤ 3.3 V |
| G9 | Divider output | — | ADS1115 | A1 | H2S reading | Signal | Proposed | |
| G10 | MQ-136 | DO | — | — | Not connected | — | Fixed | Not used |
| G11 | Pi 5 3.3 V | Pin 1 | ADS1115 | VDD | Power | Red | Proposed | |
| G12 | Pi 5 GND | Pin 6 | ADS1115 | GND | 0 V | Black | Fixed | |
| G13 | Pi 5 GPIO2 (SDA) | Pin 3 | ADS1115 | SDA | I2C data | Signal | Fixed | Shared with MPU-6050 |
| G14 | Pi 5 GPIO3 (SCL) | Pin 5 | ADS1115 | SCL | I2C clock | Signal | Fixed | Shared with MPU-6050 |
| G15 | ADS1115 | ADDR | Pi 5 GND | — | Address select (0x48) | Black | Fixed | |

> **Check before wiring:** the MQ-136's onboard load resistor should be about 20 kΩ (repo spec). Confirm the value on the module's board.

---

## 6. LED light connection (one 2 W white LED)

| # | From | Pin | To | Pin | Signal | Wire | Status | Notes |
|---|---|---|---|---|---|---|---|---|
| L1 | Fuse F1 (5 V) | — | LED driver | IN+ | 5 V | Red | Proposed | Driver type: confirm when LED is chosen |
| L2 | LED driver | IN− | Common GND | — | 0 V | Black | Fixed | |
| L3 | LED driver | OUT+ | LED | + | LED current | Red | Proposed | |
| L4 | LED driver | OUT− | LED | − | LED current | Black | Proposed | |
| L5 | Pi 5 GPIO10 | — | LED driver | ON/DIM input (if present) | On/off | Signal | Proposed | Optional. Only if the driver has a control input |

---

## 7. Camera connection

| # | From | Pin | To | Pin | Signal | Wire | Status | Notes |
|---|---|---|---|---|---|---|---|---|
| C1 | Pi 5 camera port (CSI) | — | Raspberry Pi camera module | Ribbon cable | Video data, power | Ribbon | Fixed | Use the correct ribbon length for Pi 5 port |

---

## 8. Kill switch and debris head

| # | From | Pin | To | Pin | Signal | Wire | Status | Notes |
|---|---|---|---|---|---|---|---|---|
| K1 | Motor box +5 V | — | Kill switch K1 (latching mushroom) | In | Main motor power | Red | Proposed | **Breaks all motor, heater and LED power when pressed** |
| K2 | Debris head motor | + / − | Debris driver output | — | Motor power | — | **Open (O8)** | Driver and motor not chosen |
| K3 | Pi 5 GPIO | — | Debris driver input | — | Debris on/off | Signal | **Open (O8)** | Operator switches it from the phone. Pin not assigned |

---

## 9. Wireless link (not a wire)

| # | From | To | Link | Notes |
|---|---|---|---|---|
| W1 | Android phone | Raspberry Pi 5 | Wi-Fi (Pi hosts access point) | Control and telemetry over the Pi's Wi-Fi. Range through pipe to be tested (O11) |
| W2 | Android phone | Raspberry Pi 5 | Wi-Fi, video stream | Camera stream on the same Wi-Fi |

---

## 10. Raspberry Pi 5 GPIO summary (proposed)

| Pi 5 pin (GPIO) | Used for | Direction | Notes |
|---|---|---|---|
| GPIO2 (pin 3) | I2C SDA (MPU-6050, ADS1115) | I/O | Fixed |
| GPIO3 (pin 5) | I2C SCL (MPU-6050, ADS1115) | I/O | Fixed |
| GPIO5 | DRV8833 #1 AIN2 (LF direction) | Out | |
| GPIO6 | DRV8833 #1 BIN2 (LR direction) | Out | |
| GPIO12 (PWM) | DRV8833 #1 AIN1 (LF speed) | Out | Hardware PWM |
| GPIO13 (PWM) | DRV8833 #1 BIN1 (LR speed) | Out | Hardware PWM |
| GPIO10 | LED control (optional) | Out | Only if LED driver has a control input. SPI pin, unused otherwise |
| GPIO16 | DRV8833 #2 AIN2 (RF direction) | Out | |
| GPIO17 | Encoder RR-B | In | |
| GPIO18 (PWM) | DRV8833 #2 AIN1 (RF speed) | Out | Hardware PWM |
| GPIO19 (PWM) | DRV8833 #2 BIN1 (RR speed) | Out | Hardware PWM |
| GPIO20 | DRV8833 #2 BIN2 (RR direction) | Out | |
| GPIO21 | Encoder LF-A | In | |
| GPIO22 | Encoder LR-A | In | |
| GPIO23 | Encoder LR-B | In | |
| GPIO24 | Encoder RF-A | In | |
| GPIO25 | Encoder RF-B | In | |
| GPIO26 | Encoder LF-B | In | |
| GPIO27 | Encoder RR-A | In | Verify not reserved |
| 3.3 V (pin 1) | Sensors, ADS1115, DRV8833 nSLEEP | Power | |
| GND (pin 6, etc.) | Common ground | — | |

---

## 11. Open items affecting connections

| # | Item | Affects |
|---|---|---|
| O1 | Power cable size and length | P17 |
| O2 | Kill switch part and position | K1 |
| O8 | Debris head motor and driver | K2, K3 |
| O11 | Wi-Fi range through pipe | W1, W2 |
| O12 | IMU mounting away from motor noise | I1–I6 |
| — | IR sensor voltage (3.3 V or 5 V) | E1, E3–E10 |
| — | MQ sensor divider values | G3, G8 |
| — | LED driver type and control | L1–L5 |
