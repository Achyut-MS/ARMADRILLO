// ARMADRILLO main controller: ESP32-WROOM-32.
//
// Drives the four motors through two DRV8833s, reads the MPU-6050 and MQ-4, does
// dead reckoning and drives the RGB status light. It talks to the Raspberry Pi 4
// over its USB serial port; the Pi (robot/bridge.py) passes lines to and from the
// app and streams the camera.
//
// Serial protocol, 115200 baud, one message per line:
//   in   app command JSON, or from the bridge only: LINK_UP, LINK_DOWN, CLEAR_ESTOP
//   out  app packet JSON (starts with '{'), READY after boot, other text is a log
//
// Board: "ESP32 Dev Module". Libraries: ArduinoJson 7. Wiring: docs/hardware/CONNECTIONS.md.
//
// NOT a safety-rated stop: a physical kill switch on motor power is required. The
// watchdog stops the motors 250 ms after the last drive command, and a hung loop
// resets the chip (the DRV8833 inputs are pulled down, so the motors stay off).
#include <Arduino.h>
#include <esp_task_wdt.h>

#include "config.h"
#include "controller.h"
#include "hw_motors.h"
#include "hw_mpu6050.h"
#include "status_light.h"

using namespace armadrillo;

static constexpr size_t MAX_LINE = 4096;
static constexpr size_t PACKET_CAP = 1024;

static Drv8833Motors motorHal;
static DrillOutput drillHal;
static Mpu6050 imu;
static bool linked = false;  // the bridge has an app connected

// Constructed in setup(), after the motor pins are safe.
static MotorSafety* motors;
static Drill* drill;
static DeadReckoning* loc;
static LandmarkSequence* landmarks;
static Controller* ctl;
static GasChannel* methane;
#if H2S_TEST_MODE
static GasChannel* h2s;
#endif

static char line[MAX_LINE];
static size_t lineLen = 0;
static uint32_t sequence = 0;
static bool poseSeen = false;       // the gyro has produced at least one update
static uint32_t lastImuUs = 0;
static uint32_t nextPublishMs = 0, nextTelemetryMs = 0, nextLightMs = 0;
static uint32_t bootMs = 0, estopHeldSinceMs = 0, nextImuRetryMs = 0;

static Rgb shownColor = {false, false, false};

static void showColor(Rgb c) {
  if (c == shownColor) return;
  shownColor = c;
  digitalWrite(PIN_LED_R, c.r);
  digitalWrite(PIN_LED_G, c.g);
  digitalWrite(PIN_LED_B, c.b);
}

static void unlink() {
  linked = false;
  ctl->clientDropped();
}

static void link() {
  unlink();  // a new app connection replaces the old one
  linked = true;
  sequence = 0;
  methane->rearm();
#if H2S_TEST_MODE
  h2s->rearm();
#endif
}

// Never waits: a packet that does not fit in the transmit buffer is dropped.
static void send(const char* packet, size_t n) {
  if (!linked || n == 0 || (size_t)Serial.availableForWrite() < n + 1) return;
  Serial.write((const uint8_t*)packet, n);
  Serial.write('\n');
  sequence++;
}

static void handleLine(const char* text) {
  if (!*text) return;
  // The bridge only forwards app lines that start with '{', so the app cannot send these.
  if (!strcmp(text, "LINK_UP")) { link(); return; }
  if (!strcmp(text, "LINK_DOWN")) { unlink(); return; }
  if (!strcmp(text, "CLEAR_ESTOP")) {
    motors->clearEstop();
    Serial.println("ESTOP latch cleared (serial)");
    return;
  }
  Command command;
  const char* error = parseCommand(text, &command);
  if (error) {
    Serial.printf("REJECTED command (%s): %.120s\n", error, text);
    return;
  }
  LandmarkEvent event = ctl->handle(command, millis());
  if (event.applied) {
    char buf[PACKET_CAP];
    size_t n = landmarkPacket(buf, sizeof buf, sequence, millis() - bootMs, event.id,
                              event.x_m, event.y_m, event.correction_m);
    send(buf, n);
  }
}

static void serviceSerial() {
  static bool overflow = false;
  while (Serial.available()) {
    int c = Serial.read();
    if (c < 0) break;
    if (c == '\n') {
      line[lineLen] = '\0';
      lineLen = 0;
      if (!overflow) handleLine(line);
      overflow = false;
    } else if (c != '\r') {
      if (lineLen < MAX_LINE - 1) line[lineLen++] = (char)c;
      else overflow = true;  // discard the whole over-long line
    }
  }
}

