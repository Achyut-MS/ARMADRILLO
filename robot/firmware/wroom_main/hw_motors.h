// DRV8833 motor outputs (PWM on the IN pins) and the persisted ESTOP latch.
#pragma once
#include <Arduino.h>
#include <Preferences.h>
#include "config.h"
#include "motor_safety.h"

namespace armadrillo {

class Drv8833Motors : public MotorHal {
 public:
  // Call first in setup(): drives every input low. The DRV8833's own pull-downs cover the
  // time before this runs.
  void begin() {
    for (const MotorPins& m : kAll) {
      pinMode(m.a, OUTPUT); digitalWrite(m.a, LOW);
      pinMode(m.b, OUTPUT); digitalWrite(m.b, LOW);
      ledcAttach(m.a, PWM_HZ, PWM_BITS);
      ledcAttach(m.b, PWM_HZ, PWM_BITS);
      ledcWrite(m.a, 0);
      ledcWrite(m.b, 0);
    }
    prefs_.begin("armadrillo", false);
  }

  bool storedLatch() { return prefs_.getBool("estop", false); }

  void write(float left, float right) override {
    set(LEFT_MOTORS[0], left); set(LEFT_MOTORS[1], left);
    if (LEFT_MOTORS_ONLY) return;
    set(RIGHT_MOTORS[0], right); set(RIGHT_MOTORS[1], right);
  }

  void writeSingle(int motor, float speed) override { set(LEFT_MOTORS[motor], speed); }

  void off() override {
    for (const MotorPins& m : kAll) { ledcWrite(m.a, 0); ledcWrite(m.b, 0); }
  }

  void persistLatch(bool latched) override { prefs_.putBool("estop", latched); }

 private:
  static constexpr MotorPins kAll[4] = {LEFT_MOTORS[0], LEFT_MOTORS[1], RIGHT_MOTORS[0], RIGHT_MOTORS[1]};

  static void set(const MotorPins& m, float speed) {
    if (m.invert) speed = -speed;
    uint32_t duty = (uint32_t)(fabsf(speed) * ((1u << PWM_BITS) - 1));
    if (speed >= 0) { ledcWrite(m.b, 0); ledcWrite(m.a, duty); }
    else            { ledcWrite(m.a, 0); ledcWrite(m.b, duty); }
  }

  Preferences prefs_;
};

// Simulated until DRILL_IN1/DRILL_IN2 are set: tracks the state, drives nothing.
class DrillOutput : public DrillHal {
 public:
  static constexpr bool simulated() { return DRILL_IN1 < 0 || DRILL_IN2 < 0; }
  void begin() {
    if (simulated()) return;
    pinMode(DRILL_IN1, OUTPUT); pinMode(DRILL_IN2, OUTPUT);
    off();
  }
  void on() override { if (!simulated()) { digitalWrite(DRILL_IN2, LOW); digitalWrite(DRILL_IN1, HIGH); } }
  void off() override { if (!simulated()) { digitalWrite(DRILL_IN1, LOW); digitalWrite(DRILL_IN2, LOW); } }
};

}  // namespace armadrillo
