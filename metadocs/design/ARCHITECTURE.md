# CaffTrak Smart Coaster — Architecture

**ECE 5466 · Spring 2026 · Phase 3: Architecture Design**

---

## Purpose

This document identifies the major hardware and software components needed to satisfy the specifications and maps the interfaces between them. It bridges the implementation-neutral specification (Phase 2) and the detailed component design (Phase 4).

---

## 1 · Hardware Architecture

### Block Diagram

```
                         ┌─────────────────────────────────────────────────────┐
                         │                  USB-C 5V Input                     │
                         └────────────┬──────────────────────┬────────────────┘
                                      │ 5V                   │ 5V
                                      ▼                      ▼
                              ┌──────────────┐      ┌────────────────┐
                              │  ESP32 MCU   │      │  WS2812B LED   │
                              │  (3.3V via   │      │  Strip (5V)    │
                              │   onboard    │      └───────▲────────┘
                              │   LDO)       │              │ GPIO (data)
                              └──┬──┬──┬──┬──┘              │
                                 │  │  │  │  ├──────────────┘
                    SPI / I²C    │  │  │  │  │
                  ┌──────────────┘  │  │  │  │
                  ▼                 │  │  │  │
          ┌──────────────┐         │  │  │  │
          │  MFRC522 /   │         │  │  │  │
          │  PN532 NFC   │         │  │  │  │
          │  (3.3V)      │         │  │  │  │
          └──────────────┘         │  │  │  │
                                   │  │  │  │
                    GPIO (DOUT,    │  │  │  │
                    SCK)           │  │  │  │
                  ┌────────────────┘  │  │  │
                  ▼                   │  │  │
          ┌──────────────┐           │  │  │
          │   HX711      │           │  │  │
          │   ADC        │           │  │  │
          │   (5V)       │           │  │  │
          └──────┬───────┘           │  │  │
                 │ Analog            │  │  │
                 ▼                   │  │  │
          ┌──────────────┐           │  │  │
          │  YZC-133     │           │  │  │
          │  Load Cell   │           │  │  │
          └──────────────┘           │  │  │
                                     │  │  │
                    GPIO (INT)       │  │  │
                  ┌──────────────────┘  │  │
                  ▼                     │  │
          ┌──────────────┐             │  │
          │  Tactile     │             │  │
          │  Switch      │             │  │
          └──────────────┘             │  │
                                       │  │
                    BLE Radio          │  │
                    (internal)         │  │
                  ┌────────────────────┘  │
                  ▼                       │
          ┌──────────────┐               │
          │  Android     │               │
          │  Phone       │               │
          │  (BLE        │               │
          │   Central)   │               │
          └──────────────┘               │
                                         │
                    UART (USB)           │
                  ┌──────────────────────┘
                  ▼
          ┌──────────────┐
          │  Debug       │
          │  Console     │
          │  (dev only)  │
          └──────────────┘
```

### Hardware Components

| Component | Role | Interface to ESP32 |
|---|---|---|
| ESP32 Dev Module | Central MCU — runs all firmware, BLE stack, sensor drivers, LED control | — |
| YZC-133 Load Cell | Senses weight (strain gauge, Wheatstone bridge output) | Analog → HX711 |
| HX711 ADC | Amplifies and digitizes load cell signal (24-bit) | GPIO: DOUT + SCK (bit-bang serial) |
| MFRC522 or PN532 | Reads NFC/RFID tag UIDs for profile auto-selection | SPI (MFRC522) or I²C (PN532) |
| WS2812B LED Strip | Visual feedback — profile color, status, animations | GPIO: single data pin (hardware-timed via RMT) |
| Tactile Switch | Manual input — profile cycle (short), tare (long) | GPIO: one pin, active-low, internal pull-up |
| USB-C Connector | Power input (5V) and optional serial debug | 5V rail + UART via USB bridge on dev board |

### Power Distribution

```
USB-C 5V In ─────┬──────────────────── 5V Rail ──────┬─── WS2812B LED Strip (VCC)
                  │                                    │
                  ├─── ESP32 Dev Board (Vin) ──┐      └─── HX711 (VCC)
                  │                            │
                  │                     ESP32 Onboard LDO
                  │                            │
                  │                        3.3V Rail ─┬─── ESP32 Core
                  │                                    ├─── MFRC522/PN532 (VCC)
                  │                                    └─── Tactile Switch (pull-up)
                  │
                  └─── Common GND ─── All components
```

