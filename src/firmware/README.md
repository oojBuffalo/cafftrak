# CaffTrak Firmware

ESP32 firmware for the CaffTrak smart beverage coaster. Reads a load cell (HX711), NFC tags (MFRC522), drives a WS2812B LED strip, and communicates with the Android companion app over BLE.

## Prerequisites

- [PlatformIO CLI](https://docs.platformio.org/en/latest/core/installation.html)
- ESP32-DevKitC V4 connected via USB

## Build & Upload

```bash
# Build
pio run -e esp32dev

# Upload to board
pio run -e esp32dev -t upload

# Serial monitor
pio device monitor -b 115200

# Build + upload + monitor
pio run -e esp32dev -t upload && pio device monitor -b 115200

# Clean build
pio run -e esp32dev -t clean
```

## Project Structure

```
include/
├── config.h          # Pin assignments and shared constants
├── ble_service.h     # BLE service API
├── button.h          # Button API
├── leds.h            # LED strip API
├── nfc.h             # NFC reader API
├── profiles.h        # Profile management API
└── weight.h          # Weight sensor API
src/
├── main.cpp          # FreeRTOS task creation and startup
├── weight.cpp        # HX711 load cell (10 Hz sampling)
├── nfc.cpp           # MFRC522 NFC reader (4 Hz polling)
├── leds.cpp          # WS2812B LED strip (FastLED, 20 Hz)
├── profiles.cpp      # Drink profile management (NVS + JSON)
├── ble_service.cpp   # NimBLE GATT service (8 characteristics)
└── button.cpp        # Tactile switch (debounce + long press)
test/                 # Host-run unit tests (pio test -e native)
├── stubs/            # Arduino / Preferences stubs for native builds
└── test_profiles/    # Unity tests for profile management
hardware_tests/       # On-device validation sketches (see below)
├── test_weight/      # Standalone HX711 test with calibration
├── test_nfc/         # Standalone MFRC522 test
├── test_leds/        # Standalone WS2812B test
├── test_all_local/   # Combined on-device test (NFC + LEDs + profiles + BLE)
└── log_serial.py     # Serial log capture utility
```

## Hardware Test Environments

Each environment builds a self-contained sketch (from `hardware_tests/`) for validating peripherals on the board:

```bash
# Weight sensor (HX711) — includes tare and calibration via serial
pio run -e test_weight -t upload

# NFC reader (MFRC522)
pio run -e test_nfc -t upload

# LED strip (WS2812B)
pio run -e test_leds -t upload

# Combined on-device test (NFC + LEDs + profiles + BLE)
pio run -e test_all_local -t upload
```

## Unit Tests

Host-run unit tests live in `test/` and build against the stubs in `test/stubs/` — no board required:

```bash
pio test -e native
```

## Pin Assignments

| Peripheral         | GPIO      | Interface                          |
| ------------------ | --------- | ---------------------------------- |
| HX711 DOUT / SCK   | 16 / 17   | Bit-bang serial                    |
| MFRC522 SS/RST/IRQ | 5 / 22 / 21 | VSPI (MOSI=23, MISO=19, SCK=18) |
| WS2812B Data       | 32        | RMT channel 0 (330 ohm resistor, direct drive) |
| Tactile Switch     | 27        | INPUT_PULLUP, active-low           |

## Libraries

| Library          | Version | Purpose            |
| ---------------- | ------- | ------------------ |
| HX711            | ^0.7.5  | Load cell ADC      |
| MFRC522          | ^1.4.11 | NFC/RFID over SPI  |
| FastLED          | ^3.6.0  | WS2812B LED driver |
| NimBLE-Arduino   | ^1.4.0  | BLE peripheral     |
| ArduinoJson      | ^7.0.0  | Profile JSON sync  |
