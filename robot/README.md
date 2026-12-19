# ARMADRILLO robot software (Raspberry Pi 5, now a simulator)

> **Current build: Raspberry Pi 4 + ESP32-WROOM-32.** The ESP32 runs
> [`firmware/`](firmware/README.md); the Pi runs only `bridge.py` and `camera/`.
> The rest of this Python stack is the laptop simulator, and the Pi 5 sections
> below describe an old build.

TCP gateway (port 8080), dead reckoning through Person 1's engine in
`Mapping/`, motors, sensors, and an MJPEG camera stream (port 8081). Python
3.11+, Linux (or Windows / macOS / WSL for the simulator).

## Safety: read first — as-built hardware warnings

- **The software watchdog and ESTOP are NOT a safety-rated stop.** Keep the
  physical kill switch **pressed (open)** until the gateway is running and
  ready, and keep your hand on it during powered runs. It cuts motor power (`VM`)
  only.
- **Add 10k pull-down resistors on the motor driver `IN` lines.** On Raspberry
  Pi 5 boot or when the process exits, GPIO states are not guaranteed; `GPIO5`
  and `GPIO6` (used for left driver `IN2`/`IN4`) commonly pull high at boot.
  Run `robot/scripts/bringup/check_gpio_boot.sh` to inspect `pinctrl get`.
- **The 5 V 2 A motor power supply is for light bench tests only** (tracks lifted
  off the ground). Do not run heavy floor/pipe load tests on the 2 A supply.
- **The pipe needs a real external light for the Pi camera.** The as-built RGB
  LED module (`GPIO10`/`GPIO9`/`GPIO11`) is a low-power status light only and
  cannot illuminate a pipe interior.
- **Set a WPA2 password on the Pi hotspot (`ARMADILLO_PSK`).** Anyone on the
  hotspot can connect to port `8080` and drive the robot or trigger commands;
  there is no application-layer authentication.
- The motor watchdog stops motors 250 ms after the last drive command; it
  cannot help if the Pi hangs.
- ESTOP latches, survives reconnects and service restarts, and is cleared only
  on the robot: `robot/scripts/clear_estop.sh`. The Android app only clears its
  local warning state and warns that the robot latch must be cleared on the
  robot ([contract notes](docs/contract-notes.md)).
- Gas readings are threshold alerts only on an 8-bit ADC — never safety-certified
  ppm measurements. Never generate real H2S: use `--h2s-test-mode`.

## As-built hardware profile (`config/asbuilt.yaml`)

Active hardware profile: `robot/config/asbuilt.yaml` (supersedes `robot/config/mvp.yaml`
and the older proposed pins in `docs/hardware/CONNECTIONS.md`; see
[`docs/hardware/CONNECTIONS_AS_BUILT.md`](../docs/hardware/CONNECTIONS_AS_BUILT.md)).
**Nothing has run on hardware yet.**

What changed from earlier hardware plans:
- **ADS1115 -> PCF8591** 8-bit I2C ADC at `0x48` powered from **3.3 V** (never
  5 V). `AIN2` reads the MQ-4 through a 10k series / 10k to GND voltage divider
  (`divider_ratio: 0.5`). 8-bit resolution is ~13 mV per step at the ADC (~26 mV
  at the sensor), which is suitable for threshold alerts only — not ppm without
  calibrated curves.
- **MQ-136 not fitted:** H2S exists only in firmware synthetic test mode
  (`simulated: true`).
- **Four belts, two DRV8833 drivers (`in_in` mode):** left-front (`GPIO12`/`5`),
  left-rear (`GPIO13`/`6`), right-front (`GPIO18`/`16`), right-rear
  (`GPIO19`/`20`), with `EEP/nSLEEP` tied to 3.3 V. Left telemetry ticks = mean
  of LF + LR; right telemetry ticks = mean of RF + RR.
- **Encoders not wired yet:** four IR slot sensors + 40-slot PLA discs are
  planned (`encoders.mode: disabled` in `asbuilt.yaml` until wired). In
  `disabled` mode the gateway publishes NO `state` position packets and sets
  `odometry_ok: 0` (the app labels the map `NO POSITION FIX`).
- **RGB status LED only (not a 2 W headlamp):** GND pin25, R `GPIO10`, G `GPIO9`,
  B `GPIO11`.
- **No debris head fitted:** `drill.simulate: true` and `drill.fitted: false`.
  Telemetry sends `drill_fitted: 0`, so the Android drill button stays disabled.
- **Threshold gas alerts only:** threshold alerts on ADC voltage rise; no
  predictive analytics or automated inference.

## Layout

