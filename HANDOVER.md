# ARMADRILLO: handover and to-do list

Updated for the as-built hardware profile. Start here, then read
[`robot/README.md`](robot/README.md) and
[`docs/hardware/CONNECTIONS_AS_BUILT.md`](docs/hardware/CONNECTIONS_AS_BUILT.md).

## Where things are

| Part | Location | State |
|---|---|---|
| Android operator app | `android/` | Builds on Studio JDK 21 (AGP 8.5.2 / Gradle 8.10); unit tests pass against mock/replay streams |
| Localization engine and packet schema | `Mapping/` | 14 unit tests pass (untouched) |
| Robot software (Raspberry Pi 5) | `robot/` | Runs simulated and with fake-bus/fake-pin tests; **never run on hardware** |
| As-built wiring record | `docs/hardware/CONNECTIONS_AS_BUILT.md` | Authoritative wiring + differences from `HARDWARE_PLAN.md` |
| Older design/handoff docs | `docs/hardware/`, `docs/person2/`, `01-*.md`..`06-*.md` | Partially superseded by `asbuilt.yaml` and this handover |

## As-built reality & what changed from earlier plans

- **Profile:** `robot/config/asbuilt.yaml` supersedes `robot/config/mvp.yaml`
  and older pin proposals in `docs/hardware/CONNECTIONS.md`.
- **ADC:** PCF8591 8-bit I2C ADC (`0x48`, 3.3 V VCC, `AIN2` <- MQ-4 via 10k/10k
  divider, `divider_ratio: 0.5`), NOT an ADS1115. 8-bit resolution is ~13 mV/step
  at the ADC (~26 mV/step at the sensor) — threshold alerts only, never ppm
  without configured calibration.
- **Gas sensors:** MQ-4 fitted on `AIN2`. **MQ-136 is NOT fitted**; H2S exists
  only in firmware synthetic test mode (`simulated: true`).
- **Threshold alerts only:** predictive / model-based classification is
  scrapped. Gas hazards trigger on voltage threshold rises (`alert_rise_v`).
- **Four belts:** two DRV8833 drivers (`in_in` mode) driving left-front,
  left-rear, right-front, and right-rear belts. Left ticks = mean of the two
  left belts; right ticks = mean of the two right belts.
- **Encoders NOT wired yet:** planned IR slot sensors + 40-slot PLA discs are
  unwired (`encoders.mode: disabled` in `asbuilt.yaml`). With encoders
  disabled, the robot publishes no `state` packets (`odometry_ok: 0`) rather
  than faking a position.
- **Status LED only:** RGB LED (`GPIO10`/`GPIO9`/`GPIO11`) is a status
  indicator, NOT a 2 W pipe headlamp.
- **No debris head fitted:** `drill.simulate: true` / `drill.fitted: false`;
  Android disables the drill button when `drill_fitted=0` or `drill_simulated=true`.

## Safety rules and hardware warnings (read before any powered run)

1. **Add 10k pull-down resistors on the motor driver `IN` lines.** Pi 5 boot
   levels on `GPIO5`/`GPIO6` commonly pull high. Run
   `robot/scripts/bringup/check_gpio_boot.sh` before powering drivers.
2. **Keep the physical kill switch pressed (open) until the gateway is running.**
   The kill switch cuts `VM` motor power only; never rely on software ESTOP or
   the 250 ms watchdog alone.
3. **The 5 V 2 A supply is for light bench tests only** (tracks lifted off the
   ground). Source a 5–8 A supply for loaded driving tests.
4. **The pipe needs a real external light for the camera.** The RGB LED module
   does not illuminate the pipe interior.
5. **Set a WPA2 password on the Pi hotspot (`ARMADILLO_PSK`).** Anyone on the
   hotspot can send drive/ESTOP commands to TCP port `8080`.

## Run tests first (PC / CI)

From repository root:

```powershell
# Python (Windows venv)
robot\.venv\Scripts\python.exe -m pytest robot\tests

# Mapping engine (uses robot/compat for person1_localization)
$env:PYTHONPATH = "robot\compat"
robot\.venv\Scripts\python.exe -m unittest discover -s Mapping\tests -t Mapping

# Android (using Android Studio's JDK 21; do not upgrade AGP 8.5.2 or Gradle 8.10)
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
Set-Location android
.\gradlew.bat testDebugUnitTest --console=plain
```

## USB-debugged phone / emulator / Pi hotspot quick steps

- **Pi hotspot (app defaults):** host `10.42.0.1`, port `8080`, video
  `http://10.42.0.1:8081/stream`. Use the **Test connection** button in
  Settings to verify control TCP and video HTTP independently.
- **Android emulator:** tap **Emulator preset** in Settings (`10.0.2.2`, `8080`,
  `http://10.0.2.2:8081/stream`) against local `robot --with-camera --h2s-test-mode`.
- **USB-debugged phone:**
  1. `adb reverse tcp:8080 tcp:8080` and `adb reverse tcp:8081 tcp:8081`
  2. `adb install -r android\app\build\outputs\apk\debug\app-debug.apk`
  3. Set host `127.0.0.1`, port `8080`, video `http://127.0.0.1:8081/stream`.

## Pi bring-up checklist (none run on hardware yet)

- [ ] Add 10k pull-downs on motor IN lines and verify `check_gpio_boot.sh`
- [ ] Verify `install.sh` + `sudo ARMADILLO_PSK='...' robot/scripts/setup_hotspot.sh`
- [ ] Run `python -m robot.scripts.bringup.check_i2c` (`0x48` PCF8591, `0x68` MPU-6050)
- [ ] Run `python -m robot.scripts.bringup.test_camera --config robot/config/asbuilt.yaml`
- [ ] Run `python -m robot.scripts.bringup.test_imu --config robot/config/asbuilt.yaml` (verify left turn increases yaw, check `imu.invert`)
- [ ] Run `python -m robot.scripts.bringup.test_motors --config robot/config/asbuilt.yaml --wheels-lifted` (check each of 4 belts & invert flags)
- [ ] Run `python -m robot.scripts.bringup.test_gas --config robot/config/asbuilt.yaml` (MQ-4 preheat & clean-air baseline)
- [ ] Wire 4 IR slot encoders, update `asbuilt.yaml` `encoders.mode`, run `test_encoders.py`
- [ ] Run `calibrate_odometry.py --distance-m 1.0` to generate `robot/config/calibration.yaml`
- [ ] Add an external pipe light for the camera and source a higher-current (5–8 A) motor supply
- [ ] Survey landmarks into `robot/config/landmarks.json` in traversal order
- [ ] Test end-to-end phone control inside the PVC pipe rig and verify kill switch + ESTOP + watchdog stopping time
