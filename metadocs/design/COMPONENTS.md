# CaffTrak Smart Coaster — Component Design

**ECE 5466 · Spring 2026 · Phase 4: Component Design**

---

## Purpose

This document specifies every hardware and software component in the system. For each component, it identifies whether the part is ready-made, modified from an existing design, or built from scratch, and provides the rationale behind its selection. Pin assignments, library choices, and configuration parameters are included to enable direct implementation during system integration (Phase 5).

---

## 1 · Hardware Components

### 1.1 · ESP32-DevKitC V4 (WROOM-32E)

**Type:** Ready-made

**Selected Part:** Espressif ESP32-DevKitC V4 with ESP32-WROOM-32E-N4 module

**Key Specifications:**

| Parameter | Value |
|---|---|
| SoC | ESP32-D0WD-V3, dual-core Xtensa LX6, 240 MHz |
| Flash | 4 MB SPI (on-module) |
| SRAM | 520 KB |
| Wireless | Wi-Fi 802.11 b/g/n + Bluetooth 4.2 (Classic + BLE) |
| GPIO | 34 programmable (25 usable after excluding flash/strapping) |
| SPI | 3 buses (SPI0/1 internal; VSPI and HSPI available) |
| RMT | 8 channels (transmit + receive) |
| ADC | 2× 12-bit SAR ADC (18 channels) — not used; HX711 provides its own |
| NVS | ~12 KB default partition for key-value persistent storage |
| Operating Voltage | 3.3V core; 5V input via Vin pin |
| USB-Serial Bridge | CP2102 (micro-USB on board) |
| Dimensions | 55.3 × 28.0 × 12.9 mm |

**Selection Rationale:** The DevKitC V4 is the official Espressif reference board, meaning it has the widest Arduino/ESP-IDF library compatibility and the most tutorial coverage. Its 38-pin layout provides ample GPIO for all peripherals with headroom for future expansion. The onboard CP2102 eliminates the need for an external programmer. The micro-USB connector is used for programming and debug only — the coaster is powered externally via the 5V pin. The board's cost (~$8–10) fits well within the $40 BOM constraint.

**Configuration:**
- Arduino Board Selection: "ESP32 Dev Module"
- Flash Mode: QIO, 80 MHz
- Partition Scheme: Default 4 MB with spiffs (1.2 MB app, 1.5 MB SPIFFS, NVS)
- Upload Speed: 921600 baud
- Core 0: BLE stack
- Core 1: Sensor polling, LED refresh, application logic

---

### 1.2 · YZC-133 Load Cell

**Type:** Ready-made

**Selected Part:** YZC-133 aluminum alloy strain gauge load cell, 5 kg capacity

**Key Specifications:**

| Parameter | Value |
|---|---|
| Capacity | 5 kg (supports cups/bottles up to 1 kg with 4× safety margin) |
| Rated Output | 1.0 ± 0.15 mV/V |
| Excitation Voltage | 3–12 V DC (using 5V from HX711 E+/E−) |
| Non-linearity | ±0.05% FS |
| Repeatability | ±0.05% FS |
| Creep (30 min) | ±0.05% FS |
| Operating Temp | −20°C to +65°C |
| Resistance (Input/Output) | 1000 ± 20 Ω |
| Wire Colors | Red (E+), Black (E−), White (A−/Signal−), Green (A+/Signal+) |
| Dimensions | 80 × 12.7 × 12.7 mm (bar type) |

**Selection Rationale:** The YZC-133 is the most widely available low-cost load cell compatible with the HX711. Its 5 kg capacity provides sufficient range for any drinking vessel while maintaining good resolution at the low end (a typical sip is 20–50 g). The bar form factor mounts well under a flat platform using two M4/M5 screws with spacers — one end fixed to the coaster base, the other supporting the weighing platform.

**Mounting Design (custom):** Two 3D-printed or laser-cut acrylic plates separated by the load cell. The bottom plate is the coaster base; the top plate is the weighing surface where the cup sits. The load cell's fixed end bolts to the base, the free end bolts to the top plate. A silicone pad on the top plate prevents cup slippage.

---

### 1.3 · HX711 ADC Module

