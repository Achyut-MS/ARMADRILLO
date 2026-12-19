// MPU-6050 / MPU-6500 IMU driver: 6-axis accel/gyro, chip temp, pitch/roll from
// accelerometer, and yaw integrated from the Z gyro. Yaw is gyro-only and drifts;
// the robot must stand still while begin() calibrates the gyro biases.
#pragma once
#include <Arduino.h>
#include <Wire.h>
#include <cmath>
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
    who_ = 0;
    // 0x68 = MPU-6050, 0x70 = MPU-6500 (often sold as one; same accel/gyro burst layout).
    if (!readBytes(0x75, &who_, 1) || (who_ != 0x68 && who_ != 0x70)) {
      Serial.printf("MPU-6050 not found at 0x68 (WHO_AM_I read 0x%02X): check SDA/SCL, power and AD0\n", who_);
      return false;
    }
    // Wake, gyro +-250 deg/s (131 LSB/deg/s), accel +-2g (16384 LSB/g)
    if (!writeByte(0x6B, 0x00) || !writeByte(0x1B, 0x00) || !writeByte(0x1C, 0x00)) return false;
    delay(100);
    double sum_gx = 0, sum_gy = 0, sum_gz = 0;
    int good = 0;
    for (int i = 0; i < calibration_samples; i++) {
      Sample s;
      if (readSample(&s)) {
        sum_gx += s.gx;
        sum_gy += s.gy;
        sum_gz += s.gz;
        good++;
      }
      delay(5);
    }
    if (good < calibration_samples / 2) return false;
    bias_x_ = sum_gx / good;
    bias_y_ = sum_gy / good;
    bias_z_ = sum_gz / good;
    yaw_ = 0;
    pitch_deg_ = 0;
    roll_deg_ = 0;
    ax_ = ay_ = az_ = 0;
    gx_ = gy_ = gz_ = 0;
    temp_c_ = 0;
    last_us_ = micros();
    last_ok_ms_ = millis();
    ok_ = true;
    return true;
  }

  bool ready() const { return ok_; }

  // Call at 100 Hz or faster.
  void poll() {
    if (!ok_) return;
    Sample s;
    uint32_t now_us = micros();
    if (readSample(&s)) {
      double dt = (now_us - last_us_) * 1e-6;
      ax_ = s.ax;
      ay_ = s.ay;
      az_ = s.az;
      temp_c_ = s.temp_c;
      gx_ = s.gx - bias_x_;
      gy_ = s.gy - bias_y_;
      gz_ = s.gz - bias_z_;
      yaw_ += gz_ * dt * (IMU_INVERT ? -1.0 : 1.0);
      constexpr double kRadToDeg = 57.29577951308232;
      roll_deg_ = std::atan2(ay_, az_) * kRadToDeg;
      pitch_deg_ = std::atan2(-ax_, std::sqrt(ay_ * ay_ + az_ * az_)) * kRadToDeg;
      last_ok_ms_ = millis();
    }
    last_us_ = now_us;
  }

  // False if the IMU has not answered for half a second.
  bool fresh() const { return ok_ && millis() - last_ok_ms_ < 500; }

  double accelX() const { return ax_; }
  double accelY() const { return ay_; }
  double accelZ() const { return az_; }
  double gyroX() const { return gx_; }
  double gyroY() const { return gy_; }
  double gyroZ() const { return gz_; }
  double pitchDeg() const { return pitch_deg_; }
  double rollDeg() const { return roll_deg_; }
  // Degrees, counter-clockwise positive, zero at start-up. Unbounded.
  double yawDeg() const { return yaw_; }
  double tempC() const { return temp_c_; }

 private:
  struct Sample {
    double ax, ay, az;
    double temp_c;
    double gx, gy, gz;
  };

  static int16_t be16(const uint8_t* p) {
    return (int16_t)(((uint16_t)p[0] << 8) | p[1]);
  }

  bool readSample(Sample* out) {
    uint8_t raw[14];
    if (!readBytes(0x3B, raw, sizeof raw)) return false;
    out->ax = be16(&raw[0]) / 16384.0;
    out->ay = be16(&raw[2]) / 16384.0;
    out->az = be16(&raw[4]) / 16384.0;
    int16_t raw_t = be16(&raw[6]);
    out->temp_c = (who_ == 0x70) ? (raw_t / 333.87 + 21.0) : (raw_t / 340.0 + 36.53);
    out->gx = be16(&raw[8]) / 131.0;
    out->gy = be16(&raw[10]) / 131.0;
    out->gz = be16(&raw[12]) / 131.0;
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

  uint8_t who_ = 0;
  bool ok_ = false;
  double ax_ = 0, ay_ = 0, az_ = 0;
  double gx_ = 0, gy_ = 0, gz_ = 0;
  double temp_c_ = 0;
  double yaw_ = 0, pitch_deg_ = 0, roll_deg_ = 0;
  double bias_x_ = 0, bias_y_ = 0, bias_z_ = 0;
  uint32_t last_us_ = 0, last_ok_ms_ = 0;
};

}  // namespace armadrillo
