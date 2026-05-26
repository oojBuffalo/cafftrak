# CaffTrak — Midterm Progress Report

**Date:** Mar 25, 2026 (Midterm Presentation Window: Mar 25–30)
**Sprint:** Sprint 2 — Midterm Integration (Complete)
**Commit Baseline:** `8942ac4` (Mar 23 — last commit before midterm presentations)

---

## 1. Executive Summary

CaffTrak enters the midterm demo with a **feature-complete firmware** and a **functional but incomplete Android app**. The ESP32 firmware implements all 8 GATT characteristics, sip detection, NFC profile matching, LED animations, button control, NVS persistence, and offline sip buffering. The Android app connects over BLE, displays live weight, auto-logs sips with caffeine tracking, and renders a decay-model dashboard — but drink profiles are hardcoded, and two of five planned tabs (Profiles, LED Control) do not exist yet.

The core demo path works end-to-end: place a drink on the coaster → the app shows live weight → take a sip → the app auto-logs the sip event with caffeine calculation → the history chart updates with decay modeling. Tare works from both the physical button and the app. Profile switching works via button and BLE. The firmware is ready for all remaining Sprint 3–5 features; the app is the bottleneck.

---

## 2. Firmware Status

The firmware is **feature-complete** per the BLE_INTERFACE.md spec. All modules are implemented and running as FreeRTOS tasks across dual cores.

### Module Summary

| Module | File | LOC | Status |
|--------|------|-----|--------|
| BLE Service | `ble_service.cpp` | 376 | All 8 GATT characteristics created with correct properties and write callbacks |
| Weight | `weight.cpp` | 260 | HX711 driver, 4-sample moving average, sip detection state machine, tare/calibration with NVS persistence |
| NFC | `nfc.cpp` | 125 | MFRC522 polling at 4 Hz, UID extraction (4/7/10-byte), debounce, profile matching |
| LEDs | `leds.cpp` | 266 | 4 base states (disconnected/idle/tracking/custom), 5 transient animations, 4 custom modes from CAF4 |
| Button | `button.cpp` | 107 | ISR on GPIO 27, 50 ms debounce, short press → profile cycle, long press → tare |
| Profiles | `profiles.cpp` | 227 | Up to 8 profiles, NVS persistence via JSON, CAF8 full-replace sync, NFC UID matching |
| Main | `main.cpp` | 215 | Boot sequence, 5 FreeRTOS tasks pinned to cores |
| Config | `config.h` | 155 | Pin assignments, thresholds, UUIDs, constants |

### FreeRTOS Architecture

| Task | Core | Priority | Rate | Stack |
|------|------|----------|------|-------|
| taskButton | 1 | 4 (highest) | 100 Hz | 2048 B |
| taskWeight | 1 | 3 | 10 Hz | 4096 B |
| taskNfc | 1 | 2 | 4 Hz | 4096 B |
| taskLed | 1 | 2 | 50 Hz | 2048 B |
| taskBleNotify | 0 | 1 | Event-driven | 4096 B |

Inter-task communication uses a FreeRTOS queue (depth 32) from Core 1 producers to Core 0 BLE notification dispatcher. No mutexes — lock-free by design.

### Offline Sip Buffering

32-event ring buffer stores sip events during BLE disconnection. On reconnect, events are flushed with 50 ms spacing to prevent BLE congestion.

### Firmware Gaps

- No ESP32 watchdog timer configured (task hang → device freeze until manual reboot)
- No BLE stack crash recovery (NimBLE failure → requires reboot)
- No sensor failure re-initialization (HX711/MFRC522 failure is permanent until reboot)
- No bounds checking on CAF4/CAF8 write payloads

---

## 3. Android App Status

**14 Java source files, ~2,100 lines total. 3 of 5 planned tabs implemented.**

### BLE Layer — Operational

The app uses Nordic BLE Library 2.7.4 and implements the BLE_INTERFACE.md connect sequence:

1. Scan for `CaffTrak-XXXX` devices
2. Connect with retry(3, 200ms) + autoConnect
3. Discover service, cache all 8 characteristics (CAF1–CAF8)
4. Subscribe to notifications: CAF1 (weight), CAF2 (sip event), CAF3 (NFC tag), CAF5 (device status), CAF7 (active profile)
5. Initial reads: CAF5, CAF7, CAF1
6. Request MTU 64

Write methods implemented: `writeTare()` (CAF6), `writeActiveProfile()` (CAF7), `writeProfileSync()` (CAF8).

### Data Persistence — Partially Implemented

- **Room database:** `cafftrak_database` with `SipEvent` entity only
- **SipEventDao:** insert, getAll, getEventsSince, getTotalCaffeineSince, getCountSince, deleteAll
- **SipEventRepository:** Async wrapper with ExecutorService
- **Profile entity:** Does NOT exist — profiles are hardcoded arrays in `CaffTrakBleService.java`:
  ```java
  private String[] profileNames = {"Water", "Coffee", "Tea", "Soda", "Energy", "Custom", "Custom", "Custom"};
  private float[] profileCaffeineMgPerMl = {0.0f, 0.4f, 0.15f, 0.096f, 0.32f, 0.0f, 0.0f, 0.0f};
  ```

### Feature Status