**Type:** Ready-made (breakout board)

**Selected Part:** SparkFun-style HX711 breakout (green PCB, through-hole), or equivalent generic module

**Key Specifications:**

| Parameter | Value |
|---|---|
| Resolution | 24-bit (effective ~20-bit at 10 SPS) |
| Sample Rate | 10 SPS (pin RATE low) or 80 SPS (pin RATE high) |
| Input Channels | 2 differential (Channel A: gain 64/128; Channel B: gain 32) |
| Gain (Channel A) | 128 (default, used for single load cell) |
| Supply Voltage | 2.6–5.5 V |
| Supply Current | <1.5 mA (normal), <1 µA (power-down) |
| Digital Interface | Proprietary bit-bang serial (DOUT + SCK, not SPI/I²C) |
| DOUT Logic Level | Swings to VCC (5V when powered at 5V) |
| Dimensions | ~33 × 20 mm (typical breakout) |

**Selected Configuration:**
- Channel A, Gain 128 (highest sensitivity for single load cell)
- RATE pin: tied HIGH (80 SPS) to achieve ≥10 Hz effective sampling after averaging
- VCC: 5V (from ESP32 5V pin) for maximum excitation voltage and better SNR
- DOUT → GPIO 16, SCK → GPIO 17

**Logic Level Note:** At 5V supply, HX711 DOUT output swings to ~5V. The ESP32 GPIO is nominally 3.3V but the input pins are tolerant to 5V in practice (the datasheet does not guarantee this). For added reliability, a 10 kΩ / 20 kΩ voltage divider on the DOUT line can drop the signal to 3.3V. This is optional and will be validated during integration.

**Arduino Library:** `HX711` by Bogdan Necula (v0.7.5+). Functions used: `begin(DOUT, SCK)`, `set_scale(calibration_factor)`, `tare()`, `get_units(samples)`, `power_down()`, `power_up()`.

**Calibration Procedure:**
1. Power on with no load → call `tare()` to zero the offset.
2. Place a known reference weight (e.g., 200 g calibration weight or a full water bottle of known mass).
3. Read raw value, compute `calibration_factor = raw_value / known_weight_g`.
4. Store `calibration_factor` and `tare_offset` in ESP32 NVS for persistence across reboots.
5. App-based calibration wizard guides the user through these steps over BLE.

---

### 1.4 · MFRC522 NFC/RFID Reader Module

**Type:** Ready-made (breakout board)

**Selected Part:** MFRC522 13.56 MHz RFID reader module (blue PCB, 8-pin header)

**Key Specifications:**

| Parameter | Value |
|---|---|
| Operating Frequency | 13.56 MHz (ISO 14443A) |
| Supported Tags | MIFARE Classic 1K/4K, MIFARE Ultralight, NTAG213/215/216 |
| Interface | SPI (up to 10 MHz), I²C, or UART (SPI selected for speed) |
| Operating Voltage | 2.5–3.3 V |
| Operating Current | 13–26 mA |
| Read Range | ~30–50 mm (depends on tag antenna size) |
| Module Pins | SDA (SS), SCK, MOSI, MISO, IRQ, GND, RST, 3.3V |
| Dimensions | ~40 × 60 mm |

**Pin Mapping:**

| MFRC522 Pin | ESP32 GPIO | VSPI Function |
|---|---|---|
| SDA (SS) | GPIO 5 | Chip Select |
| SCK | GPIO 18 | VSPI CLK |
| MOSI | GPIO 23 | VSPI MOSI |
| MISO | GPIO 19 | VSPI MISO |
| RST | GPIO 22 | Hardware reset |
| IRQ | GPIO 21 | Interrupt (optional, for tag-detect without polling) |
| 3.3V | 3V3 pin | Power |
| GND | GND | Ground |

**Selection Rationale:** The MFRC522 is the lowest-cost NFC reader module (~$2–3) with excellent Arduino library support. It operates at 3.3V, matching the ESP32 logic level directly on the SPI bus with no level shifting. The read range of ~30–50 mm is sufficient for detecting tags adhered to the bottom of cups or embedded in NFC stickers placed on the coaster surface.

