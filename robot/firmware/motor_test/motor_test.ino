// Spins one motor at a time at full power. Nothing moves until BOOT is pressed.
// Wheels off the ground, hand on the kill switch. Pins: wroom_main/config.h.
// Flash wroom_main again afterwards.
struct Motor { const char* name; int in1, in2; };
const Motor MOTORS[] = {
  {"LEFT FRONT  (driver 1, OUT1/OUT2)", 25, 26},
  {"LEFT REAR   (driver 1, OUT3/OUT4)", 27, 33},
  {"RIGHT FRONT (driver 2, OUT1/OUT2)", 32, 23},
  {"RIGHT REAR  (driver 2, OUT3/OUT4)", 19, 18},
};

void spin(const Motor& m, int pin, const char* direction) {
  Serial.printf("%s %s\n", m.name, direction);
  digitalWrite(pin, HIGH);
  delay(2000);
  digitalWrite(pin, LOW);
  delay(1000);
}

void setup() {
  for (const Motor& m : MOTORS) {
    pinMode(m.in1, OUTPUT); digitalWrite(m.in1, LOW);
    pinMode(m.in2, OUTPUT); digitalWrite(m.in2, LOW);
  }
  pinMode(0, INPUT_PULLUP);
  Serial.begin(115200);
  Serial.println("\nPress BOOT to start the motor test.");
}

void loop() {
  if (digitalRead(0) == HIGH) return;
  delay(1000);
  for (const Motor& m : MOTORS) {
    spin(m, m.in1, "forward");
    spin(m, m.in2, "reverse");
  }
  Serial.println("Done. Press BOOT to run again.");
}