| Feature | Status | Notes |
|---------|--------|-------|
| Live weight display (CAF1) | Working | Dashboard shows real-time weight from BLE notifications |
| Sip auto-logging (CAF2) | Working | BLE notification → Room insert with wall-clock timestamp + caffeine calc |
| NFC tag events (CAF3) | Subscribed, unused | Callback fires, LiveData exposed, but no UI consumes it |
| LED control (CAF4) | Not implemented | Characteristic cached but no write method or UI |
| Device status (CAF5) | Parsed, not displayed | Bitfield decoded (drink present, calibrating, error) but no UI indicator |
| Tare (CAF6) | Working | Dashboard button sends 0x01 to coaster |
| Active profile (CAF7) | Working | Bidirectional — app writes index, firmware notifies on change |
| Profile sync (CAF8) | Not functional | `writeProfileSync()` method exists but is never called with real data |
| Caffeine decay model | Working | Exponential decay with configurable half-life (4/5/6h) |
| History chart | Working | LineChart showing 24h decay curve + sip event list |
| Settings | Working | Daily limit, decay sensitivity, bedtime cutoff, clear data |
| Connect/scan UX | Working | Scan button with timeout, connection status indicator dot |

### Tabs Implemented

| Tab | Fragment | Status |
|-----|----------|--------|
| Dashboard | `DashboardFragment.java` | Complete — gauge, weight, tare, profile, status |
| History | `HistoryFragment.java` | Complete — chart, sip log, daily stats |
| Settings | `SettingsFragment.java` | Complete — preferences, clear data |
| Profiles | Not created | Missing — no fragment, no tab in bottom nav |
| LED Control | Not created | Missing — no fragment, no tab in bottom nav |

### Dead Code

- `DrinkEntry.java` — Obsolete data class, superseded by `SipEvent` Room entity
- `DrinkLogAdapter.java` — Obsolete RecyclerView adapter, superseded by `SipEventAdapter`

---

## 4. BLE Interface Compliance Matrix

| Char | Spec | Firmware | App | End-to-End |
|------|------|----------|-----|------------|
| CAF1 Weight | R + Notify, 4B float32 | All correct | Subscribe + read + display | **Working** |
| CAF2 Sip Event | Notify, 9B | Fires on sip detection | Subscribe + parse + Room insert | **Working** |
| CAF3 NFC Tag | R + Notify, 1-10B | Fires on new tag | Subscribe + parse → LiveData | **Infrastructure only** (no UI) |
| CAF4 LED Command | Write, 5B | Callback parses mode+RGB+brightness | Char cached, no write method | **Not working** |
| CAF5 Device Status | R + Notify, 1B | Sends status bits on change | Subscribe + parse bitfield | **Parsed, not displayed** |
| CAF6 Tare/Cal | Write, 1-5B | Tare + full calibration workflow | `writeTare()` (0x01 only) | **Tare works**, calibration wizard missing |
| CAF7 Active Profile | R + W + Notify, 1B | Full read/write/notify | Write + subscribe + display | **Working** |
| CAF8 Profile Sync | Write w/ Response, JSON | Full parse + NVS persist | Method exists, never called | **Not functional** |

---

## 5. Integration Status

### What Works End-to-End

1. **Weight tracking:** Coaster → BLE notification → app dashboard (live, ~1 Hz heartbeat)
2. **Sip detection & logging:** Weight drop > 5 g → firmware fires CAF2 → app auto-logs with caffeine calc → persists to Room → updates dashboard gauge + history chart
3. **Tare:** App button OR long press physical button → zero offset → NVS persist
4. **Profile cycling:** Physical button short press → cycles profile index → firmware notifies → app updates display
5. **Active profile selection:** App writes CAF7 → firmware updates active profile → LED color changes
6. **Offline sip buffering:** Disconnect → firmware buffers sips → reconnect → app receives burst of catch-up events
7. **Caffeine decay visualization:** Dashboard gauge + history chart model exponential decay with configurable half-life

### What Does NOT Work End-to-End

1. **Profile management:** No CRUD — profiles are hardcoded in app, never synced to coaster via CAF8
2. **NFC tag binding:** Firmware detects tags and matches UIDs, but app has no UI to bind tags to profiles
3. **LED control:** Firmware accepts CAF4 commands, but app can't send them
4. **Calibration wizard:** Firmware supports full CAF6 workflow (enter/confirm/cancel), but app only sends tare (0x01)
5. **Device status display:** Firmware sends status bits, app parses but doesn't show drink-present/error/calibrating indicators

---

## 6. Remaining Work

### Sprint 3 (Apr 1–7): Profiles + Sync

- Profile Room entity, DAO, repository
- Profile management UI (fragment, add/edit/delete dialog)
- Add Profiles tab to bottom navigation
- Wire CAF8 sync to fire on every profile change
- Replace hardcoded profile arrays with Room-backed dynamic profiles
- Caffeine attribution using active profile concentration from DB

### Sprint 4 (Apr 8–14): NFC + LED + Calibration

- NFC tag binding UI (capture CAF3 UID, assign to profile, re-sync CAF8)
- LED control fragment (mode/color/brightness → CAF4 write)
- Calibration wizard (guided CAF6 flow: tare → place weight → confirm/cancel)
- Add LED Control tab to bottom navigation

### Sprint 5 (Apr 15–24): Final Hardening

- BLE reconnect resilience
- Device status display (drink-present indicator, error states)
- Disconnect-during-sync recovery
- Dead code cleanup
- Presentation rehearsal and demo script

### Final Presentation: Apr 19–24
### Final Report: May 2
