// Host tests for the hardware-free firmware logic. Run: ./run_tests.sh
#include <cstdio>
#include <cstdlib>
#include <string>
#include <vector>
#include "controller.h"
#include "gas_monitor.h"
#include "status_light.h"

using namespace armadrillo;

static int failures = 0;
#define CHECK(cond) do { if (!(cond)) { std::printf("FAIL %s:%d  %s\n", __FILE__, __LINE__, #cond); failures++; } } while (0)
#define NEAR(a, b, eps) CHECK(std::fabs((a) - (b)) <= (eps))

struct FakeMotors : MotorHal {
  float l = 0, r = 0; bool persisted = false; int persists = 0;
  void write(float a, float b) override { l = a; r = b; }
  void off() override { l = r = 0; one[0] = one[1] = 0; }
  float one[2] = {0, 0};
  void writeSingle(int m, float v) override { one[m] = v; }
  void persistLatch(bool v) override { persisted = v; persists++; }
};
struct FakeDrill : DrillHal {
  bool running = false;
  void on() override { running = true; }
  void off() override { running = false; }
};

static Command cmd(const char* line) {
  Command c{};
  const char* err = parseCommand(line, &c);
  if (err) std::printf("  parse error for %s: %s\n", line, err);
  CHECK(err == nullptr);
  return c;
}

static void testParse() {
  Command c{};
  CHECK(parseCommand("{\"v\":1,\"type\":\"command\",\"command\":\"FORWARD\"}", &c) == nullptr && c.type == Cmd::Forward);
  CHECK(parseCommand("{\"v\":1,\"type\":\"command\",\"command\":\"LED_ON\",\"sequence\":-1}", &c) == nullptr && c.type == Cmd::LedOn);
  // Stop requests are honoured even without v / type.
  CHECK(parseCommand("{\"command\":\"ESTOP\"}", &c) == nullptr && c.type == Cmd::Estop);
  CHECK(parseCommand("{\"command\":\"STOP\",\"v\":7}", &c) == nullptr && c.type == Cmd::Stop);
  CHECK(parseCommand("not json", &c) != nullptr);
  CHECK(parseCommand("[1]", &c) != nullptr);
  CHECK(parseCommand("{\"v\":1,\"type\":\"command\",\"command\":\"FLY\"}", &c) != nullptr);
  CHECK(parseCommand("{\"v\":2,\"type\":\"command\",\"command\":\"FORWARD\"}", &c) != nullptr);
  CHECK(parseCommand("{\"v\":1,\"type\":\"state\",\"command\":\"FORWARD\"}", &c) != nullptr);
  CHECK(parseCommand("{\"v\":1,\"type\":\"command\",\"command\":\"FORWARD\",\"landmark_id\":\"LM-01\"}", &c) != nullptr);
  CHECK(parseCommand("{\"v\":1,\"type\":\"command\",\"command\":\"LANDMARK_SET\",\"landmark_id\":5}", &c) != nullptr);
  CHECK(parseCommand("{\"v\":1,\"type\":\"command\",\"command\":\"LANDMARK_SET\",\"landmark_id\":\"MH-01\"}", &c) == nullptr);
  CHECK(std::string(c.landmark_id) == "MH-01");
  CHECK(parseCommand("{\"v\":1,\"type\":\"command\",\"command\":\"DEBRIS_ACTUATE\"}", &c) != nullptr);
}

static void testMotors() {
  FakeMotors hal;
  MotorSafety m(hal, false, 250, 0.4f, 0.3f);
  m.drive("FORWARD", 1000);
  CHECK(hal.l == 0.4f && hal.r == 0.4f);
  m.drive("LEFT", 1010);
  CHECK(hal.l == -0.3f && hal.r == 0.3f);
  m.drive("REVERSE", 1020);
  CHECK(hal.l == -0.4f && hal.r == -0.4f);
  m.tick(1100);
  CHECK(!m.idle());           // inside the watchdog window
  m.tick(1270);
  CHECK(m.idle() && hal.l == 0);  // watchdog stopped it
  m.drive("FORWARD", 2000);
  m.estop();
  CHECK(m.latched() && m.idle() && hal.persisted);
  m.drive("FORWARD", 2010);
  CHECK(m.idle());            // ignored while latched
  m.estop();
  CHECK(hal.persists == 1);   // only the first one persists
  m.stop();
  CHECK(m.latched());         // STOP does not clear it
  m.clearEstop();
  CHECK(!m.latched() && !hal.persisted);
  m.drive("FORWARD", 3000);
  CHECK(!m.idle());
  FakeMotors hal2;
  MotorSafety restored(hal2, true, 250, 0.4f, 0.4f);  // latch restored from storage
  restored.drive("FORWARD", 1);
  CHECK(restored.idle());
}

