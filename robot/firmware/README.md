# ARMADRILLO firmware (Pi 4 + ESP32 build)

| Part | Runs | Does |
|---|---|---|
| ESP32-WROOM-32 | [`wroom_main/`](wroom_main) | **Controller.** Motors, MPU-6050 heading, dead reckoning, MQ-4 alert, RGB light, ESTOP latch, drill and LED switch |
| Raspberry Pi 4 | [`../bridge.py`](../bridge.py), [`../camera/`](../camera) | Passes lines between the app (TCP 8080) and the ESP32 (USB serial, 115200), streams Camera Module 3 on 8081 |

The app protocol is unchanged. Wiring: [`docs/hardware/CONNECTIONS.md`](../../docs/hardware/CONNECTIONS.md).

## Safety: read first

- **The software watchdog and ESTOP are NOT a safety-rated stop.** A physical kill
  switch on **motor power** is required. Wire and test it before the motors run.
- Motors stop 250 ms after the last drive command, when the app disconnects, and when
  the main loop hangs for 3 s (the chip resets; the DRV8833 inputs are pulled down).
- **Anyone on the Pi's network can take control:** there is no authentication.
- ESTOP latches and survives resets. It is cleared only on the robot: hold the
  WROOM's **BOOT** button for 3 s, or run `pkill -USR1 -f robot.bridge` on the Pi. The
  app's "Clear latch" does not clear it.
- Gas readings are uncertified estimates and must never decide that a space is safe.

## Build and flash (on the laptop)

Needs `arduino-cli`, the `esp32:esp32` core (3.x or newer) and ArduinoJson 7.
Plug the WROOM into the laptop:

```bash
arduino-cli lib install ArduinoJson
arduino-cli compile --fqbn esp32:esp32:esp32 robot/firmware/wroom_main
arduino-cli upload  --fqbn esp32:esp32:esp32 -p /dev/ttyUSB0 robot/firmware/wroom_main
```

## First run

1. Copy the software to the Pi (from the repo root):

   ```bash
   tar czf - --exclude=.venv --exclude=__pycache__ robot Mapping | ssh armadrillo@<pi-address> 'mkdir -p armadrillo && tar xzf - -C armadrillo'
   ```

2. Move the WROOM's USB cable to the Pi. Motor supply **off**, tracks off the ground.
3. On the Pi (packages for the camera: `python3-picamera2 python3-yaml python3-pil`):

   ```bash
   cd ~/armadrillo && python3 -m robot.bridge --with-camera
   ```

4. Keep the robot still: the light is yellow while the gyro calibrates. This happens when the
   ESP32 powers up or resets; restarting the bridge did not reset it on our board.
5. In the app's System Settings: transport **STREAM (TCP / Wi-Fi)**, host = the Pi's
   address, port `8080`, video URL `http://<pi-address>:8081/stream`. The app only
   allows video from addresses in
   `android/app/src/main/res/xml/network_security_config.xml` (rebuild after a change).
6. Check position and telemetry, then video, then the gas voltage. Only then switch on
   the motor supply and check each direction (swap a motor's wires or set `invert` in
   `config.h`), the watchdog (close the app while driving), ESTOP and the kill switch.

## Things to know

- **The ESP32 side has not run on hardware.** It compiles and its logic is tested on
  a PC (below); the bridge is tested against a fake serial port.
- **Distance is an estimate from the drive commands** (`MAX_SPEED_M_S` in
  `config.h`, 0.25 m/s at full output: UNTUNED). Heading comes from the gyro alone
  and drifts. There are no encoders.
- Position timestamps are milliseconds since boot (no clock on the ESP32). The app
  judges freshness by arrival time, so this is harmless.
- If the MPU-6050 does not answer, driving still works but no position is sent (the
  app shows POSITION STALE); the board retries every 5 s while the robot is still.
- The MQ-4 baseline: after the 20 minute preheat the first 10 readings (10 s) are the
  clean-air baseline, so start in clean air. A rise of `alert_rise_v` (0.3 V,
  UNTUNED) raises a methane hazard. An ESP32 restart repeats the preheat: set
  `already_preheated = true` in `config.h` only for a warm sensor.
- `H2S_TEST_MODE 1` in `config.h` gives a synthetic H2S hazard after about 30 s.
- The drill is simulated until `DRILL_IN1` / `DRILL_IN2` are set in `config.h`.
- The landmark list is in `config.h` (mirrors
  `robot/config/landmarks.json`): enter surveyed coordinates there, **in the order
  the robot reaches them**.
- `DEBRIS_ACTUATE` is rejected, as before.

## Tests (PC, no hardware)

```bash
robot/firmware/tests/run_tests.sh
```

Compiles the hardware-free logic (`dead_reckoning.h`, `motor_safety.h`,
`gas_monitor.h`, `controller.h`, `protocol.h`) with g++ and checks command parsing,
the watchdog and ESTOP latch, landmarks, gas alert, and packet shapes. It also
runs the same scripted drive through Mapping's `DeadReckoningEngine` and requires
the two to agree (the firmware must stay within 1 cm).
