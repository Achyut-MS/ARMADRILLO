// Command parsing and robot->app packet shapes (Mapping Split Rev 2 section 6),
// the same newline-delimited JSON the Pi gateway spoke (robot/gateway/protocol.py).
// `timestamp_ms` is milliseconds since boot: the app judges freshness by arrival
// time, and the ESP32 has no real-time clock.
#pragma once
#include <ArduinoJson.h>
#include <cmath>
#include <cstdint>
#include <cstring>
#include "dead_reckoning.h"

namespace armadrillo {

enum class Cmd { Forward, Reverse, Left, Right, Stop, Estop, DrillOn, DrillOff, LedOn, LedOff, LandmarkSet, Motor1On, Motor1Off, Motor2On, Motor2Off };

struct Command {
  Cmd type;
  char landmark_id[16] = "";  // LANDMARK_SET only; empty = next in order
};

// Returns nullptr on success, else the reason the line was rejected.
inline const char* parseCommand(const char* line, Command* out) {
  JsonDocument doc;
  if (deserializeJson(doc, line)) return "not JSON";
  if (!doc.is<JsonObject>()) return "not a JSON object";
  const char* name = doc["command"].is<const char*>() ? doc["command"].as<const char*>() : nullptr;
  // Fail safe: a recognisable stop request is honoured whatever else is wrong.
  if (name && !std::strcmp(name, "STOP")) { out->type = Cmd::Stop; return nullptr; }
  if (name && !std::strcmp(name, "ESTOP")) { out->type = Cmd::Estop; return nullptr; }
  if (doc["v"] != 1 || !(doc["type"] == "command")) return "expected v=1 and type=command";
  struct { const char* name; Cmd type; } table[] = {
      {"FORWARD", Cmd::Forward}, {"REVERSE", Cmd::Reverse}, {"LEFT", Cmd::Left},
      {"RIGHT", Cmd::Right}, {"DRILL_ON", Cmd::DrillOn}, {"DRILL_OFF", Cmd::DrillOff},
      {"LED_ON", Cmd::LedOn}, {"LED_OFF", Cmd::LedOff}, {"LANDMARK_SET", Cmd::LandmarkSet},
      {"MOTOR1_ON", Cmd::Motor1On}, {"MOTOR1_OFF", Cmd::Motor1Off},
      {"MOTOR2_ON", Cmd::Motor2On}, {"MOTOR2_OFF", Cmd::Motor2Off}};
  bool found = false;
  for (auto& row : table) {
    if (name && !std::strcmp(name, row.name)) { out->type = row.type; found = true; break; }
  }
  if (!found) return "unknown command";
  out->landmark_id[0] = '\0';
  JsonVariantConst id = doc["landmark_id"];
  if (!id.isNull()) {
    if (out->type != Cmd::LandmarkSet) return "landmark_id is only allowed on LANDMARK_SET";
    if (!id.is<const char*>()) return "landmark_id must be a string";
    std::snprintf(out->landmark_id, sizeof out->landmark_id, "%s", id.as<const char*>());
  }
  return nullptr;
}

inline double round_to(double value, double scale) { return std::round(value * scale) / scale; }

// Each builder writes one JSON line (no newline) and returns its length, or 0 if it did not fit.
inline size_t finish(JsonDocument& doc, char* buf, size_t cap) {
  size_t n = serializeJson(doc, buf, cap);
  return n < cap ? n : 0;
}

inline void header(JsonDocument& doc, const char* type, uint32_t seq, uint32_t ts) {
  doc["v"] = 1;
  doc["type"] = type;
  doc["sequence"] = seq;
  doc["timestamp_ms"] = ts;
}

inline size_t statePacket(char* buf, size_t cap, uint32_t seq, uint32_t ts, const Pose& p) {
  JsonDocument doc;
  header(doc, "state", seq, ts);
  doc["position"]["x_m"] = round_to(p.x_m, 1e4);
  doc["position"]["y_m"] = round_to(p.y_m, 1e4);
  double heading = round_to(p.heading_deg, 1e3);
  doc["heading_deg"] = heading >= 360.0 ? 0.0 : heading;  // schema: below 360
  doc["distance_m"] = round_to(p.distance_m, 1e4);
  if (p.anchor[0]) doc["anchor_id"] = p.anchor; else doc["anchor_id"] = nullptr;
  doc["drift_since_anchor_m"] = round_to(p.drift_m, 1e4);
  return finish(doc, buf, cap);
}

inline size_t landmarkPacket(char* buf, size_t cap, uint32_t seq, uint32_t ts, const char* id,
                             double x_m, double y_m, double correction_m) {
  JsonDocument doc;
  header(doc, "event", seq, ts);
  JsonObject e = doc["event"].to<JsonObject>();
  e["name"] = "landmark_applied";
  e["id"] = id;
  e["x_m"] = round_to(x_m, 1e4);
  e["y_m"] = round_to(y_m, 1e4);
  e["correction_m"] = round_to(correction_m, 1e4);
  return finish(doc, buf, cap);
}

inline size_t hazardPacket(char* buf, size_t cap, uint32_t seq, uint32_t ts, const char* hazard_class,
                           double confidence, double x_m, double y_m, bool simulated) {
  JsonDocument doc;
  header(doc, "hazard", seq, ts);
  JsonObject h = doc["hazard"].to<JsonObject>();
  h["class"] = hazard_class;
  h["confidence"] = confidence;
  h["x_m"] = round_to(x_m, 1e4);
  h["y_m"] = round_to(y_m, 1e4);
  if (simulated) h["simulated"] = true;
  return finish(doc, buf, cap);
}

// Fill the returned object, then call finish().
inline JsonObject telemetryStart(JsonDocument& doc, uint32_t seq, uint32_t ts) {
  header(doc, "telemetry", seq, ts);
  return doc["telemetry"].to<JsonObject>();
}

}  // namespace armadrillo