static void testSingleMotors() {
  FakeMotors hal;
  MotorSafety m(hal, false, 250, 0.4f, 0.4f, 1.0f);
  CHECK(parseCommand("{\"v\":1,\"type\":\"command\",\"command\":\"MOTOR2_ON\"}", new Command{}) == nullptr);
  m.setSingle(0, true, 1000);
  CHECK(hal.one[0] == 1.0f && hal.one[1] == 0 && !m.idle() && m.left() == 0);
  m.setSingle(1, true, 1100);
  CHECK(hal.one[0] == 1.0f && hal.one[1] == 1.0f);
  m.tick(1260);                                   // motor 1 expired, motor 2 still fresh
  CHECK(hal.one[0] == 0 && hal.one[1] == 1.0f);
  m.setSingle(1, false, 1270);
  CHECK(hal.one[1] == 0 && m.idle());
  m.drive("FORWARD", 2000);
  m.setSingle(0, true, 2010);                     // leaves normal driving
  CHECK(hal.l == 0 && hal.one[0] == 1.0f);
  m.drive("FORWARD", 2020);
  CHECK(!m.single(0) && hal.l == 0.4f);
  m.setSingle(0, true, 2030);
  m.estop();
  CHECK(m.idle() && hal.one[0] == 0);
  m.setSingle(0, true, 2040);
  CHECK(m.idle());                                // ignored while latched
}

static void testController() {
  FakeMotors mh; FakeDrill dh;
  MotorSafety motors(mh, false, 250, 0.4f, 0.4f);
  Drill drill(dh, 250, true);
  DeadReckoning loc(0.25);
  static const Landmark lms[] = {{"LM-01", true, 1, 0}, {"LM-02", false, 0, 0}, {"LM-03", true, 3, 0}, {"MH-01", true, 4, 1}};
  LandmarkSequence seq(lms, 4);
  Controller ctl(motors, drill, loc, seq);

  ctl.handle(cmd("{\"v\":1,\"type\":\"command\",\"command\":\"DRILL_ON\"}"), 100);
  CHECK(dh.running);                       // idle: allowed
  drill.tick(300);
  CHECK(dh.running);
  drill.tick(360);
  CHECK(!dh.running);                      // hold-to-run: no refresh, so it stops
  ctl.handle(cmd("{\"v\":1,\"type\":\"command\",\"command\":\"DRILL_ON\"}"), 400);
  ctl.handle(cmd("{\"v\":1,\"type\":\"command\",\"command\":\"FORWARD\"}"), 410);
  CHECK(!dh.running && !motors.idle());    // driving cuts the drill
  ctl.handle(cmd("{\"v\":1,\"type\":\"command\",\"command\":\"DRILL_ON\"}"), 420);
  CHECK(!dh.running);                      // not while driving
  ctl.handle(cmd("{\"v\":1,\"type\":\"command\",\"command\":\"LED_ON\"}"), 430);
  CHECK(ctl.headlamp);
  ctl.clientDropped();
  CHECK(!ctl.headlamp && motors.idle() && !dh.running);

  // Landmarks: bare presses go in listed order and skip the unsurveyed one.
  LandmarkEvent e = ctl.handle(cmd("{\"v\":1,\"type\":\"command\",\"command\":\"LANDMARK_SET\"}"), 500);
  CHECK(e.applied && std::string(e.id) == "LM-01");
  e = ctl.handle(cmd("{\"v\":1,\"type\":\"command\",\"command\":\"LANDMARK_SET\"}"), 510);
  CHECK(e.applied && std::string(e.id) == "LM-03");
  CHECK(std::string(loc.pose().anchor) == "LM-03");
  e = ctl.handle(cmd("{\"v\":1,\"type\":\"command\",\"command\":\"LANDMARK_SET\",\"landmark_id\":\"LM-02\"}"), 520);
  CHECK(!e.applied);                       // unsurveyed
  e = ctl.handle(cmd("{\"v\":1,\"type\":\"command\",\"command\":\"LANDMARK_SET\",\"landmark_id\":\"LM-01\"}"), 530);
  CHECK(e.applied);
  e = ctl.handle(cmd("{\"v\":1,\"type\":\"command\",\"command\":\"LANDMARK_SET\"}"), 540);
  CHECK(e.applied && std::string(e.id) == "LM-03");   // sequence moved after LM-01
  e = ctl.handle(cmd("{\"v\":1,\"type\":\"command\",\"command\":\"LANDMARK_SET\"}"), 550);
  CHECK(e.applied && std::string(e.id) == "MH-01");
  e = ctl.handle(cmd("{\"v\":1,\"type\":\"command\",\"command\":\"LANDMARK_SET\"}"), 560);
  CHECK(!e.applied);                       // list exhausted
}