// Local ESTOP clear on the board itself: hold BOOT for 3 s. (The Pi can also send
// CLEAR_ESTOP.) Never reachable from the app.
static void serviceButton(uint32_t now) {
  if (digitalRead(PIN_CLEAR_ESTOP) == LOW) {
    if (!estopHeldSinceMs) estopHeldSinceMs = now ? now : 1;
    if (now - estopHeldSinceMs >= CLEAR_ESTOP_HOLD_MS && motors->latched()) {
      motors->clearEstop();
      Serial.println("ESTOP latch cleared (BOOT button)");
    }
  } else {
    estopHeldSinceMs = 0;
  }
}

// Gyro and dead reckoning run at the gyro poll rate; packets go out at UPDATE_HZ.
static void servicePose() {
  uint32_t now_us = micros();
  if (now_us - lastImuUs < 10000) return;  // 100 Hz
  double dt = (now_us - lastImuUs) * 1e-6;
  lastImuUs = now_us;
  imu.poll();
  if (!imu.fresh()) return;  // no position is sent: the app shows POSITION STALE
  loc->update(dt, motors->left(), motors->right(), imu.yawDeg());
  poseSeen = true;
}

static void publishPose(uint32_t now) {
  if (now < nextPublishMs) return;
  nextPublishMs += 1000 / UPDATE_HZ;
  if (now > nextPublishMs + 1000) nextPublishMs = now;  // do not burst after a stall
  if (!poseSeen || !imu.fresh()) return;
  char buf[PACKET_CAP];
  send(buf, statePacket(buf, sizeof buf, sequence, now - bootMs, loc->pose()));
}

static double mq4Volts() {
  uint32_t total = 0;
  for (int i = 0; i < 16; i++) total += analogReadMilliVolts(PIN_MQ4);
  return (total / 16.0) / 1000.0 / MQ4_DIVIDER_RATIO;
}

static void addGas(JsonObject t, const GasConfig& cfg, const GasReading& r) {
  String key = cfg.name;
  t[key + "_v"] = round_to(r.volts, 1e4);
  if (cfg.simulated) t[key + "_simulated"] = true;
  if (r.preheat_remaining_s > 0) t[key + "_preheat_remaining_s"] = r.preheat_remaining_s;
  if (r.has_baseline) t[key + "_baseline_v"] = round_to(r.baseline_v, 1e4);
  if (r.has_ppm) t[key + "_ppm"] = round_to(r.ppm, 10);
}

static void publishTelemetry(uint32_t now) {
  if (now < nextTelemetryMs) return;
  nextTelemetryMs += TELEMETRY_PERIOD_MS;
  if (now > nextTelemetryMs + 5000) nextTelemetryMs = now;
  double elapsed = (now - bootMs) / 1000.0;

  // The gas read happens whether or not an app is connected, so the baseline and
  // the alert light keep working.
  GasReading m = methane->read(elapsed, mq4Volts());
  GasReading h = {};
#if H2S_TEST_MODE
  h = h2s->read(elapsed, interpolate(H2S_CURVE, sizeof H2S_CURVE / sizeof H2S_CURVE[0],
                                     fmod(elapsed, H2S_CURVE[sizeof H2S_CURVE / sizeof H2S_CURVE[0] - 1].t + 1)));
#endif
  if (!linked) return;

  JsonDocument doc;
  JsonObject t = telemetryStart(doc, sequence, now - bootMs);
  addGas(t, METHANE, m);
#if H2S_TEST_MODE
  addGas(t, H2S_TEST, h);
#endif
  t["estop_latched"] = motors->latched();
  t["led_on"] = ctl->headlamp;
  t["motor1_on"] = motors->single(0);
  t["motor2_on"] = motors->single(1);
  t["drill_on"] = drill->running();
  if (drill->simulated()) t["drill_simulated"] = true;
  t["imu_ok"] = imu.fresh();
  if (imu.fresh()) {
    t["imu_ax_g"] = round_to(imu.accelX(), 1e3);
    t["imu_ay_g"] = round_to(imu.accelY(), 1e3);
    t["imu_az_g"] = round_to(imu.accelZ(), 1e3);
    t["imu_gx_dps"] = round_to(imu.gyroX(), 1e2);
    t["imu_gy_dps"] = round_to(imu.gyroY(), 1e2);
    t["imu_gz_dps"] = round_to(imu.gyroZ(), 1e2);
    t["imu_pitch_deg"] = round_to(imu.pitchDeg(), 1e1);
    t["imu_roll_deg"] = round_to(imu.rollDeg(), 1e1);
    t["imu_yaw_deg"] = round_to(imu.yawDeg(), 1e1);
    t["imu_temp_c"] = round_to(imu.tempC(), 1e1);
  }
  char buf[PACKET_CAP];
  send(buf, finish(doc, buf, sizeof buf));

  const Pose& p = loc->pose();
  char hz[PACKET_CAP];
  if (m.newly_tripped)
    send(hz, hazardPacket(hz, sizeof hz, sequence, now - bootMs, METHANE.hazard_class, 1.0, p.x_m, p.y_m, METHANE.simulated));
  if (h.newly_tripped)
    send(hz, hazardPacket(hz, sizeof hz, sequence, now - bootMs, H2S_TEST.hazard_class, 1.0, p.x_m, p.y_m, true));
}

