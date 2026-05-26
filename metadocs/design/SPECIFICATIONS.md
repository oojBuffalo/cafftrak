# CaffTrak Smart Coaster — Specifications

**ECE 5466 · Spring 2026 · Phase 2: Specification**

---

## Purpose

This document refines the requirements into a more precise, implementation-neutral description of what the system does, what data it handles, what the user sees and controls, and what background operations keep the system running. It does not prescribe a particular hardware or software architecture.

---

## 1 · Drink Profiles

A **drink profile** is the central abstraction of the system. It determines how consumed liquid is categorized and whether it contributes to caffeine intake tracking.

**Profile Fields**
- `name` — display name (e.g., "Coffee", "Coca-Cola", "Water").
- `caffeine_mg_per_mL` — caffeine concentration. A value of `0` means the drink is uncaffeinated.
- `color` — RGB value used for LED strip feedback when this profile is active.
- `nfc_uid` (optional) — tag UID bound to this profile for automatic selection.

**Default Profile**
- A built-in "Water" profile (`caffeine_mg_per_mL = 0`, no NFC binding) is always present and cannot be deleted.
- When no NFC tag is detected and the user has not manually selected a profile, the system defaults to this profile. Consumption is tracked for hydration but not counted toward caffeine intake.

**Profile Selection Priority**
1. **NFC tag detected** → auto-select the profile mapped to that UID (highest priority).
2. **Manual button cycle** → user short-presses the button to cycle through profiles; selection persists until changed or a new NFC tag overrides it.
3. **No input** → default to "Water" profile.

If a user manually overrides an NFC-selected profile via button press, the manual selection takes precedence until the drink is removed from the coaster.

**Profile Sync**
- Profiles are created and edited in the Android app and synced to the ESP32 over BLE.
- The ESP32 stores the active profile list (up to 8 profiles) in non-volatile storage so that button cycling works even when the app is disconnected.

---

## 2 · Sensor Data

**Load Cell (HX711)**
- Raw output: 24-bit signed integer from HX711 ADC.
- Processed output: weight in grams (floating-point, 1 decimal place), computed by applying a stored calibration factor and tare offset.
- Sampling: periodic at 10 Hz (100 ms interval). Each sample is the average of 2–4 consecutive raw readings to filter noise.
- A **sip event** is detected when weight decreases by more than a configurable threshold (default 5 g) between two stable readings. The sip is attributed to the currently active drink profile.
- A **drink placed** event is detected when weight increases from near-zero to above 50 g.
- A **drink removed** event is detected when weight drops from above 50 g to near-zero. On removal, the active profile resets to the default "Water" profile.

**NFC Reader (MFRC522 / PN532)**
- Tag data: UID as a 4-, 7-, or 10-byte hex string (e.g., `A3:F2:01:8B`).
- Supported tag types: MIFARE Classic 1K/4K, NTAG213/215/216.
- Detection: polled periodically (every 250 ms) or triggered by interrupt (reader-dependent).
- On successful read, the UID is matched against the synced profile list on the ESP32. If a match is found, that profile becomes active immediately. If no match is found, the tag UID is forwarded to the Android app for the user to bind to a new or existing profile.
- A tag read produces a single event per placement — re-reads of the same UID are suppressed until the tag is removed and re-presented.

**Tactile Switch**
- Input: momentary normally-open push button, active-low with internal pull-up.
- Debounce window: 50 ms.
- Short press (< 1 s): cycle to the next drink profile in the synced list. LED briefly flashes the new profile's color.
- Long press (≥ 2 s): tare (zero) the load cell. LED shows single green flash to confirm.

---

## 3 · BLE Data Interface

The coaster operates as a BLE peripheral. The Android app is the central.

**Advertising**
- Device name: `CaffTrak-XXXX` (last 4 hex digits of ESP32 MAC).
- Advertising interval: 100 ms during pairing, 500 ms after connection established (for reconnect).

**Custom GATT Service** — UUID: `0000CAFF-0000-1000-8000-00805F9B34FB`