**Alternative Considered:** The PN532 offers a richer feature set (NFC P2P mode, card emulation) and supports I²C, SPI, and UART. However, it costs ~$8–10 and the additional features are unused. If the MFRC522 proves unreliable during integration, the PN532 is a drop-in replacement on the same SPI bus with a different library.

**Arduino Library:** `MFRC522` by Miguel Balboa (v1.4.11+). Functions used: `PCD_Init()`, `PICC_IsNewCardPresent()`, `PICC_ReadCardSerial()`, `uid.uidByte[]`, `uid.size`, `PICC_HaltA()`, `PCD_StopCrypto1()`.

**NFC Tag Selection:** NTAG213 stickers (25 mm round, adhesive-backed). These are inexpensive (~$0.10–0.20 each), widely available, and compatible with the MFRC522. Each tag has a factory-unique 7-byte UID that serves as the profile identifier — no data needs to be written to the tag.

---

### 1.5 · WS2812B RGB LED Strip

**Type:** Ready-made (cut to length)

**Selected Part:** WS2812B 5050 SMD individually addressable RGB LED strip, 60 LEDs/m, IP30 (non-waterproof), 5V DC

**Key Specifications:**

| Parameter | Value |
|---|---|
| LED Type | WS2812B (integrated driver + RGB LED in 5050 package) |
| Voltage | 5V DC |
| Current per LED | ~60 mA max (all white, full brightness); ~20 mA typical |
| Data Protocol | Single-wire, 800 kHz NRZ (T0H=400ns, T1H=800ns, Treset≥50µs) |
| Color Depth | 8-bit per channel (24-bit RGB per LED) |
| Density | 60 LEDs/m |
| Strip Length | 12 LEDs (~200 mm), cut at solder pad boundary |

**Selected Configuration:**
- 12 LEDs arranged around the inside perimeter of the coaster
- Data In connected to GPIO 4 via 330 Ω series resistor
- VCC connected to 5V rail (with 1000 µF electrolytic cap across VCC/GND at strip end)
- Maximum brightness capped at 50% in firmware (~30 mA/LED, ~360 mA total) to stay within power budget and reduce eye strain at desk distance

**ESP32 RMT Configuration:** The ESP32 RMT (Remote Control Transceiver) peripheral is used to generate the timing-critical WS2812B signal. RMT Channel 0 is allocated to GPIO 4. The RMT hardware generates the precise 400 ns / 800 ns pulse widths without CPU involvement, preventing BLE stack interrupts from corrupting the data stream.

**Arduino Library:** `FastLED` by Daniel Garcia (v3.6.0+). Configuration:

```cpp
#include <FastLED.h>
#define NUM_LEDS    12
#define LED_PIN     4
#define LED_TYPE    WS2812B
#define COLOR_ORDER GRB
#define BRIGHTNESS  128    // 50% max
CRGB leds[NUM_LEDS];

void setup() {
    FastLED.addLeds<LED_TYPE, LED_PIN, COLOR_ORDER>(leds, NUM_LEDS);
    FastLED.setBrightness(BRIGHTNESS);
}
```

FastLED uses the ESP32 RMT driver internally when compiled for the ESP32 target, satisfying the timing requirement without additional configuration.

**LED Patterns (designed from scratch):**

| Pattern | Trigger | Behavior |
|---|---|---|
| Idle breathe | No drink present, BLE connected | Slow blue pulse (2s period) |
| Profile color solid | Drink present, tracking | All LEDs show active profile's RGB color |
| Sip flash | Sip event detected | Brief (200 ms) white flash, then return to profile color |
| Profile switch | Button short press | 500 ms flash of new profile's color, 2× blink |
| Tare confirm | Button long press or app tare | Single green flash (300 ms) |
| Calibration mode | App calibration wizard | Steady yellow |
| Caffeine warning | Approaching daily limit | Profile color with fast pulse (500 ms period) |
| Error | Sensor failure | Red pulse (1s period) |
| BLE disconnected | No active connection | Dim white breathe (4s period) |
| Custom | App LED control | User-defined color/mode/brightness |

---

### 1.6 · Tactile Push Button

**Type:** Ready-made

**Selected Part:** 6 × 6 × 5 mm through-hole momentary tactile switch (4-pin, normally open)

