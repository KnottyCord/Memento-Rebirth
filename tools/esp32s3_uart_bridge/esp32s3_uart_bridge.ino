// USB <-> UART bridge for the Memento frame's DEBUG port, on any ESP32-S3 board.
// 3.3 V logic on both sides, so no level shifting needed.
//
// Wiring (3 wires, never connect a power pin to the frame):
//   frame TX  -> GPIO39
//   frame RX  <- GPIO38
//   frame GND -- GND
//
// Arduino IDE: board "ESP32S3 Dev Module" (Espressif package). Use the board's UART/COM USB port,
// or set Tools > USB CDC On Boot > Enabled if you only use the native USB port.
// Terminal: 115200 8N1, flow control NONE (PuTTY defaults to XON/XOFF, which blocks everything).
// Avoid GPIO 0/3/45/46 (strapping), 19/20 (USB), 35-37 (octal PSRAM), 43/44 (UART0), 47/48 (RGB LED, VDD_SPI).

void setup() {
  Serial.begin(115200);                        // PC side
  Serial1.begin(115200, SERIAL_8N1, 39, 38);   // RX = GPIO39, TX = GPIO38
}

void loop() {
  while (Serial.available())  Serial1.write(Serial.read());
  while (Serial1.available()) Serial.write(Serial1.read());
}