static void testDeadReckoning() {
  DeadReckoning dr(0.25);
  dr.update(0.1, 1, 1, 0);                  // first sample: heading only
  CHECK(dr.pose().distance_m == 0);
  for (int i = 0; i < 40; i++) dr.update(0.1, 1, 1, 0);
  NEAR(dr.pose().x_m, 1.0, 1e-9);
  NEAR(dr.pose().distance_m, 1.0, 1e-9);
  for (int i = 0; i < 20; i++) dr.update(0.1, 1, 1, 90);
  NEAR(dr.pose().y_m, 0.5, 1e-9);
  NEAR(dr.pose().heading_deg, 90, 1e-9);
  for (int i = 0; i < 10; i++) dr.update(0.1, -1, -1, 90);   // reverse: distance still grows
  NEAR(dr.pose().y_m, 0.25, 1e-9);
  NEAR(dr.pose().distance_m, 1.75, 1e-9);
  double before = dr.pose().drift_m;
  dr.update(0.1, -1, 1, 90);                // turning on the spot adds drift, not distance
  NEAR(dr.pose().drift_m - before, 0.025, 1e-9);
  NEAR(dr.pose().distance_m, 1.75, 1e-9);
  double jump = dr.applyLandmark("LM-01", 2, 0.25);
  NEAR(jump, 1.0, 1e-9);
  CHECK(dr.pose().drift_m == 0 && std::string(dr.pose().anchor) == "LM-01");
  NEAR(normalizeHeadingDeg(-90), 270, 1e-9);
  NEAR(normalizeHeadingDeg(720.5), 0.5, 1e-9);
}

static GasConfig methane() {
  return {"methane", "methane", 1200, false, 0.3, 10, false, 5, 0, 0, 0, 0, 0, 0.8, false};
}

static void testGas() {
  GasChannel g(methane());
  GasReading r = g.read(10, 1.0);
  CHECK(r.preheat_remaining_s == 1190 && !r.has_baseline);
  for (int i = 0; i < 9; i++) { r = g.read(1300 + i, 1.0); CHECK(!r.has_baseline); }
  r = g.read(1310, 1.0);                    // 10th reading completes the baseline
  CHECK(r.has_baseline); NEAR(r.baseline_v, 1.0, 1e-9); CHECK(!r.newly_tripped);
  r = g.read(1311, 1.2); CHECK(!r.newly_tripped);
  r = g.read(1312, 1.31); CHECK(r.newly_tripped && r.tripped);
  r = g.read(1313, 1.5); CHECK(!r.newly_tripped && r.tripped);   // reported once
  r = g.read(1314, 1.27); CHECK(r.tripped);                      // 0.27 is still above 0.3 * 0.8
  r = g.read(1315, 1.2); CHECK(!r.tripped);                      // 0.2 is below it: rearmed
  g.read(1316, 1.4); g.rearm();
  r = g.read(1317, 1.4); CHECK(r.newly_tripped);                 // a new client hears it again

  GasConfig warm = methane(); warm.already_preheated = true;
  GasChannel w(warm);
  r = w.read(0, 1.0); CHECK(r.preheat_remaining_s == 0);

  // ppm path with the H2S demo numbers (robot/config/mvp.yaml h2s_test).
  GasConfig h2s = {"h2s", "H2S", 0, true, 0, 10, true, 5, 20000, 20000, 10.0, -1.5, 10.0, 0.8, true};
  GasChannel t(h2s);
  CurvePoint curve[] = {{0, 0.4}, {20, 0.4}, {35, 3.5}, {50, 3.5}, {65, 0.4}};
  r = t.read(0, interpolate(curve, 5, 10)); CHECK(r.has_ppm && !r.tripped);
  r = t.read(0, interpolate(curve, 5, 40)); CHECK(r.newly_tripped);
  NEAR(interpolate(curve, 5, 27.5), 1.95, 1e-9);
  r = t.read(0, 0.0); CHECK(!r.has_ppm);    // out of range: nothing
}