**Key Specifications:**

| Parameter | Value |
|---|---|
| Type | Momentary, normally open, SPST |
| Actuation Force | ~180 gf |
| Contact Bounce | <5 ms |
| Rated Voltage/Current | 12V / 50 mA max |
| Dimensions | 6 × 6 × 5 mm (button height) |

**Wiring:** Pin A → GPIO 32 (internal pull-up enabled), Pin B → GND. No external resistor needed.

**Firmware Debounce Design (from scratch):**

```
GPIO 32 interrupt (falling edge)
        │
        ▼
Record timestamp → If (now − last_press) < 50 ms → ignore (bounce)
        │
        ▼
Start timer (2000 ms)
        │
        ├── Button released before 2000 ms → SHORT PRESS → cycle profile
        │
        └── Timer expires with button still held → LONG PRESS → tare
```

Implementation uses `attachInterrupt()` on GPIO 32 (FALLING edge) with a FreeRTOS software timer for the long-press detection. The 50 ms debounce window is enforced by comparing `millis()` timestamps in the ISR.

---

### 1.7 · Passive Components

| Part | Value | Purpose | Quantity |
|---|---|---|---|
| Resistor | 330 Ω, 1/4W, through-hole | Series protection on WS2812B data line | 1 |
| Electrolytic Capacitor | 1000 µF, 10V, through-hole | Inrush current protection on LED strip VCC | 1 |
| Resistor (optional) | 10 kΩ, 1/4W | Voltage divider upper leg for HX711 DOUT level shift | 1 |
| Resistor (optional) | 20 kΩ, 1/4W | Voltage divider lower leg for HX711 DOUT level shift | 1 |
| Jumper Wires | Male-to-female, male-to-male | Breadboard connections during prototyping | ~20 |
| Breadboard | Half-size (400 tie points) | Prototyping platform | 1 |

---

### 1.8 · Power Supply

**Selected Part:** Any USB-A 5V/2A wall adapter + USB-A to micro-USB cable

The ESP32-DevKitC V4 is powered via its micro-USB port. The 5V pin on the board header exposes the USB VBUS rail, which is tapped to power the WS2812B strip and HX711. During prototyping, a standard phone charger provides sufficient current. For the final enclosure, a dedicated 5V/2A adapter with a longer cable may be used for tidier routing.

---

## 2 · Software Components

### 2.1 · ESP32 Firmware

**Framework:** Arduino core for ESP32 (v2.0.14+ / v3.x), developed in Arduino IDE or PlatformIO

**Development Environment:**
- PlatformIO with `espressif32` platform (preferred for dependency management and multi-file projects)
- Alternatively: Arduino IDE 2.x with Espressif board support package

**Third-Party Libraries (all ready-made):**

| Library | Version | Purpose | Source |
|---|---|---|---|
| `HX711` | ≥ 0.7.5 | Load cell ADC driver | Bogdan Necula (Arduino Library Manager) |
| `MFRC522` | ≥ 1.4.11 | NFC/RFID reader SPI driver | Miguel Balboa (GitHub / Library Manager) |
| `FastLED` | ≥ 3.6.0 | WS2812B LED strip driver (uses RMT on ESP32) | Daniel Garcia (Library Manager) |
| `NimBLE-Arduino` | ≥ 1.4.0 | Lightweight BLE stack (replaces default Bluedroid) | h2zero (GitHub) |
| `ArduinoJson` | ≥ 7.0 | Profile list serialization/deserialization for BLE sync | Benoit Blanchon (Library Manager) |
| `Preferences` | (built-in) | NVS key-value storage wrapper | ESP32 Arduino core |

**NimBLE vs. Bluedroid Rationale:** The default ESP32 BLE stack (Bluedroid) consumes ~200 KB of flash and ~50 KB of RAM. NimBLE is a lighter alternative (~100 KB flash, ~15 KB RAM) with the same GATT server API, freeing memory for the application. It also has lower connection latency and better power characteristics.

**Firmware Modules (designed from scratch):**

