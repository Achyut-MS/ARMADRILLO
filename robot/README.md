# ARMADRILLO robot software (Raspberry Pi 5, now a simulator)

> **Current build: Raspberry Pi 4 + ESP32-WROOM-32.** The ESP32 runs
> [`firmware/`](firmware/README.md); the Pi runs only `bridge.py` and `camera/`.
> The rest of this Python stack is the laptop simulator, and the Pi 5 sections
> below describe an old build.

TCP gateway (port 8080), dead reckoning through Person 1's engine in
`Mapping/`, motors, sensors and an MJPEG camera stream (port 8081). Python
3.11+, Linux (or macOS / WSL for the simulator).

## Safety: read first

- **The software watchdog and ESTOP are NOT a safety-rated stop.** A physical
  kill switch or relay that cuts **motor power** is required. Wire and test it
  before the motors are ever powered.
- The watchdog stops the motors 250 ms after the last drive command. It cannot
  help if the Pi, the kernel or the process hangs hard.
- If the process is killed, or while the Pi boots, GPIO levels are not
  guaranteed by this software. Fit pull-down resistors on the motor driver
  inputs (or hold its enable/sleep line low by default).
- First powered runs: tracks off the ground, low `drive_speed`, hand on the
  kill switch.
- **Anyone on the hotspot can take control**: there is no authentication and a
  new connection replaces the old one. Use a strong Wi-Fi password.
- ESTOP latches, survives reconnects and service restarts, and is cleared only
  on the robot: `robot/scripts/clear_estop.sh`. The app's "Clear latch" does
  not clear it ([contract notes](docs/contract-notes.md)).
- Gas readings are uncertified estimates. They must not be used to decide that
  a space is safe to enter. Never generate real H2S: use test mode.

## MVP build (owned parts, 2026-12-03)

Profile: `config/mvp.yaml`. Gas from a Glyph S3, heading from an MPU-6050,
distance **estimated from drive commands** (no encoders), RGB status light.
Not run on hardware yet.

