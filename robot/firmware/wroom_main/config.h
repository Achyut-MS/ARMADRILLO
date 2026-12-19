// ARMADRILLO main controller (ESP32-WROOM-32) configuration.
// Pins match docs/hardware/CONNECTIONS.md: change both together.
#pragma once
#include <cstdint>
#include "dead_reckoning.h"
#include "gas_monitor.h"

// ---- Motors (2 x DRV8833, two inputs per motor) ------------------------------
// {IN a, IN b}. Forward drives the first input with PWM. `invert` swaps them.
struct MotorPins { int a, b; bool invert; };
constexpr MotorPins LEFT_MOTORS[2]  = {{25, 26, false}, {27, 33, false}};  // #1: front, rear
constexpr MotorPins RIGHT_MOTORS[2] = {{32, 23, false}, {19, 18, false}};  // #2: front, rear
constexpr uint32_t PWM_HZ = 20000;
constexpr uint8_t PWM_BITS = 10;
constexpr uint32_t WATCHDOG_MS = 250;   // motors stop this long after the last drive command
constexpr float DRIVE_SPEED = 0.4f;     // PWM duty 0..1; keep low on the 2 A supply
constexpr float TURN_SPEED = 0.4f;
// Two-motor bench test: only the left front and left rear motors are driven.
// Set false to drive all four again.
constexpr bool LEFT_MOTORS_ONLY = true;
constexpr float SINGLE_MOTOR_SPEED = 1.0f;  // the app's Motor 1 / Motor 2 buttons

// ---- Sensors -----------------------------------------------------------------
constexpr int PIN_SDA = 21, PIN_SCL = 22;   // MPU-6050
constexpr bool IMU_INVERT = false;          // true if the module is mounted upside down
constexpr int PIN_MQ4 = 34;                 // ADC1, through the 10K/10K divider
constexpr double MQ4_DIVIDER_RATIO = 0.5;   // ADC volts / sensor volts

// ---- Status light and local controls ------------------------------------------
constexpr int PIN_LED_R = 4, PIN_LED_G = 16, PIN_LED_B = 17;  // common-ground RGB module
constexpr int PIN_CLEAR_ESTOP = 0;          // BOOT button: hold 3 s to clear a latched ESTOP
constexpr uint32_t CLEAR_ESTOP_HOLD_MS = 3000;

// ---- Drill ---------------------------------------------------------------------
// No driver or pins decided yet: simulated (state is tracked and reported, nothing is driven).
constexpr int DRILL_IN1 = -1, DRILL_IN2 = -1;

// ---- Localisation ----------------------------------------------------------------
constexpr int UPDATE_HZ = 10;               // pose update and publish rate
constexpr int TELEMETRY_PERIOD_MS = 1000;
// Distance has no encoders: it is estimated from the commands as
// speed = output * MAX_SPEED_M_S. UNTUNED: drive a measured metre and fix this.
constexpr double MAX_SPEED_M_S = 0.25;

// Surveyed landmarks (metres, map frame: origin = start pose, +X = first travel, +Y = left).
// LIST THEM IN THE ORDER THE ROBOT REACHES THEM: the app's button applies the next one.
// surveyed = false: not measured yet, skipped. Mirrors robot/config/landmarks.json.
constexpr armadrillo::Landmark LANDMARKS[] = {
    {"LM-01", false, 0, 0},
    {"LM-02", false, 0, 0},
    {"LM-03", false, 0, 0},
    {"MH-01", false, 0, 0},
    {"MH-02", false, 0, 0},
};

// ---- Gas ----------------------------------------------------------------------------
// Readings are uncertified estimates and must not decide that a space is safe.
// Methane: after the preheat the first 10 readings become the clean-air baseline, so
// start in clean air. A rise of alert_rise_v raises a hazard. 0.3 V is UNTUNED.
constexpr armadrillo::GasConfig METHANE = {
    "methane", "methane",
    /*preheat_s*/ 1200, /*already_preheated*/ false,
    /*alert_rise_v*/ 0.3, /*baseline_samples*/ 10,
    /*has_ppm*/ false, 5.0, 0, 0, 0, 0, 0,
    /*rearm_fraction*/ 0.8, /*simulated*/ false};

// Synthetic H2S for the demo (never real gas). The curve is a made-up placeholder,
// NOT from the MQ-136 datasheet. Set to 1 for a simulated H2S hazard after about 30 s.
#define H2S_TEST_MODE 0
constexpr armadrillo::GasConfig H2S_TEST = {
    "h2s", "H2S", 0, true, 0, 10,
    /*has_ppm*/ true, /*supply*/ 5.0, /*load*/ 20000, /*r0*/ 20000, /*a*/ 10.0, /*b*/ -1.5,
    /*threshold_ppm*/ 10.0, 0.8, /*simulated*/ true};
constexpr armadrillo::CurvePoint H2S_CURVE[] = {{0, 0.4}, {20, 0.4}, {35, 3.5}, {50, 3.5}, {65, 0.4}};
