# ARMADRILLO: handover and to-do list

Written 1 December 2026. Start here, then read [`robot/README.md`](robot/README.md).

## Where things are

| Part | Location | State |
|---|---|---|
| Android operator app | `android/` | Builds; 74 of 81 unit tests pass |
| Localization engine and packet schema | `Mapping/` | 14 tests pass |
| Robot software (Raspberry Pi 5) | `robot/` | 70 tests pass; runs fully simulated; **never run on hardware** |
| Hardware plan, shopping list, wiring proposal | `docs/hardware/` | Prototype decisions, partly open |
| App handoff and contract proposals | `docs/person2/` | |
| Design docs | `01-*.md` to `06-*.md` (repository root) | Parts are out of date, see below |

## Run it first

From the repository root (Linux, macOS or WSL):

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
PYTHONPATH=robot/compat robot/.venv/bin/python -m unittest discover -s Mapping/tests -t Mapping
```

```bash
robot/.venv/bin/python -m robot --with-camera --h2s-test-mode
```

Android tests: the Gradle 8.10 wrapper failed with only JDK 25 and 27
installed. This worked, using Android Studio's JDK and a Gradle 9.3.1 install
(adjust the paths):

```bash
cd android && ANDROID_HOME=~/Android/Sdk JAVA_HOME=/opt/android-studio/jbr ~/.gradle/wrapper/dists/gradle-9.3.1-all/*/gradle-9.3.1/bin/gradle --no-daemon clean testDebugUnitTest
```

## Decisions already made

- Wi-Fi hotspot from the Pi (no tether for now). Raspberry Pi 5, no separate microcontroller.
- **No ML for now.** Gas hazards are threshold alerts.
- The app's landmark button sends no id; the Pi applies the next surveyed landmark in order.
- ESTOP is cleared only on the robot (`robot/scripts/clear_estop.sh`).
- H2S is demonstrated only with the synthetic test mode. Never generate real gas.

## Safety rule before any powered run

Fit and test a **physical kill switch on motor power**. The software watchdog
and ESTOP are not a safety-rated stop. Add pull-down resistors on the motor
driver inputs, and first run with the tracks off the ground.

## To do

### 1. Check the software together (no hardware needed)
- [ ] Connect the app (emulator `10.0.2.2:8080`, video `http://10.0.2.2:8081/stream`) to the simulated robot. This has never been done.
- [ ] Press the landmark, drive, STOP and ESTOP buttons and confirm what the app shows.
- [ ] Fix the 7 failing Android tests (6 in `ConsoleComposeUiTest`, 1 in `SettingsPreferencesTest`).
- [ ] Update the Gradle wrapper so it builds on current JDKs.
- [ ] Run the robot tests on Python 3.11 (the Pi's version; so far only 3.12).

### 2. Buy and build
- [ ] Buy the remaining parts: [`docs/hardware/SHOPPING_LIST.md`](docs/hardware/SHOPPING_LIST.md).
- [ ] Choose the kill switch and the crawler power cable.
- [ ] Build the chassis; mount motors, encoder discs and sensors. Keep the IMU away from motor wiring.
- [ ] Get a bigger motor supply (5 A or 8 A). The 2 A box is for light tests only.
- [ ] Build the PVC pipe test rig.

### 3. Bring up on the Pi, in this order
Details in [`robot/README.md`](robot/README.md#bring-up-order).
- [ ] `robot/scripts/install.sh`, then `setup_hotspot.sh` (neither script has ever been run).
- [ ] Connect a real phone; test Wi-Fi range inside the pipe.
- [ ] Camera.
- [ ] Motors. For the DRV8833 set `motors.mode: in_in` and enter the pins in `robot/config/robot.yaml` (proposals in `docs/hardware/CONNECTIONS.md`, unverified).
- [ ] Encoders: set pins; measure wheel radius, ticks per revolution and track width.
- [ ] IMU: set `imu.model: mpu6050` if you buy the MPU-6050 (default is `bno055`). Check that turning left increases the heading, and measure drift.
- [ ] Survey landmarks into `robot/config/landmarks.json`, **in the order the robot reaches them**. None have coordinates yet, so the button does nothing on real hardware.
- [ ] Gas sensors: voltage dividers before the ADS1115, preheat, then `calibrate_gas`. Fill in divider ratio, load resistor, R0, curve and alert threshold. Until then no gas alert can trigger.
- [ ] Battery reading (no battery chosen yet).
- [ ] Measure watchdog and ESTOP stopping time on the real motors.

### 4. Features not built
- [ ] **Debris head control.** The hardware plan wants it switched from the phone, but there is no app button, no command in the contract and no robot code. The robot rejects `DEBRIS_ACTUATE`.
- [ ] **LED light** switching (optional in the wiring table).
- [ ] Tell the operator when a landmark press is ignored; today only the Pi log says so.
- [ ] A way to restart the landmark sequence without restarting the gateway.
- [ ] The app never calls `onLandmarkApplied`, so an explicit-id landmark would stay "pending" (the current button is not affected).
- [ ] A remote ESTOP clear, only if the team wants one. The app's "Clear latch" does not clear the robot.
- [ ] Authentication: anyone on the hotspot can take control.

### 5. Team agreements and documents
- [ ] Person 1 to agree the optional `landmark_id`, the `simulated` flag and the hazard and telemetry shapes ([`robot/docs/contract-notes.md`](robot/docs/contract-notes.md), `docs/person2/contract-proposals.md`).
- [ ] Replace the placeholder H2S test curve with one based on the MQ-136 datasheet, or say it is made up.
- [ ] Remove ML claims from `README.md`, `01-architecture.md`, `04-gas-sensor-demo-plan.md` and `06-open-items.md`, and from what you tell evaluators.
- [ ] Update the tether-versus-wireless text in the design docs.
- [ ] Fix the `docs/0*.md` links in `README.md`: those files are at the repository root.
- [ ] Delete the accidentally committed `android/.kotlin/errors/*.log` and ignore `android/.kotlin/`.
- [ ] Assign roles and a timeline; rehearse the demo and the spoken "H2S is simulated" statement.
