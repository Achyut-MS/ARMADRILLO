// Dead reckoning without encoders: distance comes from the motor commands, heading
// from the gyro. Port of Mapping/Localization/engine.py with the encoder input
// replaced by the simulated-robot model in robot/localization/simulated.py.
// No Arduino includes, so tests/ compiles it on a PC.
#pragma once
#include <cmath>
#include <cstdio>
#include <cstring>

namespace armadrillo {

struct Pose {
  double x_m = 0, y_m = 0;
  double heading_deg = 0;  // [0, 360), counter-clockwise positive
  double distance_m = 0;
  double drift_m = 0;
  char anchor[16] = "";    // empty = no landmark applied yet
};

inline double normalizeHeadingDeg(double deg) {
  double n = std::fmod(deg, 360.0);
  if (n < 0) n += 360.0;
  return n >= 360.0 ? 0.0 : n;
}

class DeadReckoning {
 public:
  // max_speed_m_s: speed at motor output 1.0. UNTUNED: measure it on the chassis.
  explicit DeadReckoning(double max_speed_m_s) : max_speed_(max_speed_m_s) {}

  const Pose& pose() const { return pose_; }

  // left/right: motor outputs in -1..1 over the last dt_s seconds.
  void update(double dt_s, double left, double right, double heading_deg) {
    pose_.heading_deg = normalizeHeadingDeg(heading_deg);
    if (!started_) {  // first sample only sets the heading, as in the engine
      started_ = true;
      return;
    }
    double left_m = left * max_speed_ * dt_s;
    double right_m = right * max_speed_ * dt_s;
    double centre = (left_m + right_m) / 2.0;
    double theta = pose_.heading_deg * M_PI / 180.0;
    pose_.x_m += centre * std::cos(theta);
    pose_.y_m += centre * std::sin(theta);
    pose_.distance_m += std::fabs(centre);
    pose_.drift_m += std::fabs(left_m - right_m) / 2.0;
  }

  // Moves the pose to a surveyed point. Returns the size of the jump in metres.
  double applyLandmark(const char* id, double x_m, double y_m) {
    double correction = std::hypot(pose_.x_m - x_m, pose_.y_m - y_m);
    pose_.x_m = x_m;
    pose_.y_m = y_m;
    pose_.drift_m = 0.0;
    std::snprintf(pose_.anchor, sizeof pose_.anchor, "%s", id);
    return correction;
  }

 private:
  double max_speed_;
  bool started_ = false;
  Pose pose_;
};

struct Landmark {
  const char* id;
  bool surveyed;
  double x_m, y_m;
};

// A bare LANDMARK_SET applies the next surveyed landmark in listed order; an id
// applies that one and moves the sequence to the one after it.
class LandmarkSequence {
 public:
  LandmarkSequence(const Landmark* list, int count) : list_(list), count_(count) {}

  const Landmark* select(const char* id) {
    if (id == nullptr || id[0] == '\0') {
      for (int i = next_; i < count_; i++) {
        if (list_[i].surveyed) {
          next_ = i + 1;
          return &list_[i];
        }
      }
      return nullptr;
    }
    for (int i = 0; i < count_; i++) {
      if (list_[i].surveyed && std::strcmp(list_[i].id, id) == 0) {
        next_ = i + 1;
        return &list_[i];
      }
    }
    return nullptr;
  }

 private:
  const Landmark* list_;
  int count_;
  int next_ = 0;
};

}  // namespace armadrillo