static void testPackets() {
  char buf[512];
  Pose p; p.x_m = 1.23456789; p.y_m = -0.5; p.heading_deg = 359.99999; p.distance_m = 2; p.drift_m = 0.01;
  size_t n = statePacket(buf, sizeof buf, 7, 12345, p);
  CHECK(n > 0);
  std::printf("  %s\n", buf);
  JsonDocument d; CHECK(!deserializeJson(d, buf));
  CHECK(d["type"] == "state" && d["sequence"] == 7 && d["v"] == 1);
  CHECK(d["anchor_id"].isNull());
  CHECK(d["heading_deg"].as<double>() < 360.0);   // rounding must not reach 360
  NEAR(d["position"]["x_m"].as<double>(), 1.2346, 1e-6);
  std::snprintf(p.anchor, sizeof p.anchor, "LM-02");
  statePacket(buf, sizeof buf, 8, 1, p);
  deserializeJson(d, buf); CHECK(d["anchor_id"] == "LM-02");

  n = landmarkPacket(buf, sizeof buf, 1, 2, "LM-01", 1, 2, 0.5);
  std::printf("  %s\n", buf);
  deserializeJson(d, buf);
  CHECK(d["type"] == "event" && d["event"]["name"] == "landmark_applied" && d["event"]["id"] == "LM-01");

  hazardPacket(buf, sizeof buf, 3, 4, "methane", 1.0, 0.5, 0.25, false);
  std::printf("  %s\n", buf);
  deserializeJson(d, buf);
  CHECK(d["type"] == "hazard" && d["hazard"]["class"] == "methane" && d["hazard"]["simulated"].isNull());
  hazardPacket(buf, sizeof buf, 3, 4, "H2S", 1.0, 0.5, 0.25, true);
  deserializeJson(d, buf); CHECK(d["hazard"]["simulated"] == true);

  JsonDocument t;
  JsonObject o = telemetryStart(t, 5, 6);
  o["methane_v"] = 1.0123; o["estop_latched"] = false;
  n = finish(t, buf, sizeof buf);
  std::printf("  %s\n", buf);
  CHECK(n > 0);
  char tiny[8];
  CHECK(statePacket(tiny, sizeof tiny, 0, 0, p) == 0);   // too small: reported, not truncated
}

static void testLight() {
  CHECK((statusColor(true, false, true, true) == Rgb{true, false, false}));
  CHECK((statusColor(false, true, false, false) == Rgb{true, false, false}));
  CHECK((statusColor(false, false, true, true) == Rgb{true, true, true}));
  CHECK((statusColor(false, false, true, false) == Rgb{false, false, true}));
  CHECK((statusColor(false, false, false, false) == Rgb{false, true, false}));
}

// `dr_trace`: prints a scripted run for tests/crosscheck.py.
static void trace() {
  DeadReckoning dr(0.25);
  struct Step { double l, r, h; };
  std::vector<Step> steps;
  for (int i = 0; i < 30; i++) steps.push_back({0.4, 0.4, 0});
  for (int i = 0; i < 20; i++) steps.push_back({-0.4, 0.4, i * 4.5});
  for (int i = 0; i < 30; i++) steps.push_back({0.4, 0.4, 90});
  for (int i = 0; i < 15; i++) steps.push_back({-0.4, -0.4, 90});
  for (int i = 0; i < 20; i++) steps.push_back({0.4, -0.4, 90 - i * 9.0});
  for (int i = 0; i < 30; i++) steps.push_back({0.4, 0.4, 270});
  dr.update(0.1, 0, 0, 0);
  for (auto& s : steps) {
    dr.update(0.1, s.l, s.r, s.h);
    const Pose& p = dr.pose();
    std::printf("%.6f %.6f %.6f %.6f %.6f\n", p.x_m, p.y_m, p.heading_deg, p.distance_m, p.drift_m);
  }
}

int main(int argc, char** argv) {
  if (argc > 1 && std::string(argv[1]) == "trace") { trace(); return 0; }
  testParse(); testMotors(); testSingleMotors(); testController(); testDeadReckoning(); testGas(); testPackets(); testLight();
  std::printf(failures ? "%d FAILED\n" : "all passed\n", failures);
  return failures ? 1 : 0;
}