| Rail | Voltage | Source | Consumers | Estimated Current |
|---|---|---|---|---|
| 5V | 5.0V | USB-C adapter | LED strip, HX711, ESP32 Vin | ≤1.8 A peak (LEDs at full white) |
| 3.3V | 3.3V | ESP32 onboard LDO | ESP32 core, NFC reader | ~200 mA |

### GPIO Pin Allocation (Preliminary)

Pin assignments are tentative and subject to change during component design based on the specific ESP32 dev module selected.

| Function | GPIO | Direction | Notes |
|---|---|---|---|
| HX711 DOUT | TBD | Input | Data ready / bit-bang serial data |
| HX711 SCK | TBD | Output | Bit-bang serial clock |
| NFC SPI MOSI | TBD | Output | VSPI or HSPI bus |
| NFC SPI MISO | TBD | Input | VSPI or HSPI bus |
| NFC SPI SCK | TBD | Output | VSPI or HSPI bus |
| NFC SPI SS | TBD | Output | Chip select |
| NFC IRQ (optional) | TBD | Input | Interrupt on tag detect |
| WS2812B Data | TBD | Output | RMT channel output |
| Tactile Switch | TBD | Input | Internal pull-up, interrupt-capable |
| UART TX (debug) | TX0 | Output | USB-serial bridge on dev board |
| UART RX (debug) | RX0 | Input | USB-serial bridge on dev board |

---

## 2 · Software Architecture

### Block Diagram

```
┌─────────────────────────────────────────────────────────────────────┐
│                          ESP32 Firmware                             │
│                                                                     │
│  ┌─────────────┐    ┌──────────────────┐    ┌───────────────────┐  │
│  │  HX711      │    │  Weight          │    │  Sip Detection    │  │
│  │  Driver     │───▶│  Processing      │───▶│  Engine           │──┼──┐
│  │  (10 Hz)    │    │  (filter, tare,  │    │  (threshold,      │  │  │
│  └─────────────┘    │   calibrate)     │    │   place/remove)   │  │  │
│                      └──────────────────┘    └───────────────────┘  │  │
│                                                                     │  │
│  ┌─────────────┐    ┌──────────────────┐                           │  │
│  │  NFC        │    │  Profile         │                           │  │
│  │  Driver     │───▶│  Manager         │◀──────────────────────┐  │  │
│  │  (4 Hz)     │    │  (match, select, │                       │  │  │
│  └─────────────┘    │   store/NVS)     │                       │  │  │
│                      └────────┬─────────┘                       │  │  │
│                               │                                 │  │  │
│  ┌─────────────┐              │ active profile                  │  │  │
│  │  Button     │              │                                 │  │  │
│  │  Handler    │──────────────┘                                 │  │  │
│  │  (ISR +     │                                                │  │  │
│  │   debounce) │                                                │  │  │
│  └─────────────┘                                                │  │  │
│                                                                  │  │  │
│  ┌─────────────┐    ┌──────────────────┐                        │  │  │
│  │  LED        │◀───│  LED State       │◀───── profile color ───┘  │  │
│  │  Driver     │    │  Controller      │◀───── sip/place/remove ──┘  │
│  │  (RMT,      │    │  (patterns,      │                            │
│  │   50 Hz)    │    │   animations)    │                            │
│  └─────────────┘    └──────────────────┘                            │
│                                                                      │
│  ┌──────────────────────────────────────────────────────────────┐   │
│  │                      BLE Service Layer                       │   │
│  │  ┌──────────┐ ┌───────────┐ ┌──────────┐ ┌──────────────┐  │   │
│  │  │ Weight   │ │ Sip Event │ │ NFC Tag  │ │ Active       │  │   │
│  │  │ Char     │ │ Char      │ │ Char     │ │ Profile Char │  │   │
│  │  │ (notify) │ │ (notify)  │ │ (notify) │ │ (R/W/notify) │  │   │
│  │  └──────────┘ └───────────┘ └──────────┘ └──────────────┘  │   │
│  │  ┌──────────┐ ┌───────────┐ ┌──────────┐ ┌──────────────┐  │   │
│  │  │ LED Cmd  │ │ Tare Cmd  │ │ Device   │ │ Profile      │  │   │
│  │  │ Char     │ │ Char      │ │ Status   │ │ Sync Char    │  │   │
│  │  │ (write)  │ │ (write)   │ │ (notify) │ │ (write)      │  │   │
│  │  └──────────┘ └───────────┘ └──────────┘ └──────────────┘  │   │
│  └──────────────────────────────────────────────────────────────┘   │
│                                                                      │
│  ┌──────────────────┐                                                │
│  │  NVS Storage     │ calibration factor, tare offset, profile list  │
│  └──────────────────┘                                                │
└──────────────────────────────────────────────────────────────────────┘
                                │
                            BLE Link
                                │
                                ▼
┌──────────────────────────────────────────────────────────────────────┐
│                        Android Companion App                         │
│                                                                      │
│  ┌──────────────────┐    ┌──────────────────┐                       │
│  │  BLE Manager     │───▶│  Data Repository │                       │
│  │  (scan, connect, │    │  (Room DB,       │                       │
│  │   read, write,   │    │   SharedPrefs)   │                       │
│  │   notify)        │    └────────┬─────────┘                       │
│  └──────────────────┘             │                                  │
│                                    │                                  │
│           ┌────────────────────────┼────────────────────┐            │
│           ▼                        ▼                    ▼            │
│  ┌──────────────┐    ┌──────────────────┐    ┌──────────────────┐   │
│  │  Dashboard   │    │  History         │    │  Profile         │   │
│  │  Screen      │    │  Screen          │    │  Manager Screen  │   │
│  │  (live wt,   │    │  (events,        │    │  (CRUD, NFC      │   │
│  │   caffeine,  │    │   caffeine sum,  │    │   bind, sync)    │   │
│  │   profile)   │    │   filters)       │    │                  │   │
│  └──────────────┘    └──────────────────┘    └──────────────────┘   │
│                                                                      │
│  ┌──────────────┐    ┌──────────────────┐                           │
│  │  LED Control │    │  Settings        │                           │
│  │  Screen      │    │  Screen          │                           │
│  └──────────────┘    └──────────────────┘                           │
└──────────────────────────────────────────────────────────────────────┘
```

