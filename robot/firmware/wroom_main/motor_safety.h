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
  virtual void off() = 0;
  virtual void persistLatch(bool latched) = 0;
};

class MotorSafety {
 public:
  MotorSafety(MotorHal& hal, bool latched, uint32_t watchdog_ms, float drive_speed, float turn_speed)
      : hal_(hal), latched_(latched), watchdog_ms_(watchdog_ms),
        drive_(drive_speed), turn_(turn_speed) {
    hal_.off();
  }

  float left() const { return left_; }
  float right() const { return right_; }
  bool idle() const { return left_ == 0.0f && right_ == 0.0f; }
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
    hal_.write(l, r);
    left_ = l;
    right_ = r;
    return true;
  }

  void stop() {
    left_ = right_ = 0.0f;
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
    if (!idle() && now_ms - last_drive_ms_ >= watchdog_ms_) stop();
  }

 private:
  MotorHal& hal_;
  bool latched_;
  uint32_t watchdog_ms_;
  float drive_, turn_;
  float left_ = 0, right_ = 0;
  uint32_t last_drive_ms_ = 0;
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