| Module | File(s) | Description |
|---|---|---|
| `main.ino` / `main.cpp` | Entry point | `setup()` and `loop()`, FreeRTOS task creation |
| `weight.h / .cpp` | Weight Processing | HX711 initialization, calibration, tare, moving average filter, sip/place/remove detection |
| `nfc.h / .cpp` | NFC Manager | MFRC522 initialization, tag polling, UID extraction, profile matching |
| `profiles.h / .cpp` | Profile Manager | Profile array (up to 8), NVS load/save, button cycle index, NFC auto-select logic |
| `leds.h / .cpp` | LED Controller | FastLED setup, pattern state machine, profile color mapping, animation tick |
| `ble_service.h / .cpp` | BLE GATT Service | NimBLE server init, characteristic definitions, notification push, write callbacks |
| `button.h / .cpp` | Button Handler | ISR registration, debounce logic, short/long press classification |
| `config.h` | Constants | Pin definitions, BLE UUIDs, default thresholds, timing intervals |

**FreeRTOS Task Allocation:**

| Task | Core | Priority | Stack | Period |
|---|---|---|---|---|
| BLE Stack (NimBLE internal) | Core 0 | High | Managed by NimBLE | Event-driven |
| Weight Sampling | Core 1 | Above Normal | 4096 B | 100 ms (10 Hz) |
| NFC Polling | Core 1 | Normal | 4096 B | 250 ms (4 Hz) |
| LED Refresh | Core 1 | Normal | 2048 B | 20 ms (50 Hz) |
| Button Handler | Core 1 | High | 2048 B | Event-driven (ISR + timer) |
| BLE Notify | Core 0 | Normal | 4096 B | Event-driven (on data change) |

Tasks on Core 1 are scheduled cooperatively via `vTaskDelay()`. The BLE stack is pinned to Core 0 to prevent interference with timing-sensitive LED and weight sampling tasks on Core 1.

**NVS Storage Keys:**

| Key | Type | Description |
|---|---|---|
| `cal_factor` | float | Load cell calibration factor |
| `tare_offset` | int32 | Load cell tare offset (raw ADC units) |
| `profiles` | blob (JSON) | Serialized array of up to 8 drink profiles |
| `active_idx` | uint8 | Last active profile index (reset to 0 on drink removal) |
| `led_mode` | uint8 | Last LED mode selected via app |
| `led_color` | uint32 | Last custom LED color (packed RGB) |
| `led_bright` | uint8 | Last LED brightness (0–255) |

---

### 2.2 · BLE GATT Service Implementation

**Service UUID:** `0000CAFF-0000-1000-8000-00805F9B34FB`

**NimBLE Server Setup (designed from scratch):**

```
NimBLEServer
  └── CaffTrak Service (0000CAFF-...)
        ├── Weight Char      (0001) — float32 — Read, Notify
        ├── Sip Event Char   (0002) — struct  — Notify
        ├── NFC Tag Char     (0003) — bytes   — Read, Notify
        ├── LED Command Char (0004) — struct  — Write
        ├── Device Status    (0005) — uint8   — Read, Notify
        ├── Tare Command     (0006) — uint8   — Write
        ├── Active Profile   (0007) — uint8   — Read, Write, Notify
        └── Profile Sync     (0008) — blob    — Write
```

Each characteristic has a dedicated NimBLE callback class. Write callbacks (LED Command, Tare, Active Profile, Profile Sync) dispatch actions to the corresponding firmware module. Notify characteristics are updated by the sensor/processing tasks and pushed to the connected central (Android app) when subscribed.

**Advertising:** Device name `CaffTrak-XXXX` (last 4 hex of MAC). Advertising interval: 100 ms when not connected, 500 ms when reconnecting after disconnect.

---

### 2.3 · Android Companion App

**Language:** Java (Android Studio, minimum SDK 26 / Android 8.0)

**Architecture Pattern:** MVVM (Model–View–ViewModel) with LiveData

**Key Dependencies (all ready-made):**

