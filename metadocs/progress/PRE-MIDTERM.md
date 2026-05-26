# CaffTrak Software vs. Firmware Compatibility Analysis

This document provides an analysis of the compatibility and overall feature set between the ESP32 firmware and the Android App Prototype in their current state.

## 1. Overall Feature Set & Completion Status

**Firmware (ESP32):**
- **Almost Feature-Complete:** The firmware implements the full BLE GATT server (CAF1 through CAF8).
- **Subsystems Active:** Weight reading, NFC polling, LED state machine, button debounce, and Profile management are all integrated and running as FreeRTOS tasks.
- **Offline Mode:** Logic for offline sip buffering and syncing on reconnect is implemented.

**Android App Prototype:**
- **Incomplete / Prototyping Phase:** The app has the UI shell (Dashboard, History, Settings) but relies on in-memory dummy data instead of a Room database.
- **Missing Tabs:** Only 3 of the 5 planned tabs exist. The "Profiles" and "LED Control" fragments are completely missing.
- **BLE Implementation is Minimal:** It successfully connects and reads the real-time weight (CAF1) and can send Tare/Calibration commands (CAF6), but ignores all other coaster events.

## 2. Parts Not Yet Completed

**App-Side Missing Features:**
- **Room Database:** Drink logging is kept in a temporary array list. It resets on app restart.
- **Sip Event Handling (CAF2):** The app does not subscribe to or process sip notifications from the coaster. It only logs drinks manually via the "Log Drink" button.
- **NFC Tag Provisioning (CAF3):** No UI or BLE listener to capture a new NFC tag scan and assign it to a beverage profile.
- **LED Control (CAF4):** No UI to pick custom colors or set coaster modes.
- **Device Status Tracking (CAF5):** App does not display hardware error states or confirm "Drink Present" status.
- **Profile Synchronization (CAF8 & CAF7):** The app has no concept of "Profiles" yet—only simple settings for "coffee/tea" caffeine amounts. It does not serialize drink data to JSON or push it to the coaster.

## 3. Currently Conflicting Parts / Integration Gaps

- **Connection Sequence Mismatch:** 
  - *Spec:* App must discover all 8 characteristics, subscribe to 5 of them, read initial states, and write the complete Profile JSON.
  - *Current Reality:* The app only checks for and subscribes to CAF1 (Weight) and sets up CAF6.
- **Data Source of Truth is Broken:** 
  - *Spec:* The app is the authoritative source for Drink Profiles and must send them to the coaster so it knows how to calculate caffeine mg/mL for sips. 
  - *Current Reality:* The app doesn't send profiles. When the coaster detects a sip, it likely uses uninitialized or default profile data, and sends a CAF2 event that the app subsequently ignores.
- **Manual vs Automatic Logging:** The app currently relies on a Bottom Sheet to manually input drinks. It lacks the logic to ingest the `delta_g` from a CAF2 sip event, match it against an active profile's concentration, and insert it into the history graph automatically.

## 4. Reference Documentation (Sources of Truth)

This analysis relies on the following design documents as the definitive "source of truth" for the system's intended behavior and architecture:

- **`metadocs/BLE_INTERFACE.md`**: Defines the contract between the app and the firmware. It is referenced to evaluate the expected GATT characteristics (`CAF1` through `CAF8`), payloads, connection sequence, and data flow. It specifies the app as the authoritative source for profiles and wall-clock time.
- **`metadocs/FIRMWARE.md`**: Outlines the target ESP32 firmware architecture (modules, FreeRTOS tasks, state machines). It is referenced to verify that the firmware correctly implements the multi-tasking design (sensor polling, inter-core queues, and offline event buffering).
- **`metadocs/SOFTWARE.md`**: Details the intended Android application architecture (MVVM, Room database, Nordic BLE layer). It is referenced to highlight the missing components in the current prototype, such as the persistent local database and the missing UI fragments (Profiles and LED Control).
- **`CLAUDE.md`**: Outlines the project overview, dual-system architecture context, key conventions (e.g., BLE UUID formats, "Index 0 is always Water"), and notes that the app is currently a prototype.