| Characteristic | UUID Suffix | Type | Size | Properties | Description |
|---|---|---|---|---|---|
| Weight | `0001` | float32 | 4 B | Read, Notify | Current weight in grams. |
| Sip Event | `0002` | struct | 9 B | Notify | Profile index (uint8) + timestamp (uint32, epoch s) + delta weight (float32, g). |
| NFC Tag | `0003` | bytes | 1–10 B | Read, Notify | Raw UID of last scanned tag. |
| LED Command | `0004` | struct | 5 B | Write | Mode (uint8) + R (uint8) + G (uint8) + B (uint8) + brightness (uint8). |
| Device Status | `0005` | bitfield | 1 B | Read, Notify | Bit 0: drink present. Bit 1: BLE connected. Bit 2: calibration mode. Bit 3: error. |
| Tare Command | `0006` | uint8 | 1 B | Write | Write `0x01` to trigger tare; `0x02` to enter calibration. |
| Active Profile | `0007` | uint8 | 1 B | Read, Notify, Write | Index of currently active drink profile. Write to select remotely; notifies on change (button cycle or NFC). |
| Profile Sync | `0008` | bytes | ≤ 128 B | Write | Serialized profile list pushed from app to ESP32 (up to 8 profiles). Stored to NVS on receipt. |

**Notification Behavior**
- Weight: notifies on change ≥1 g or at minimum 1 Hz while a drink is present.
- Sip Event: notifies once per detected sip, tagged with the active profile index.
- NFC Tag: notifies once per new tag placement.
- Active Profile: notifies on every profile change (button cycle, NFC auto-select, or app write).
- Device Status: notifies on any state bit change.

---

## 4 · Android App User Interface

**Screen 1 — Dashboard (main screen)**
- Live weight display (large numeric readout in grams/oz, user-selectable).
- Active drink profile name, color indicator, and caffeine concentration.
- Hydration progress bar: cumulative consumption vs. daily goal (user-configurable, default 2000 mL).
- Caffeine intake tracker: cumulative mg consumed today, derived from sip events × active profile's `caffeine_mg_per_mL`.
- Profile quick-switch: tap to cycle profiles (mirrors the physical button).
- Connection status indicator (BLE connected / disconnected / searching).
- Tare button (sends tare command over BLE).

**Screen 2 — History**
- Scrollable list of consumption events: timestamp, drink profile name, amount consumed (delta weight), caffeine contributed (mg).
- Daily/weekly summary totals for both hydration volume and caffeine intake.
- Filter by profile or date range.
- Data persisted locally in SQLite or Room database.

**Screen 3 — Drink Profiles**
- List of all user-defined profiles with name, caffeine concentration, assigned color, and NFC tag binding status.
- Add / edit / delete profiles.
- NFC bind flow: tap "Bind NFC Tag" → prompt user to place tag on coaster → capture UID → save mapping.
- The default "Water" profile is always listed and cannot be deleted (caffeine concentration and name are non-editable; color is editable).