### Software Modules — ESP32 Firmware

| Module | Responsibility | Inputs | Outputs |
|---|---|---|---|
| HX711 Driver | Bit-bang serial read of HX711; returns raw 24-bit value; configures gain/rate | GPIO DOUT/SCK | Raw ADC value to Weight Processing |
| Weight Processing | Applies calibration factor and tare offset; maintains moving average filter | Raw ADC value | Weight (g) to BLE layer and Sip Detection |
| Sip Detection Engine | Detects sip, drink-placed, and drink-removed events by comparing stable weight windows | Filtered weight stream | Event structs to BLE layer and LED State Controller |
| NFC Driver | Initializes reader; polls for tag; returns UID bytes | SPI/I²C bus | Tag UID to Profile Manager |
| Profile Manager | Matches NFC UIDs to profiles; handles button-cycle index; reads/writes NVS profile list | NFC UID, button events, BLE profile sync writes | Active profile index to LED State Controller, BLE layer, Sip Detection |
| Button Handler | ISR-based edge detection with software debounce timer; classifies short/long press | GPIO interrupt | Short press → Profile Manager; Long press → Weight Processing (tare) |
| LED State Controller | Determines current LED pattern/color based on system state (idle, tracking, profile color, error) | Active profile, sip events, error flags | Frame buffer to LED Driver |
| LED Driver | Pushes pixel data to WS2812B strip via RMT peripheral at 50 Hz | Frame buffer | WS2812B data signal |
| BLE Service Layer | Manages GATT service, characteristics, advertising, notifications, and write callbacks | All modules (for notify); Android app (for writes) | Notifications to app; dispatches writes to Profile Manager, LED Controller, Weight Processing |
| NVS Storage | Persists calibration data, tare offset, and synced profile list across power cycles | Profile Manager, Weight Processing | Stored values on boot |

### Software Modules — Android App

