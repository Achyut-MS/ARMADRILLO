// Motor safety logic shared by every driver. NOT a safety-rated stop: a physical
// kill switch on motor power is required. Port of robot/motors/base.py.
#pragma once
#include <cstdint>
#include <cstring>

namespace armadrillo {

class MotorHal {
 public:
  virtual ~MotorHal() {}
  virtual void write(float left, float right) = 0;  // -1..1
  virtual void writeSingle(int motor, float speed) = 0;  // 0 = left front, 1 = left rear
  virtual void off() = 0;
  virtual void persistLatch(bool latched) = 0;
};

class MotorSafety {
 public:
  MotorSafety(MotorHal& hal, bool latched, uint32_t watchdog_ms, float drive_speed, float turn_speed,
              float single_speed = 1.0f)
      : hal_(hal), latched_(latched), watchdog_ms_(watchdog_ms),
        drive_(drive_speed), turn_(turn_speed), single_speed_(single_speed) {
    hal_.off();
  }

  float left() const { return left_; }
  float right() const { return right_; }
  bool idle() const { return left_ == 0.0f && right_ == 0.0f && !single_[0] && !single_[1]; }
  bool single(int motor) const { return single_[motor]; }
  bool latched() const { return latched_; }

  // Returns false for an unknown name.
  bool drive(const char* name, uint32_t now_ms) {
    float l, r;
    if (!std::strcmp(name, "FORWARD")) { l = drive_; r = drive_; }
    else if (!std::strcmp(name, "REVERSE")) { l = -drive_; r = -drive_; }
    else if (!std::strcmp(name, "LEFT")) { l = -turn_; r = turn_; }
    else if (!std::strcmp(name, "RIGHT")) { l = turn_; r = -turn_; }
    else return false;
    if (latched_) return true;  // ignored while ESTOP is latched
    last_drive_ms_ = now_ms;
    single_[0] = single_[1] = false;  // driving replaces the single-motor test
    hal_.write(l, r);
    left_ = l;
    right_ = r;
    return true;
  }

  // Bench test: one motor on its own. Off unless `on` keeps arriving (same watchdog).
  void setSingle(int motor, bool on, uint32_t now_ms) {
    if (on && latched_) return;
    if (on) {
      if (left_ != 0.0f || right_ != 0.0f) {  // leave normal driving first
        left_ = right_ = 0.0f;
        hal_.off();
      }
      last_single_ms_[motor] = now_ms;
    } else if (!single_[motor]) {
      return;
    }
    single_[motor] = on;
    hal_.writeSingle(motor, on ? single_speed_ : 0.0f);
  }

  void stop() {
    left_ = right_ = 0.0f;
    single_[0] = single_[1] = false;
    hal_.off();
  }

  void estop() {
    bool newly = !latched_;
    latched_ = true;
    stop();
    if (newly) hal_.persistLatch(true);
  }

  // Local clear path only (BOOT button or USB serial). Never call from a network command.
  void clearEstop() {
    stop();
    if (latched_) hal_.persistLatch(false);
    latched_ = false;
  }

  // Call often. Stops the motors if no drive command arrived within the window.
  void tick(uint32_t now_ms) {
    if ((left_ != 0.0f || right_ != 0.0f) && now_ms - last_drive_ms_ >= watchdog_ms_) stop();
    for (int m = 0; m < 2; m++) {
      if (single_[m] && now_ms - last_single_ms_[m] >= watchdog_ms_) setSingle(m, false, now_ms);
    }
  }

 private:
  MotorHal& hal_;
  bool latched_;
  uint32_t watchdog_ms_;
  float drive_, turn_;
  float left_ = 0, right_ = 0;
  uint32_t last_drive_ms_ = 0;
  float single_speed_;
  bool single_[2] = {false, false};
  uint32_t last_single_ms_[2] = {0, 0};
};

// Hold-to-run drill. Off unless DRILL_ON keeps arriving. Port of robot/motors/drill.py.
class DrillHal {
 public:
  virtual ~DrillHal() {}
  virtual void on() = 0;
  virtual void off() = 0;
};

class Drill {
 public:
  Drill(DrillHal& hal, uint32_t watchdog_ms, bool simulated)
      : hal_(hal), watchdog_ms_(watchdog_ms), simulated_(simulated) { hal_.off(); }

  bool running() const { return running_; }
  bool simulated() const { return simulated_; }

  void on(uint32_t now_ms) {
    last_on_ms_ = now_ms;
    hal_.on();
    running_ = true;
  }
  void off() {
    running_ = false;
    hal_.off();
  }
  void tick(uint32_t now_ms) {
    if (running_ && now_ms - last_on_ms_ >= watchdog_ms_) off();
  }

 private:
  DrillHal& hal_;
  uint32_t watchdog_ms_;
  bool simulated_;
  bool running_ = false;
  uint32_t last_on_ms_ = 0;
};

}  // namespace armadrillo