| Library | Purpose |
|---|---|
| `no.nordicsemi.android:ble` (Android BLE Library v2.7+) | BLE connection management, GATT operations, auto-reconnect |
| `androidx.room` (Room v2.6+) | Local SQLite database for profiles and consumption history |
| `androidx.lifecycle` | ViewModel, LiveData, lifecycle-aware components |
| `com.google.android.material` | Material Design 3 UI components |
| `com.github.skydoves:colorpickerview` (v2.3+) | HSV/RGB color picker for LED control screen |
| `com.github.PhilJay:MPAndroidChart` (v3.1+) | Bar/line charts for hydration and caffeine history |
| `com.google.code.gson` | JSON serialization for profile sync payloads |

**Nordic BLE Library Rationale:** The Nordic Android BLE Library wraps the standard Android BLE API with automatic retry, connection state management, MTU negotiation, and queued write operations. It eliminates the most common Android BLE pitfalls (race conditions, callback threading issues) and is production-tested across thousands of Nordic-powered products.

**App Modules (designed from scratch):**

| Module | Package | Description |
|---|---|---|
| `BleManager` | `com.cafftrak.ble` | Extends Nordic BLE manager; defines GATT characteristic discovery, notification callbacks, write helpers |
| `CoasterViewModel` | `com.cafftrak.ui` | Holds live coaster state (weight, profile, status); exposes LiveData to UI; dispatches BLE commands |
| `ProfileRepository` | `com.cafftrak.data` | Room DAO wrapper; CRUD for profiles; triggers BLE profile sync on every edit |
| `HistoryRepository` | `com.cafftrak.data` | Room DAO wrapper; inserts sip events; queries daily/weekly aggregates |
| `DashboardFragment` | `com.cafftrak.ui.dashboard` | Live weight display, caffeine counter, hydration bar, profile quick-switch, tare button |
| `HistoryFragment` | `com.cafftrak.ui.history` | Scrollable event list with charts; filter by profile/date |
| `ProfilesFragment` | `com.cafftrak.ui.profiles` | Profile list, add/edit/delete, NFC bind flow |
| `LedControlFragment` | `com.cafftrak.ui.led` | Color picker, pattern selector, brightness slider |
| `SettingsFragment` | `com.cafftrak.ui.settings` | Goals, units, thresholds, calibration wizard, about |

**Room Database Schema:**

```
profiles
  ├── id          INTEGER PRIMARY KEY
  ├── name        TEXT NOT NULL
  ├── caffeine_mg_per_ml  REAL NOT NULL DEFAULT 0
  ├── color_rgb   INTEGER NOT NULL
  └── nfc_uid     TEXT (nullable, hex string)

sip_events
  ├── id          INTEGER PRIMARY KEY
  ├── profile_id  INTEGER FOREIGN KEY → profiles.id
  ├── timestamp   INTEGER NOT NULL (epoch ms)
  ├── delta_g     REAL NOT NULL
  └── caffeine_mg REAL NOT NULL

settings (SharedPreferences)
  ├── daily_hydration_goal_ml   INT (default 2000)
  ├── daily_caffeine_limit_mg   INT (default 400)
  ├── weight_unit               STRING ("g" or "oz")
  ├── sip_threshold_g           INT (default 5)
  └── led_brightness            INT (default 128)
```

---

## 3 · Bill of Materials

| # | Component | Specific Part | Qty | Est. Unit Cost | Est. Total |
|---|---|---|---|---|---|
| 1 | ESP32 Dev Board | ESP32-DevKitC V4 (WROOM-32E) | 1 | $8.00 | $8.00 |
| 2 | Load Cell | YZC-133, 5 kg | 1 | $2.50 | $2.50 |
| 3 | Load Cell ADC | HX711 breakout module | 1 | $1.50 | $1.50 |
| 4 | NFC Reader | MFRC522 module (13.56 MHz) | 1 | $2.50 | $2.50 |
| 5 | LED Strip | WS2812B 60 LED/m, 0.2 m cut | 1 | $3.00 | $3.00 |
| 6 | Tactile Switch | 6×6×5 mm momentary | 1 | $0.10 | $0.10 |
| 7 | Resistor 330 Ω | 1/4W through-hole | 1 | $0.05 | $0.05 |
| 8 | Capacitor 1000 µF | 10V electrolytic | 1 | $0.30 | $0.30 |
| 9 | NFC Tags | NTAG213 stickers, 25 mm | 10 | $0.15 | $1.50 |
| 10 | Breadboard | Half-size, 400 tie points | 1 | $2.00 | $2.00 |
| 11 | Jumper Wires | M-M / M-F assorted | 1 kit | $2.00 | $2.00 |
| 12 | USB Cable | USB-A to micro-USB, 1 m | 1 | $1.50 | $1.50 |
| 13 | USB Adapter | 5V/2A wall charger | 1 | $3.00 | $3.00 |
| 14 | Enclosure Material | Acrylic sheet or 3D-print filament | — | $3.00 | $3.00 |
| | | | | **Total** | **~$31.00** |

