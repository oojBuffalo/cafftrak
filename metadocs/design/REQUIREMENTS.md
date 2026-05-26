# CaffTrak Smart Coaster — Requirements

**ECE 5466 · Spring 2026 · Phase 1: Requirements**

---

## Requirements Form


| Field                    | Description                                                                                                                                                                                                                                                               |
| ------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Name**                 | CaffTrak Smart Coaster                                                                                                                                                                                                                                                    |
| **Purpose**              | Embedded beverage platform that tracks drink consumption in real time, identifies drinks/users via NFC, provides visual LED feedback, and communicates hydration data to a companion Android app over Bluetooth.                                                          |
| **Inputs**               | YZC-133 load cell (via HX711 ADC), MFRC522 or PN532 NFC/RFID reader, tactile push button, Bluetooth commands from Android app, 5V DC via USB-C.                                                                                                                           |
| **Outputs**              | WS2812B RGB LED strip (visual feedback), Bluetooth data packets to Android app (weight, drink ID, status), serial debug output.                                                                                                                                           |
| **Functions**            | Continuous weight sampling and change detection, drink profile selection (manual via button or automatic via NFC tag), caffeine tracking based on active profile, LED pattern rendering, Bluetooth data transmission and command reception, tare/reset via button or app. |
| **Performance**          | Load cell sampled at ≥10 Hz with ±1 g accuracy after calibration; NFC tag read within 500 ms of placement; LED update latency ≤50 ms; Bluetooth data push ≤1 s intervals during active tracking.                                                                          |
| **Manufacturing Cost**   | ≤$40 total BOM (ESP32 dev board, HX711 + load cell, NFC reader, LED strip, USB-C connector, passives, enclosure).                                                                                                                                                         |
| **Power**                | 5V DC via USB-C input (powers LED strip directly and ESP32 via Vin); 3.3V rail provided by ESP32 onboard regulator for NFC module; total draw ≤2 A at peak LED brightness.                                                                                                |
| **Physical Size/Weight** | Coaster footprint ≤150 mm × 150 mm; height ≤25 mm; weight ≤300 g assembled.                                                                                                                                                                                               |


---

## Functional Requirements

These describe the system's outputs as a function of its inputs.

**FR-1 · Weight Tracking** — The system shall continuously read the YZC-133 load cell via the HX711 and report drink weight in grams to the Android app. Weight changes exceeding a configurable threshold (default 5 g) shall trigger a consumption event.

**FR-2 · Tare and Calibration** — A long press (≥2 s) of the tactile switch shall tare (zero) the load cell. Calibration mode shall be accessible through the Android app's calibration wizard, which guides the user to place a known reference weight on the coaster.

**FR-3 · NFC Profile Automation** — When an NFC/RFID tag is detected on or near the coaster, the system shall read the tag UID and automatically select the drink profile mapped to that tag in the Android app. NFC is an automation convenience; the system shall track any beverage placed on the coaster regardless of whether a tag is present.

**FR-4 · LED Feedback** — The WS2812B LED strip shall display visual patterns reflecting system state: idle animation, active tracking color mapped to hydration progress, NFC read confirmation flash, and error indication.

**FR-5 · Bluetooth Communication** — The ESP32 shall advertise as a BLE peripheral and support a custom GATT service exposing characteristics for real-time weight, NFC tag data, LED control commands, and device status.

**FR-6 · Android Companion App** — The app shall discover and connect to the coaster over BLE, display live weight and active drink profile, maintain a consumption history log with per-drink caffeine tracking, allow the user to create and manage drink profiles (name, caffeine concentration, optional NFC tag binding), and provide a UI for LED color/pattern customization.

**FR-7 · Button Profile Cycling** — A short press of the tactile switch shall cycle through the user's configured drink profiles (synced from the Android app). The active profile determines whether consumed liquid is logged as caffeinated and at what concentration. LED color shall briefly indicate the newly selected profile.

**FR-8 · Default Non-Caffeinated Tracking** — When no NFC tag is detected and no profile has been manually selected, the system shall default to a "water / uncaffeinated" profile. Consumption is still tracked for hydration purposes but is not counted toward the user's caffeine intake.

---

## Non-Functional Requirements

These address timing, power, reliability, size, and cost constraints.

**NFR-1 · Real-Time Sampling** — The HX711 shall be read at ≥10 Hz (80 SPS mode) to provide smooth weight data without perceptible lag.

**NFR-2 · Timing-Critical LED Drive** — WS2812B data output requires 800 kHz signaling with strict timing tolerances (T0H ≈ 400 ns, T1H ≈ 800 ns). The ESP32 shall use RMT peripheral or equivalent hardware-timed driver to guarantee signal integrity.

**NFR-3 · Power Distribution** — The 5V USB-C input shall power the WS2812B LED strip directly and the ESP32 dev board via its Vin pin. The ESP32 onboard regulator shall supply the 3.3V rail for the NFC module. The USB-C supply shall be rated ≥2 A to support peak LED brightness without voltage sag.

**NFR-4 · Measurement Accuracy** — After tare and calibration, weight readings shall be accurate to ±1 g for loads between 0–1000 g, with drift ≤2 g over a 1-hour session.

**NFR-5 · BLE Latency** — End-to-end latency from a weight change on the load cell to display update on the Android app shall not exceed 1 second under normal operation.

**NFR-6 · Physical Footprint** — The assembled coaster shall fit within a 150 × 150 × 30 mm envelope and support cups/bottles up to 1 kg without mechanical failure.

**NFR-7 · Cost** — Total bill of materials shall remain at or below $40, excluding the Android device.

**NFR-8 · Reliability** — The system shall operate continuously for ≥8 hours on a desk without requiring reset. NFC reads shall succeed on ≥95% of tag placements within the specified read range.

**NFR-9 · Safety** — The 5V input shall be fuse-protected or current-limited. No exposed high-current traces shall be accessible on the coaster surface.

---

## Assumptions and Constraints

- The user supplies a 5V USB-C adapter rated ≥2 A (standard phone charger or equivalent).
- The Android companion device runs Android 8.0+ with BLE support.
- NFC tags are MIFARE Classic or NTAG21x compatible with the selected reader module.
- The coaster is intended for indoor desk use only (not waterproof or outdoor-rated).
- The ESP32 dev module variant (DevKitC, WROOM, etc.) will be selected during component design based on GPIO availability and form factor.

