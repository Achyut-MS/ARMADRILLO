// ARMADRILLO UNO sketch: runs the four belt motors on the HW-130 shield and
// reads the MQ-4. The Raspberry Pi decides everything; this only obeys.
//
// Serial, 115200 baud, newline-terminated (see protocol.h):
//   Pi -> UNO   M <left> <right>  /  S
//   UNO -> Pi   READY  /  G <0..1023>   (MQ-4 on A0, about 10 per second)
//
// The motors stop by themselves 250 ms after the last command.
// No libraries needed: the shield's 74HC595 is driven directly.

#include "protocol.h"

using namespace armadrillo;

// HW-130 (L293D shield V1) pins
const uint8_t MOTORLATCH = 12;
const uint8_t MOTORCLK = 4;
const uint8_t MOTORENABLE = 7;
const uint8_t MOTORDATA = 8;

// Index 0..3 = M1..M4. M1 left front, M2 left rear, M3 right front, M4 right rear.
const uint8_t PWM_PIN[4] = {11, 3, 5, 6};
// Bit positions of each motor's direction pair in the shift register.
const uint8_t BIT_A[4] = {2, 1, 5, 0};
const uint8_t BIT_B[4] = {3, 4, 7, 6};

const uint8_t GAS_PIN = A0;
const uint32_t GAS_PERIOD_MS = 100;

uint8_t latchState = 0;
uint32_t lastCommand = 0;
uint32_t lastGas = 0;
bool moving = false;
LineBuffer lineBuffer;

void latchWrite() {
  digitalWrite(MOTORLATCH, LOW);
  shiftOut(MOTORDATA, MOTORCLK, MSBFIRST, latchState);
  digitalWrite(MOTORLATCH, HIGH);
}

void setMotor(uint8_t index, int speed) {
  latchState &= ~((1 << BIT_A[index]) | (1 << BIT_B[index]));
  if (speed > 0) {
    latchState |= (1 << BIT_A[index]);
  } else if (speed < 0) {
    latchState |= (1 << BIT_B[index]);
    speed = -speed;
  }
  latchWrite();
  analogWrite(PWM_PIN[index], speed);
}

void drive(int left, int right) {
  setMotor(0, left);
  setMotor(1, left);
  setMotor(2, right);
  setMotor(3, right);
  moving = (left != 0 || right != 0);
}

void stopMotors() {
  drive(0, 0);
}

void setup() {
  pinMode(MOTORLATCH, OUTPUT);
  pinMode(MOTORCLK, OUTPUT);
  pinMode(MOTORENABLE, OUTPUT);
  pinMode(MOTORDATA, OUTPUT);
  for (uint8_t i = 0; i < 4; i++) pinMode(PWM_PIN[i], OUTPUT);
  digitalWrite(MOTORENABLE, HIGH);  // outputs off until the registers are cleared
  latchState = 0;
  latchWrite();
  stopMotors();
  digitalWrite(MOTORENABLE, LOW);  // the shield enables its outputs with LOW
  Serial.begin(115200);
  Serial.println(F("READY"));
}

void loop() {
  const uint32_t now = millis();

  while (Serial.available() > 0) {
    if (!lineBuffer.push((char)Serial.read())) continue;
    const Command command = parseLine(lineBuffer.line());
    if (command.kind == DRIVE) {
      drive(command.left, command.right);
      lastCommand = now;
    } else if (command.kind == STOP) {
      stopMotors();
    } else if (command.kind == BAD) {
      stopMotors();  // anything unreadable is not trusted
      Serial.println(F("BAD"));
    }
  }

  if (moving && watchdogExpired(now, lastCommand)) {
    stopMotors();
  }

  if ((uint32_t)(now - lastGas) >= GAS_PERIOD_MS) {
    lastGas = now;
    Serial.print(F("G "));
    Serial.println(analogRead(GAS_PIN));
  }
}