1. Flash `firmware/glyph_mq4/glyph_mq4.ino` to the Glyph S3 and wire the MQ-4
   (see the sketch's header). Plug the Glyph into a Pi USB port.
2. RGB module: `-` to GND, R/G/B to GPIO 10/9/11. Add 220 ohm in series with
   each colour unless the board has its own resistors.
3. On the Pi: `robot/scripts/install.sh`, then log out and back in. The
   installed service uses the all-simulated default, so stop it first:
   `sudo systemctl disable --now robot-gateway robot-camera`.
4. `robot/.venv/bin/python -m robot --config robot/config/mvp.yaml --with-camera`
   (add `--h2s-test-mode` for the synthetic H2S demo). Keep the robot still
   while it starts: the gyro calibrates then.
5. Motors start **simulated**. After checking the driver model, the pins, the
   kill switch and with the tracks off the ground, set `motors.simulate: false`.

Methane: after the 20 minute preheat the first 10 readings become the clean-air
baseline, so start in clean air. A rise of `alert_rise_v` raises a hazard. The
0.3 V default is untuned, and this is not a ppm measurement or a safety device.
`already_preheated: true` skips the wait after a restart of a warm sensor.

Status light: green ready, blue driving, white when the app's LED button is on,
red ESTOP or gas alert.

App buttons: `LED` toggles the white light; `HOLD TO DRILL` runs the drill while
held (not while driving). The drill is simulated until a driver and pins are
chosen: set `drill.in1`, `drill.in2` and `drill.simulate: false`.

## Layout

| Folder | Contents |
|---|---|
| `gateway/` | TCP server, command validation, packet log |
| `localization/` | wrapper around `DeadReckoningEngine`, simulated sensors |
| `motors/` | safety logic, simulated and gpiozero drivers |
| `sensors/` | encoders, BNO055 / MPU-6050, ADS1115 gas, battery |
| `camera/` | MJPEG server (separate process) |
| `config/` | `robot.yaml` (all settings), `landmarks.json` |
| `scripts/` | install, hotspot, systemd units, ESTOP clear, calibration, end-to-end check |
| `compat/` | makes `person1_localization` importable (see below) |

`Mapping/` code lives in `Mapping/Localization`, but its tests import
`person1_localization`, which fails with `ModuleNotFoundError`.
`compat/person1_localization` maps the name without changing `Mapping/`:

```bash
PYTHONPATH=robot/compat python -m unittest discover -s Mapping/tests -t Mapping
```

## Run on a laptop (everything simulated)

All commands run from the repository root.

```bash
python3 -m venv robot/.venv
```

```bash
robot/.venv/bin/pip install -r robot/requirements-dev.txt
```

```bash
robot/.venv/bin/python -m pytest robot/tests
```

```bash
robot/.venv/bin/python -m robot --with-camera --h2s-test-mode
```

In a second terminal (this drives the simulated robot and latches ESTOP):

```bash
robot/.venv/bin/python -m robot.scripts.e2e_check
```

```bash
robot/scripts/clear_estop.sh
```

The server listens on all interfaces, so others on your network can reach it.

### Android emulator

1. Start the stack as above, then start the emulator and the app.
2. In the app open **System Settings**.
3. Transport carrier: **STREAM (TCP / Wi-Fi)**.
4. Robot Host IP / Address: `10.0.2.2`. Robot TCP Port: `8080`.
5. MJPEG Video Stream URL: `http://10.0.2.2:8081/stream`.
6. **APPLY SETTINGS**.
7. Expect: a position marker updating, telemetry values, a video test pattern,
   and (with `--h2s-test-mode`) a simulated H2S hazard after about 30 s. Hold a
   drive button and the path grows; release and it stops.

Simulated geometry is made up, so distances on screen mean nothing physically.

### Real phone

Against the Pi (after `setup_hotspot.sh`):

1. Join the Wi-Fi `ARMADRILLO_ROBOT`. Choose to stay connected although it has
   no internet.
2. Same steps as above with host `192.168.4.1` and video
   `http://192.168.4.1:8081/stream`.

Against a laptop instead: use the laptop's LAN IP and open ports 8080/8081 in
its firewall. Control and map work, but **video will probably be blocked**: the
app allows cleartext HTTP only to the addresses in
`android/app/src/main/res/xml/network_security_config.xml`.

## Install on the Pi

Copy the whole repository (the engine is imported from `Mapping/`), then:

```bash
robot/scripts/install.sh
```

```bash
sudo ARMADILLO_PSK='choose-a-password' robot/scripts/setup_hotspot.sh
```

Logs: `journalctl -u robot-gateway -f` and `robot/logs/packets.log` (rotating,
5 x 5 MB by default, so only the last few hours). After editing the config:
`sudo systemctl restart robot-gateway robot-camera`.

## Pi 5 notes

- Use **gpiozero with the lgpio pin factory**. `RPi.GPIO` and `pigpio` do not
  work on the Pi 5's GPIO chip. lgpio PWM is software-timed.
- The Pi has **no analog inputs**: the MQ sensors need an ADC (ADS1115).
- MQ modules run on 5 V and their analog output can approach 5 V. Put a
  **voltage divider** before the ADS1115 (powered from 3.3 V) and enter its
  ratio as `divider_ratio`.
- Encoder sensors that output 5 V also need level shifting.
- `python3-lgpio` and `python3-picamera2` come from apt, so the venv uses
  `--system-site-packages`.

## Wiring (placeholders)

No pinout is final. `docs/hardware/CONNECTIONS.md` holds **proposed, untested**
pins; verify against the real modules, then enter them in `robot.yaml`.

| Signal | Pin (BCM) | Config key |
|---|---|---|
| Motor driver inputs, left / right | TBD | `motors.left_channels`, `motors.right_channels` |
| Motor driver model | TBD | `motors.driver_model`, `motors.mode` |
| Encoder A/B, left / right | TBD | `encoders.left`, `encoders.right` |
| I2C SDA / SCL (IMU and ADS1115) | Pi I2C1 | `imu.i2c_bus`, `gas.i2c_bus` |
| MQ-4 AO, via divider | ADS1115 ch 0 (TBD) | `gas.sensors[methane].channel` |
| MQ-136 AO, via divider | ADS1115 ch 1 (TBD) | `gas.sensors[h2s].channel` |
| Battery sense | TBD | `battery.*` |
| Camera | CSI connector | `camera.*` |
| Kill switch / relay | in the motor power line | hardware only |

`motors.mode`: `phase_enable` is a PWM pin plus a direction pin per motor.
`in_in` is two inputs per motor, which is how a DRV8833 (named in the hardware
plan) is driven: do **not** use `phase_enable` with it.

## Bring-up order

Set `simulate_all: false` once, leaving every section's `simulate: true`, then
switch sections to real one at a time. Run the previous checks after each step.

1. **Laptop simulation**: tests pass, `e2e_check` passes, emulator connects.
2. **Pi**: install, hotspot, still simulated; connect the phone. Test Wi-Fi
   range through the pipe early.
3. **Camera**: `camera.simulate: false`. "NO CAMERA - TEST PATTERN" on screen
   means it was not detected (`rpicam-hello` to debug).
4. **Motors**: kill switch first, tracks off the ground. Set mode and pins,
   `motors.simulate: false`. Check each direction (`invert: true` to fix),
   watchdog (close the app while driving), ESTOP, kill switch.
5. **Encoders and IMU**: measure `geometry.*` and set pins. A tick is one full
   quadrature cycle. Push the robot a measured metre and compare
   `distance_m`; turn it left and check that `heading_deg` **increases**.
   The MPU-6050 must be still while the service starts and its heading drifts.
   Survey landmarks into `config/landmarks.json`, **in the order the robot
   reaches them**.
6. **Gas sensors**: fit dividers, set `divider_ratio` and
   `load_resistor_ohm`, preheat, then in clean air fill `clean_air_ratio` and:
   `robot/.venv/bin/python -m robot.scripts.calibrate_gas methane`.
   Fill `r0_ohm`, `curve_a`, `curve_b`, `threshold_ppm` from the datasheet and
   your safety decision. Until then only raw volts are sent and **no gas
   hazard can trigger**. The preheat timer restarts with the service: after a
   real preheat, a restart needs `already_preheated: true`.

## Behaviour worth knowing

- The app's landmark button applies the **next** surveyed landmark in the order
  listed in `config/landmarks.json`. Press once at each, in order. After the last
  one, or on restart of the gateway, nothing more applies or it starts over.
  With a surveyed gap (`null` entry) that landmark is skipped.
- No ML: gas hazards are threshold trips only.
- If an encoder or IMU read fails, no state is sent and the app shows
  POSITION STALE. If their set-up fails, the service exits and systemd retries,
  so there is **no drive control** until fixed (or set back to simulated).
- A gas sensor failure does not stop driving.
- Encoder jumps above `max_tick_delta` are discarded and logged.
- The H2S test curve is a made-up placeholder shape, not taken from the
  MQ-136 datasheet.

## Not tested

No hardware was available: nothing here has run on a Pi, a camera, motors,
encoders, an IMU or gas sensors, and the Android app has not been connected to
it. The hardware drivers are tested only against fake pins and a fake I2C bus.
`install.sh`, `setup_hotspot.sh` and the systemd units have not been executed.
Tests ran on Python 3.12, not Bookworm's 3.11.