**Screen 4 — LED Control**
- Color picker (hue/saturation/brightness wheel or RGB sliders).
- Pattern selector: solid, pulse, rainbow cycle, profile-mapped (LED automatically shows active profile's color).
- Brightness slider (0–255).
- Changes sent to coaster in real time via the LED Command characteristic.

**Screen 5 — Settings**
- Daily hydration goal (mL).
- Daily caffeine limit (mg, optional — triggers LED warning on coaster when approached).
- Weight unit toggle (grams / ounces).
- Sip detection threshold (g).
- Calibration wizard (step-by-step prompts to place known weight on coaster).
- About / device info.

---

## 5 · User-Initiated Operations

| Operation | Trigger | System Response |
|---|---|---|
| Cycle profile | Short button press or app quick-switch | Advance to next profile in synced list; LED flashes new profile's color; notify app of change. |
| Tare | Long button press or app tare button | Zero the load cell offset; confirm with single green LED flash. |
| Calibrate | App calibration wizard | Enter calibration mode (LED strip turns yellow); prompt user to place known weight; compute and store calibration factor; confirm with blue LED flash on completion. |
| Place drink | User sets cup on coaster | Detect weight increase → begin active tracking. Poll NFC: if tag found and mapped, auto-select profile; otherwise retain current profile (default "Water" if none selected). |
| Remove drink | User lifts cup off coaster | Detect weight drop to near-zero → log session summary → reset active profile to default "Water" → return to idle LED animation. |
| Scan NFC tag | User places tagged cup/sticker on coaster | Read UID → match against profile list → if matched, auto-select profile and flash profile color; if unmatched, forward UID to app for binding prompt. |
| Override NFC profile | Short button press after NFC auto-select | Manual selection overrides NFC; persists until drink removed. |
| Customize LEDs | User picks color/pattern in app | App writes LED Command characteristic → coaster updates strip immediately. |
| Bind NFC tag | App NFC bind flow | App prompts user → user places tag → coaster reads UID → app saves UID-to-profile mapping → syncs profile list to coaster. |
| View history | User opens History screen in app | App queries local database and renders consumption log with per-profile caffeine breakdown. |

---

## 6 · Background Operations

### Periodic Tasks

| Task | Interval | Description |
|---|---|---|
| Weight sampling | 100 ms (10 Hz) | Read HX711, apply calibration, update moving average, check for sip/place/remove events. Attribute sip events to active profile. |
| NFC polling | 250 ms (4 Hz) | Poll reader for tag presence; on new tag, match UID against local profile list and auto-select if matched. Suppress duplicate reads of same UID. |
| LED refresh | 20 ms (50 Hz) | Update LED strip frame buffer and push pixel data via hardware-timed driver. Reflect active profile color during tracking, or run idle/custom pattern. |
| BLE notify | 100–1000 ms | Send weight notification on change ≥1 g; heartbeat at 1 Hz minimum while drink is present. |

### Event-Driven Tasks

| Event | Source | Description |
|---|---|---|
| Button short press | GPIO interrupt | Debounce → cycle active profile → flash profile color on LED → notify app via Active Profile characteristic. |
| Button long press | GPIO interrupt | Debounce → execute tare → green LED flash → notify app. |
| BLE connect/disconnect | BLE stack callback | Update device status bitfield; on connect, push current profile state; on disconnect, continue local tracking and buffer events. |
| LED command received | BLE write callback | Parse mode/color/brightness and apply to LED controller immediately. |
| Tare command received | BLE write callback | Execute tare (same as button long press). |
| Profile change received | BLE write callback | Update active profile index; flash profile color on LED. |
| Profile sync received | BLE write callback | Deserialize profile list; store to NVS; update local profile array for button cycling and NFC matching. |
| Sip detected | Weight processing logic | Package sip event struct (including active profile index) and queue BLE notification. |
| NFC tag detected | NFC polling loop | Match UID against local profile list. If matched: set active profile, flash color, notify app. If unmatched: forward raw UID to app via NFC Tag characteristic. |
| Drink removed | Weight processing logic | Log session, reset active profile to default "Water", notify app. |

---

## 7 · Data Persistence and Synchronization

**On the coaster (ESP32):**
- Calibration factor and tare offset stored in non-volatile storage (NVS).
- Synced profile list (up to 8 profiles) stored in NVS — enables button cycling and NFC matching without an active BLE connection.
- Active profile index stored in RAM (resets to default on drink removal or power cycle).
- If BLE is disconnected, sip events (with profile index) are buffered (up to 32 entries) and flushed to the app upon reconnection.

**On the Android app:**
- Drink profiles (name, caffeine concentration, color, NFC UID binding) stored in local database.
- Consumption history stored in local database with timestamp, profile ID, delta weight, and computed caffeine (mg).
- Daily hydration goal, caffeine limit, and user preferences stored in SharedPreferences.
- Profile list synced to coaster on every edit and on each BLE connection.
- No cloud sync in initial version (future work).

---

## 8 · Error States and Recovery

| Condition | Detection | Response |
|---|---|---|
| HX711 not responding | No valid reading after 10 consecutive attempts | Set error bit in Device Status; LED strip shows red pulse; app displays sensor error. |
| NFC reader not responding | Initialization failure or repeated timeout | Set error bit; disable NFC polling; system continues to function with manual profile selection only; app indicates NFC unavailable. |
| BLE disconnection | Stack callback | Coaster continues local weight tracking, profile cycling, and event buffering; LED reverts to profile-mapped or default pattern; resumes streaming on reconnect. |
| Weight out of range | Reading < −10 g or > 2000 g | Discard reading; after 5 consecutive out-of-range, flag error and prompt recalibration. |
| Power brownout | ESP32 brownout detector | Reduce LED brightness to minimum; log brownout event; resume normal operation if voltage recovers. |
| Unmatched NFC tag | UID not in local profile list | Forward UID to app; app prompts user to bind tag to a profile or dismiss. System remains on current profile. |