// Glyph S3 (ESP32-S3): send the MQ-4 reading to the Pi over USB.
//
// Wiring: MQ-4 AO -> 10K -> GPIO4 -> 10K -> GND. MQ-4 VCC to 5V, GND to GND.
// Never connect AO straight to a pin: it can reach 5 V.
//
// Arduino IDE: board "ESP32S3 Dev Module", set "USB CDC On Boot: Enabled".

const int MQ4_PIN = 4;

void setup() {
  Serial.begin(115200);
  analogReadResolution(12);
}

void loop() {
  uint32_t total = 0;
  for (int i = 0; i < 16; i++) {
    total += analogReadMilliVolts(MQ4_PIN);
    delay(2);
  }
  Serial.print("MQ4_MV ");
  Serial.println(total / 16);
  delay(200);
}
