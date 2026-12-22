# ARMADRILLO (Pi 4 + Arduino UNO)

A small tracked crawler for sewers and pipes. It drives, measures methane, estimates its
position and streams the map, camera and sensor data to an Android app over its own Wi-Fi.

The **Raspberry Pi 4 decides everything**. The **Arduino UNO** with an HW-130 shield only
runs the four belt motors and reads the MQ-4, and stops the motors by itself if the Pi goes
quiet for 250 ms.

```
phone app ──Wi-Fi (Pi hotspot 10.42.0.1)──> Pi 4 ──USB serial──> UNO + HW-130 ──> 4 belt motors
   TCP 8080: commands, state, telemetry        │  I2C: MPU-6050                    └── MQ-4 on A0
   HTTP 8081: MJPEG camera stream              │  CSI: Camera Module 3
                                               └─ GPIO: RGB LED, always white
```

| Folder | What |
|---|---|
| `pi/` | Pi software: gateway, camera, IMU, position, UNO link, tests |
| `uno/` | UNO sketch and its PC tests |
| `deploy/` | Install, boot services, hotspot, UNO flashing from the Pi |
| `android/` | The operator app |
| `docs/hardware/` | `CONNECTIONS.md` (wiring), `HARDWARE_PLAN.md` (decisions, open items) |
| `model/` | 3D chassis files |
| `tools/fake_robot/` | A fake robot for testing the app without hardware |

## Safety: read first

- **There is no kill switch.** The software ESTOP is not a safety-rated stop. To cut power,
  unplug the motor adapter. Keep the tracks off the ground for the first runs.
- Motors stop 250 ms after the last drive command, when the app disconnects, and when the
  UNO stops hearing from the Pi.
- **Anyone on the hotspot can drive the robot.** There is no login: use a strong Wi-Fi password.
- ESTOP latches and survives restarts. Clear it only on the robot: `deploy/clear_estop.sh`.
  The app's "Clear latch" does not clear it.
- Gas readings are uncalibrated and must never decide that a space is safe.

## One-time setup (on the Pi, with internet)

Wire it as in `docs/hardware/CONNECTIONS.md`, with the UNO plugged into a Pi USB port. Then:

```bash
git clone <repo url> ~/Armadrillo_UNO && cd ~/Armadrillo_UNO && git checkout uno
ARMADRILLO_PSK='choose-a-password' deploy/install.sh
```

This installs the packages, installs `arduino-cli`, flashes the UNO, sets up the hotspot
and enables the services. Nothing is uploaded from another computer.

After that, plug the Pi in, wait about a minute, join the `ARMADRILLO` Wi-Fi on the phone and
open the app (defaults: host `10.42.0.1`, port `8080`, video `http://10.42.0.1:8081/stream`).
At boot the Pi re-flashes the UNO only if the sketch changed. Update later with `deploy/update.sh`.

## Things to know

- **Nothing here has run on hardware.** The Pi code and the UNO logic are tested on a PC;
  the UNO sketch compiles for `arduino:avr:uno`.
- **Position = commanded speed x time + gyro heading.** There are no encoders.
  `odometry.full_speed_m_s` in `pi/config/robot.yaml` is UNTUNED: measure it on the rig.
  Heading drifts; landmarks (the app's landmark button) correct position.
- Keep the robot still while starting: the MPU-6050 calibrates its gyro at start-up.
- MQ-4: after a 20 minute preheat, the first 10 readings are the clean-air baseline, so start in
  clean air. A rise of `alert_rise_v` (0.3 V, UNTUNED) raises a methane hazard.
- The LED is the only light. Check on the rig that the camera image is usable.
- The drill has its own battery and is not controlled. The app still shows drill and LED buttons;
  the Pi ignores them until the app is updated.
- Serial protocol (Pi to UNO): `M <left> <right>` (-255..255) and `S`; UNO to Pi: `READY`,
  `G <0..1023>`. See `pi/armadrillo/unolink.py`.

## Tests (on a PC, no hardware)

```bash
cd pi && python3 -m venv .venv && .venv/bin/pip install -r requirements.txt -r requirements-dev.txt
.venv/bin/python -m pytest
uno/tests/run_tests.sh
cd uno && arduino-cli compile --fqbn arduino:avr:uno armadrillo_uno
```

## Run on a laptop (everything simulated)

```bash
cd pi && .venv/bin/python -c "import yaml;c=yaml.safe_load(open('config/robot.yaml'));c['simulate_all']=True;yaml.safe_dump(c,open('/tmp/sim.yaml','w'))"
.venv/bin/python -m armadrillo --config /tmp/sim.yaml --with-camera
```