The BOM total of ~$31 is well under the $40 budget cap, leaving ~$9 of margin for the optional voltage divider resistors, additional NFC tags, mounting hardware (screws, spacers, standoffs), and contingency.

---

## 4 · Component Readiness Summary

| Component | Type | Status | Risk |
|---|---|---|---|
| ESP32-DevKitC V4 | Ready-made | Available, in stock | Low — reference board, widest support |
| YZC-133 Load Cell | Ready-made | Available, commodity part | Low — well-documented with HX711 |
| HX711 Module | Ready-made | Available, commodity part | Low — standard breakout, proven library |
| MFRC522 Module | Ready-made | Available, commodity part | Medium — read range varies by unit; PN532 as fallback |
| WS2812B Strip | Ready-made (cut to length) | Available, commodity part | Low — FastLED handles ESP32 RMT automatically |
| Tactile Switch | Ready-made | Available, commodity part | Low |
| NFC Tags (NTAG213) | Ready-made | Available, commodity part | Low |
| Passive Components | Ready-made | Available, commodity parts | Low |
| ESP32 Firmware | Designed from scratch | In development | Medium — BLE + sensor + LED concurrency requires careful task design |
| BLE GATT Service | Designed from scratch | In development | Medium — NimBLE API learning curve; characteristic throughput testing needed |
| Android App | Designed from scratch | In development | Medium — Nordic BLE library reduces risk; Room schema straightforward |
| Enclosure | Designed from scratch | Design phase | Medium — load cell mounting alignment critical for accuracy |
| LED Patterns | Designed from scratch | In development | Low — purely aesthetic; iterative tuning during integration |
| Debounce Logic | Designed from scratch | In development | Low — well-understood technique |
| Calibration Wizard | Designed from scratch | In development | Low — app-guided, linear flow |

---

## 5 · Design Decisions and Trade-offs

**NimBLE over Bluedroid:** Saves ~100 KB flash and ~35 KB RAM. Trade-off: NimBLE does not support Bluetooth Classic (SPP), but Classic is not needed — BLE GATT satisfies all communication requirements.

**FastLED over Adafruit NeoPixel:** FastLED provides higher-level animation primitives (palettes, blending, HSV math) and automatically uses the ESP32 RMT peripheral. Adafruit NeoPixel is simpler but lacks animation helpers and historically had ESP32 timing issues.

**MFRC522 over PN532:** Saves ~$6 per unit and the MFRC522 library is smaller. Trade-off: no NFC P2P or card emulation, and slightly less reliable read range. Acceptable because only UID reading is needed.

**HX711 at 80 SPS with firmware averaging:** Running the HX711 at 80 SPS and averaging 4 readings in firmware yields ~20 effective readings/sec with better noise rejection than 10 SPS mode (which has a built-in 50/60 Hz notch filter but lower throughput). Trade-off: loses the on-chip power-line rejection, but desk environments have minimal AC interference reaching the load cell.

**Nordic BLE Library over raw Android BLE API:** Adds ~200 KB to the APK but eliminates the most common Android BLE failure modes (callback threading, connection timeout, MTU negotiation). For a student project with limited Android BLE experience, this significantly reduces integration risk.

**Arduino framework over ESP-IDF:** Arduino provides a faster development cycle and access to the HX711/MFRC522/FastLED libraries with zero porting effort. Trade-off: slightly less control over FreeRTOS configuration and memory layout. Acceptable for this project's complexity level. PlatformIO is used as the build system to maintain ESP-IDF-level configuration access (e.g., `sdkconfig` overrides) within the Arduino framework.