| Module | Responsibility |
|---|---|
| BLE Manager | Scanning, connection lifecycle, characteristic read/write/notify subscription, reconnection logic |
| Data Repository | Room database for profiles and consumption history; SharedPreferences for settings; single source of truth for all screens |
| Dashboard Screen | Displays live weight, active profile, hydration progress, caffeine total; profile quick-switch and tare button |
| History Screen | Queries and renders consumption events with per-profile caffeine breakdown; filter/sort controls |
| Profile Manager Screen | CRUD operations on drink profiles; NFC tag bind flow (requests UID from coaster, saves mapping); triggers profile sync to coaster |
| LED Control Screen | Color picker, pattern selector, brightness slider; writes LED Command characteristic in real time |
| Settings Screen | Hydration goal, caffeine limit, units, sip threshold, calibration wizard, device info |

---

## 3 · Interface Summary

| Interface | Protocol | Data Rate / Timing | Direction |
|---|---|---|---|
| ESP32 ↔ HX711 | Bit-bang serial (DOUT + SCK) | 10–80 SPS | HX711 → ESP32 |
| ESP32 ↔ MFRC522 | SPI (up to 10 MHz) | Polled at 4 Hz | Bidirectional |
| ESP32 ↔ PN532 (alt.) | I²C (up to 400 kHz) | Polled at 4 Hz | Bidirectional |
| ESP32 → WS2812B | Single-wire, 800 kHz (RMT) | 50 Hz frame refresh | ESP32 → Strip |
| ESP32 ← Tactile Switch | GPIO interrupt, active-low | Event-driven, 50 ms debounce | Switch → ESP32 |
| ESP32 ↔ Android App | BLE (GATT over BLE 4.2+) | Notify ≤1 Hz–10 Hz; writes on demand | Bidirectional |
| ESP32 ↔ Debug Console | UART (115200 baud) | Dev/debug only | Bidirectional |

---

## 4 · Data Flow Summary

```
                    ┌──────────┐
                    │ Load Cell│
                    └────┬─────┘
                         │ analog
                         ▼
                    ┌──────────┐     ┌─────────────┐     ┌──────────────┐
                    │  HX711   │────▶│  Weight     │────▶│  Sip         │
                    │  ADC     │     │  Processing │     │  Detection   │
                    └──────────┘     └──────┬──────┘     └──────┬───────┘
                                           │ weight (g)         │ events
                                           ▼                    ▼
                    ┌──────────┐     ┌─────────────────────────────────┐
                    │  NFC     │────▶│          Profile Manager        │
                    │  Reader  │UID  │  (NFC match + button cycle +    │
                    └──────────┘     │   NVS storage)                  │
                                     └──────────────┬──────────────────┘
                    ┌──────────┐                    │ active profile
                    │  Button  │────────────────────┘
                    └──────────┘     short=cycle / long=tare
                                                    │
                              ┌──────────────────────┤
                              ▼                      ▼
                    ┌──────────────┐      ┌────────────────┐
                    │  LED State   │      │  BLE Service   │
                    │  Controller  │      │  Layer         │
                    └──────┬───────┘      └───────┬────────┘
                           │ pixels               │ GATT
                           ▼                      ▼
                    ┌──────────────┐      ┌────────────────┐
                    │  WS2812B     │      │  Android App   │
                    │  LED Strip   │      │  (BLE Central) │
                    └──────────────┘      └────────────────┘
```

---

## 5 · Key Architectural Decisions

**Single-MCU design.** All sensing, processing, LED control, and BLE communication run on the ESP32. This avoids inter-MCU communication overhead and keeps the BOM minimal. The ESP32's dual cores allow partitioning: one core handles the BLE stack, the other handles sensor polling and LED refresh.

**Profile logic on the ESP32.** The synced profile list lives on the ESP32 (in NVS) so that button cycling and NFC matching work even when the Android app is disconnected. The app remains the primary editor, but the coaster is self-sufficient for core tracking.

**NFC as optional automation, not a gate.** The architecture treats NFC as one of several profile-selection inputs, not a prerequisite for operation. The system is fully functional with manual profile selection alone.

**LED driven by RMT peripheral.** The WS2812B protocol is timing-critical and cannot tolerate interrupts during data transmission. Using the ESP32's hardware RMT peripheral offloads timing from the CPU, preventing conflicts with BLE and sensor tasks.

**BLE, not classic Bluetooth.** BLE is lower power, supported on all modern Android devices (8.0+), and well-suited to the low-throughput, notification-driven data model specified in Phase 2.