static void updateLight(uint32_t now) {
  if (now < nextLightMs) return;
  nextLightMs = now + 100;
  bool gas = methane->tripped();
#if H2S_TEST_MODE
  gas = gas || h2s->tripped();
#endif
  showColor(statusColor(motors->latched(), gas, !motors->idle(), ctl->headlamp));
}

static void startWatchdog() {
  esp_task_wdt_config_t cfg = {.timeout_ms = 3000, .idle_core_mask = 0, .trigger_panic = true};
  if (esp_task_wdt_reconfigure(&cfg) != ESP_OK) esp_task_wdt_init(&cfg);
  esp_task_wdt_add(NULL);
}

void setup() {
  // Motor pins first: everything off before anything can go wrong.
  motorHal.begin();
  Serial.setRxBufferSize(2048);
  Serial.setTxBufferSize(4096);
  Serial.begin(115200);
  pinMode(PIN_LED_R, OUTPUT); pinMode(PIN_LED_G, OUTPUT); pinMode(PIN_LED_B, OUTPUT);
  pinMode(PIN_CLEAR_ESTOP, INPUT_PULLUP);
  showColor({true, true, false});  // yellow: starting, keep the robot still

  bool latched = motorHal.storedLatch();
  motors = new MotorSafety(motorHal, latched, WATCHDOG_MS, DRIVE_SPEED, TURN_SPEED, SINGLE_MOTOR_SPEED);
  drillHal.begin();
  drill = new Drill(drillHal, WATCHDOG_MS, DrillOutput::simulated());
  loc = new DeadReckoning(MAX_SPEED_M_S);
  landmarks = new LandmarkSequence(LANDMARKS, sizeof LANDMARKS / sizeof LANDMARKS[0]);
  ctl = new Controller(*motors, *drill, *loc, *landmarks);
  methane = new GasChannel(METHANE);
#if H2S_TEST_MODE
  h2s = new GasChannel(H2S_TEST);
  Serial.println("H2S TEST MODE: h2s values are synthetic");
#endif
  if (latched) Serial.println("ESTOP latch restored: hold BOOT for 3 s to clear it");

  analogReadResolution(12);
  analogSetPinAttenuation(PIN_MQ4, ADC_11db);

  if (!imu.begin()) Serial.println("MPU-6050 unavailable: no position until it answers (retrying)");
  bootMs = millis();
  lastImuUs = micros();
  nextPublishMs = nextTelemetryMs = millis() + 100;
  nextImuRetryMs = millis() + 5000;
  showColor({false, false, false});
  startWatchdog();
  Serial.println();
  Serial.println("READY");
}

void loop() {
  esp_task_wdt_reset();
  uint32_t now = millis();
  motors->tick(now);
  drill->tick(now);
  serviceSerial();
  serviceButton(now);
  if (imu.ready()) {
    servicePose();
  } else if (now >= nextImuRetryMs && motors->idle()) {
    nextImuRetryMs = now + 5000;  // robot is still: try again every 5 s
    if (imu.begin()) Serial.println("MPU-6050 found");
    lastImuUs = micros();
  }
  publishPose(now);
  publishTelemetry(now);
  updateLight(now);
  delay(1);
}
