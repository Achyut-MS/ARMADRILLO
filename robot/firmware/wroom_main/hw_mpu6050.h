// MPU-6050 yaw from the Z gyro. The gyro only: heading drifts, and the robot must
// stand still while begin() calibrates. Port of Mpu6050 in robot/sensors/imu.py.
#pragma once
#include <Arduino.h>
#include <Wire.h>
#include "config.h"

namespace armadrillo {

class Mpu6050 {
 public:
  static constexpr uint8_t ADDRESS = 0x68;  // AD0 to GND

  // Returns false (and says why on Serial) if the chip does not answer.
  bool begin(int calibration_samples = 200) {
    ok_ = false;
    Wire.begin(PIN_SDA, PIN_SCL);
    Wire.setClock(400000);
    Wire.setTimeOut(10);
    uint8_t who = 0;
    // 0x68 = MPU-6050, 0x70 = MPU-6500 (often sold as one; same gyro registers and scale).
    if (!readBytes(0x75, &who, 1) || (who != 0x68 && who != 0x70)) {
      Serial.printf("MPU-6050 not found at 0x68 (WHO_AM_I read 0x%02X): check SDA/SCL, power and AD0\n", who);
      return false;
    }
    if (!writeByte(0x6B, 0x00) || !writeByte(0x1B, 0x00)) return false;  // wake, +-250 deg/s
    delay(100);
    double total = 0;
    int good = 0;
    for (int i = 0; i < calibration_samples; i++) {
      float rate;
      if (readRate(&rate)) { total += rate; good++; }
      delay(5);
    }
    if (good < calibration_samples / 2) return false;
    bias_ = total / good;
    yaw_ = 0;
    last_us_ = last_ok_ms_ = 0;
    last_us_ = micros();
    last_ok_ms_ = millis();
    ok_ = true;
    return true;
  }

  bool ready() const { return ok_; }

  // Call at 100 Hz or faster.
  void poll() {
    if (!ok_) return;
    float rate;
    uint32_t now_us = micros();
    if (readRate(&rate)) {
      yaw_ += ((double)rate - bias_) * (now_us - last_us_) * 1e-6 * (IMU_INVERT ? -1.0 : 1.0);
      last_ok_ms_ = millis();
    }
    last_us_ = now_us;
  }

  // False if the gyro has not answered for half a second.
  bool fresh() const { return ok_ && millis() - last_ok_ms_ < 500; }

  // Degrees, counter-clockwise positive, zero at start-up. Unbounded.
  double yawDeg() const { return yaw_; }

 private:
  bool readRate(float* out) {
    uint8_t raw[2];
    if (!readBytes(0x47, raw, 2)) return false;
    *out = (int16_t)((raw[0] << 8) | raw[1]) / 131.0f;
    return true;
  }
  bool readBytes(uint8_t reg, uint8_t* dst, size_t n) {
    Wire.beginTransmission(ADDRESS);
    Wire.write(reg);
    if (Wire.endTransmission(false) != 0) return false;
    if (Wire.requestFrom((int)ADDRESS, (int)n) != (int)n) return false;
    for (size_t i = 0; i < n; i++) dst[i] = Wire.read();
    return true;
  }
  bool writeByte(uint8_t reg, uint8_t value) {
    Wire.beginTransmission(ADDRESS);
    Wire.write(reg);
    Wire.write(value);
    return Wire.endTransmission() == 0;
  }

  bool ok_ = false;
  double yaw_ = 0, bias_ = 0;
  uint32_t last_us_ = 0, last_ok_ms_ = 0;
};

}  // namespace armadrillo
