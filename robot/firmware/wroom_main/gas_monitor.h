// MQ-4 / MQ-136 conversion, preheat gating and threshold hazards. Port of the
// logic in robot/sensors/gas.py. Hazard confidence is a fixed configured value: a
// threshold trip is not an ML probability. No Arduino includes.
#pragma once
#include <cmath>

namespace armadrillo {

struct GasConfig {
  const char* name;          // telemetry key prefix, e.g. "methane"
  const char* hazard_class;  // "methane" or "H2S"
  double preheat_s;
  bool already_preheated;
  // Rise alert: sensor volts above the clean-air baseline (mean of the first
  // `baseline_samples` readings after preheat). 0 = off.
  double alert_rise_v;
  int baseline_samples;
  // ppm = a * (Rs/R0)^b. Needs all of these; threshold_ppm <= 0 means no hazard.
  bool has_ppm;
  double supply_v, load_ohm, r0_ohm, curve_a, curve_b, threshold_ppm;
  double rearm_fraction;
  bool simulated;
};

struct GasReading {
  double volts = 0;
  int preheat_remaining_s = 0;  // > 0: still warming up, nothing else is valid
  bool has_baseline = false;
  double baseline_v = 0;
  bool has_ppm = false;
  double ppm = 0;
  bool newly_tripped = false;   // publish a hazard packet
  bool tripped = false;
};

inline double sensorResistance(double volts, double supply_v, double load_ohm, bool* ok) {
  *ok = volts > 0.0 && volts < supply_v;
  return *ok ? load_ohm * (supply_v / volts - 1.0) : 0.0;
}

class GasChannel {
 public:
  explicit GasChannel(const GasConfig& cfg) : cfg_(cfg) {}

  bool tripped() const { return tripped_; }
  void rearm() { tripped_ = false; }  // a new client has not seen active hazards

  // elapsed_s: seconds since start. volts: sensor output volts (after the divider).
  GasReading read(double elapsed_s, double volts) {
    GasReading out;
    out.volts = volts;
    double remaining = cfg_.already_preheated ? 0.0 : cfg_.preheat_s - elapsed_s;
    if (remaining > 0) {
      out.preheat_remaining_s = (int)std::lround(remaining);
      if (out.preheat_remaining_s > 0) return out;
    }
    if (cfg_.alert_rise_v > 0) {
      if (count_ < cfg_.baseline_samples) {
        sum_ += volts;
        count_++;
        if (count_ < cfg_.baseline_samples) return out;
      }
      out.has_baseline = true;
      out.baseline_v = sum_ / count_;
      trip(volts - out.baseline_v, cfg_.alert_rise_v, out);
      out.tripped = tripped_;
      return out;
    }
    bool ok;
    double rs = sensorResistance(volts, cfg_.supply_v, cfg_.load_ohm, &ok);
    if (!ok || !cfg_.has_ppm) return out;
    out.has_ppm = true;
    out.ppm = cfg_.curve_a * std::pow(rs / cfg_.r0_ohm, cfg_.curve_b);
    if (cfg_.threshold_ppm > 0) trip(out.ppm, cfg_.threshold_ppm, out);
    out.tripped = tripped_;
    return out;
  }

 private:
  void trip(double level, double threshold, GasReading& out) {
    if (level >= threshold && !tripped_) {
      tripped_ = true;
      out.newly_tripped = true;
    } else if (level < threshold * cfg_.rearm_fraction) {
      tripped_ = false;
    }
  }

  GasConfig cfg_;
  bool tripped_ = false;
  double sum_ = 0;
  int count_ = 0;
};

// Piecewise-linear [seconds, volts] curve for the synthetic H2S demo.
struct CurvePoint { double t, v; };

inline double interpolate(const CurvePoint* curve, int n, double t) {
  if (t <= curve[0].t) return curve[0].v;
  for (int i = 1; i < n; i++) {
    if (t <= curve[i].t)
      return curve[i - 1].v + (curve[i].v - curve[i - 1].v) * (t - curve[i - 1].t) / (curve[i].t - curve[i - 1].t);
  }
  return curve[n - 1].v;
}

}  // namespace armadrillo
