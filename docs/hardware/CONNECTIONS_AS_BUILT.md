# ARMADRILLO — As-Built Wiring Reference

**Status:** As-built wiring authority (replaces older proposals in `docs/hardware/CONNECTIONS.md` and `robot/config/mvp.yaml` where they differ). **Nothing here has been powered or tested on hardware yet.**

> [!CAUTION]
> **Power & Safety Rules:**
> - **Never** connect supply (+) (`5 V`) to any Raspberry Pi GPIO/3V3 pin.
> - **Kill switch:** sits in the `5 V` motor supply line upstream of both DRV8833 `VM` pins. It cuts **motor power only**. Keep the kill switch pressed/open until `robot-gateway` is running.
> - **Common ground:** motor supply `(-)` -> both DRV8833 `GND` pins and Pi physical **pin 39** (`GND`).
> - **Pull-downs:** fit `10 kΩ` pull-down resistors on the DRV8833 `IN` lines (especially **GPIO5** and **GPIO6**, which commonly default high at Pi 5 boot).
> - **Motor supply:** the `5 V 2 A` supply is for light tests only.

---

## 1. As-Built Subsystem Connections (Physical Pin -> BCM)

### Camera & Status Light
- **Camera:** Raspberry Pi Camera module on the **CAM/DISP (CSI)** port.
- **RGB LED module (status light only — does NOT illuminate the pipe):**
  - `GND` -> physical **pin 25** (`GND`)
  - `R` -> physical **pin 19** (`GPIO10`)
  - `G` -> physical **pin 21** (`GPIO9`)
  - `B` -> physical **pin 23** (`GPIO11`)

### I2C Sensors (`SDA` pin 3 / `GPIO2`, `SCL` pin 5 / `GPIO3`, `100 kHz` bus)
- **MPU-6050 IMU** (expected address `0x68`, verify with `i2cdetect -y 1`):
  - `VCC` -> physical **pin 1** (`3V3`)
  - `GND` -> physical **pin 9** (`GND`)
  - `SDA` -> physical **pin 3** (`GPIO2`)
  - `SCL` -> physical **pin 5** (`GPIO3`)
  - `AD0` -> `GND` (selects `0x68`)
  - `XDA`, `XCL`, `INT` -> unused
- **PCF8591 8-bit ADC** (expected address `0x48`, verify with `i2cdetect -y 1`):
  - `VCC` -> **3V3 only (never 5 V)**
  - `GND` -> shared `GND`
  - `SDA` -> physical **pin 3** (`GPIO2`)
  - `SCL` -> physical **pin 5** (`GPIO3`)
  - `AIN2` <- **MQ-4** divider node (control byte `0x02`)
  - `AIN0`, `AIN1`, `AIN3`, `AOUT` -> unused
  - *Resolution note:* 8-bit ADC over `3.3 V` gives ~`13 mV` per step at `AIN2` (~`26 mV` at the MQ-4 output across the `0.5` divider). Good for threshold alerts, poor for calibrated `ppm`.

### Gas Sensor (`MQ-4` only; `MQ-136` not fitted)
- **MQ-4 (methane):**
  - `VCC` -> physical **pin 2** (`5V`)
  - `GND` -> `GND`
  - `AO` -> `10 kΩ` series resistor to `PCF8591 AIN2` node, then `10 kΩ` resistor from that node to `GND` (`divider_ratio: 0.5`)
  - `DO` -> unused
- **MQ-136 (H2S):** **NOT fitted.** H2S alerts exist only in firmware `--h2s-test-mode` (`simulated=true`).

### Motor Drivers (`2 × DRV8833`, 4 Belt Motors)
- **Motor driver 1 — LEFT (`DRV8833`, `in_in` mode):**
  - `IN1` -> physical **pin 32** (`GPIO12`) | `OUT1/OUT2` -> **left-front belt motor**
  - `IN2` -> physical **pin 29** (`GPIO5`)  | (shared with `OUT1/OUT2` left-front)
  - `IN3` -> physical **pin 33** (`GPIO13`) | `OUT3/OUT4` -> **left-rear belt motor**
  - `IN4` -> physical **pin 31** (`GPIO6`)  | (shared with `OUT3/OUT4` left-rear)
  - `EEP / nSLEEP` -> physical **pin 17** (`3V3`)
- **Motor driver 2 — RIGHT (`DRV8833`, `in_in` mode):**
  - `IN1` -> physical **pin 12** (`GPIO18`) | `OUT1/OUT2` -> **right-front belt motor**
  - `IN2` -> physical **pin 36** (`GPIO16`) | (shared with `OUT1/OUT2` right-front)
  - `IN3` -> physical **pin 35** (`GPIO19`) | `OUT3/OUT4` -> **right-rear belt motor**
  - `IN4` -> physical **pin 38** (`GPIO20`) | (shared with `OUT3/OUT4` right-rear)
  - `EEP / nSLEEP` -> `3V3`
- **Motor power:** `5 V 2 A` supply `(+)` -> **kill switch** -> `VM` of both DRV8833 drivers. Supply `(-)` -> both driver `GND` pins and Pi physical **pin 39** (`GND`).

### Chassis & Encoders (Not Wired Yet)
- **Four belts:** each belt is driven by its own motor (excavator-style 4-belt chassis). Side odometry uses the **mean** of the two left belts and the **mean** of the two right belts.
- **Encoders (`IR slot sensor + 40-slot PLA disc`):** **NOT wired yet** (`encoders.mode: disabled` in `robot/config/asbuilt.yaml`).
  - Planned pins (BCM, **unverified**):
    - Left-front: `A = GPIO21`, `B = GPIO26`
    - Left-rear: `A = GPIO22`, `B = GPIO23`
    - Right-front: `A = GPIO24`, `B = GPIO25`
    - Right-rear: `A = GPIO27`, `B = GPIO17`
- **Unfitted subsystems:** no debris head / drill, no MQ-136 sensor, no bright forward pipe light, and no battery voltage divider are fitted.

---

## 2. How As-Built Differs from `docs/hardware/HARDWARE_PLAN.md`

| Area | `HARDWARE_PLAN.md` (earlier prototype plan) | As-Built Reality |
|---|---|---|
| Gas ADC | 16-bit **ADS1115** (or Glyph S3 USB bridge in `mvp.yaml`) | **PCF8591** 8-bit I2C ADC at `0x48`, `3.3 V`, `AIN2` only (~13 mV/step at ADC) |
| Lighting | One **2 W bright white LED** with heatsink to light the pipe | **RGB LED module** (`GPIO10/9/11`) for **status indication only** (pipe needs a real external light for camera inspection) |
| H2S / MQ-136 | MQ-4 + **MQ-136** both wired to ADC | **MQ-136 absent** — only MQ-4 is wired; H2S exists solely in `--h2s-test-mode` (`simulated=true`) |
| Drive / Chassis | Two tracked sides (`left`/`right` conceptual) | **4 independent belt motors** (excavator-style); odometry averages 2 belts per side |
| Debris head / Drill | Debris head included, manually operated | **Not fitted** (`drill.fitted: false`, simulated/disabled in UI) |
| ML | Originally proposed in `01`/`02`/`04`, later dropped | **ML scrapped** — gas hazards are threshold alerts only |
| Encoders | 8 IR optical sensors wired | **Not wired yet** (`encoders.mode: disabled`, no faked position packets) |