| Folder | Contents |
|---|---|
| `gateway/` | TCP server, command validation, packet log |
| `localization/` | wrapper around `DeadReckoningEngine`, simulated sensors |
| `motors/` | safety logic, simulated and gpiozero drivers (4-belt DRV8833 support) |
| `sensors/` | 4-belt encoders, BNO055 / MPU-6050 IMU, PCF8591 / ADS1115 / Glyph gas |
| `camera/` | MJPEG server (`PiCameraSource` and `TestPatternSource`) |
| `config/` | `asbuilt.yaml`, `robot.yaml`, `mvp.yaml`, optional `calibration.yaml`, `landmarks.json` |
| `scripts/` | install, hotspot, systemd units, ESTOP clear, end-to-end check |
| `scripts/bringup/` | step-by-step Pi hardware bring-up and calibration scripts |
| `compat/` | makes `person1_localization` importable for `Mapping/` |

`Mapping/` code lives in `Mapping/Localization`, but its tests import
`person1_localization`. `compat/person1_localization` maps that name without
modifying `Mapping/`:

```bash
PYTHONPATH=robot/compat python -m unittest discover -s Mapping/tests -t Mapping
```

## Run on a PC / laptop (everything simulated)

All commands run from the repository root.

```bash
python3 -m venv robot/.venv
robot/.venv/bin/pip install -r robot/requirements-dev.txt
robot/.venv/bin/python -m pytest robot/tests
robot/.venv/bin/python -m robot --with-camera --h2s-test-mode
```

In a second terminal:

```bash
robot/.venv/bin/python -m robot.scripts.e2e_check
robot/scripts/clear_estop.sh
```

### Android app connection

- **Pi hotspot default** (app defaults): host `10.42.0.1`, port `8080`, video
  `http://10.42.0.1:8081/stream`. Use `setup_hotspot.sh` with `ARMADILLO_PSK` set
  (note `setup_hotspot.sh` configures `192.168.4.1/24` unless changed to match
  NetworkManager's `10.42.0.1` shared-hotspot subnet; both are allowed in
  `network_security_config.xml`).
- **Android emulator** ("Emulator preset" button in app Settings): host
  `10.0.2.2`, port `8080`, video `http://10.0.2.2:8081/stream`.
- **USB-debugged phone** (`adb reverse tcp:8080 tcp:8080` and
  `adb reverse tcp:8081 tcp:8081`): host `127.0.0.1`, port `8080`, video
  `http://127.0.0.1:8081/stream`.

## Install & bring up on the Raspberry Pi

```bash
robot/scripts/install.sh
sudo ARMADILLO_PSK='strong-wpa2-password' robot/scripts/setup_hotspot.sh
```

Run the bring-up scripts in `robot/scripts/bringup/` before enabling autonomous
or floor driving (all print `PASS`/`FAIL` and exit non-zero on failure):

1. **Boot GPIO & pull-downs:** `bash robot/scripts/bringup/check_gpio_boot.sh`
2. **I2C devices (`0x48` PCF8591, `0x68` MPU-6050):**
   `robot/.venv/bin/python -m robot.scripts.bringup.check_i2c`
3. **Camera:**
   `robot/.venv/bin/python -m robot.scripts.bringup.test_camera --config robot/config/asbuilt.yaml`
4. **IMU (~3 s stationary gyro bias calibration + left-turn heading sign check + 2 min drift):**
   `robot/.venv/bin/python -m robot.scripts.bringup.test_imu --config robot/config/asbuilt.yaml`
5. **Motors (tracks lifted off ground, kill switch in reach):**
   `robot/.venv/bin/python -m robot.scripts.bringup.test_motors --config robot/config/asbuilt.yaml --wheels-lifted`
6. **Gas (MQ-4 preheat, baseline, live PCF8591 AIN2 volts):**
   `robot/.venv/bin/python -m robot.scripts.bringup.test_gas --config robot/config/asbuilt.yaml`
7. **Encoders (once wired):**
   `robot/.venv/bin/python -m robot.scripts.bringup.test_encoders --config robot/config/asbuilt.yaml`
8. **Odometry calibration (once encoders are wired, over an exact 1.000 m floor mark):**
   `robot/.venv/bin/python -m robot.scripts.bringup.calibrate_odometry --config robot/config/asbuilt.yaml --distance-m 1.0`
   Writes `robot/config/calibration.yaml` (automatically merged over the base
   config by `load_config`), clearing `odometry_calibrated=0`.
9. **Gateway client smoke check:**
   `robot/.venv/bin/python -m robot.scripts.bringup.client_check --host 127.0.0.1 --port 8080`

## Not tested on hardware

No hardware has been run yet: everything in `robot/` is verified only against
fake pins, a fake I2C bus, and simulation (`robot/tests` and `Mapping/tests`).
`install.sh`, `setup_hotspot.sh`, systemd units, Pi camera, DRV8833 motors,
MPU-6050, PCF8591, MQ-4, and encoders still await physical bring-up on the Pi 5.
