# CaffTrak Smart Coaster — System Integration

**ECE 5466 · Spring 2026 · Phase 5: System Integration**

---

## 1 · Purpose

This document defines how the individually designed components are assembled, tested, and refined into a working system. The core principle from the course design methodology is: **test individual components first, then integrate incrementally**. Many bugs only surface during integration, so the plan accounts for multiple iterations back through earlier design phases.

---

## 2 · Integration Philosophy

```
┌───────────┐     ┌───────────┐     ┌───────────┐
│ Component │     │ Pairwise  │     │  Full     │
│ Unit Tests│────▶│ Integration│───▶│  System   │
│           │     │ Tests     │     │  Tests    │
└───────────┘     └───────────┘     └───────────┘
       │                │                  │
       │                │                  │
       ▼                ▼                  ▼
  Fix component    Revise wiring,     Revise architecture,
  code/config      protocols,         specifications,
                   task priorities    or requirements
```

Each component is verified in isolation before it interacts with anything else. Integration proceeds in a deliberate order — starting with the lowest-risk, highest-dependency components (power, MCU boot, serial debug) and building outward to peripherals and finally BLE + Android. At every stage, the team should be prepared to step back to an earlier phase if a fundamental assumption proves wrong.

---

## 3 · Component Unit Tests

These tests validate each hardware peripheral and firmware module independently, before any cross-module wiring. Each test is a standalone Arduino sketch or minimal Android project.

### 3.1 · Hardware Unit Tests

| # | Component | Test Sketch | Pass Criteria | Equipment Needed |
|---|---|---|---|---|
| H1 | ESP32 Boot | Blink LED on GPIO 2 | Onboard LED blinks at 1 Hz | USB cable, serial monitor |
| H2 | Serial Debug | `Serial.println("hello")` at 115200 | Output visible in PlatformIO monitor | USB cable |
| H3 | HX711 + Load Cell | Read raw values, print to serial | Stable baseline ±50 counts; value changes proportionally when pressing load cell | HX711 wired to GPIO 16/17, load cell connected |
| H4 | HX711 Calibration | Place known weight (e.g., 200g phone), compute cal factor | Reported weight within ±2g of known weight after calibration | Known reference weight |
| H5 | MFRC522 Init | Call `PCD_Init()`, read version register | Version register returns `0x91` or `0x92`; serial prints "MFRC522 ready" | MFRC522 wired to VSPI bus |
| H6 | MFRC522 Tag Read | Poll for tag, print UID to serial | UID printed within 500 ms of tag placement; consistent across 10 reads | NTAG213 sticker |
| H7 | WS2812B Basic | FastLED: set all 12 LEDs to red, green, blue in sequence | All LEDs illuminate correct color; no flickering or wrong-color pixels | Strip wired to GPIO 4 with 330Ω resistor, 1000µF cap |
| H8 | WS2812B Patterns | Run breathe animation for 30s | Smooth sine-wave brightness; no glitches or freezes | Same as H7 |
| H9 | Button Debounce | Print press events to serial with timestamps | One event per physical press; no double-fires; short/long correctly classified | Button wired to GPIO 27 |
| H10 | Power Budget | Run all peripherals simultaneously, measure current | Total draw ≤ 900 mA at 5V; no brownout resets over 10 min | USB current meter or bench supply with ammeter |

### 3.2 · Firmware Module Unit Tests

| # | Module | Test Method | Pass Criteria |
|---|---|---|---|
| S1 | `weight.cpp` | Feed known raw values, verify filtered output and sip detection | Moving average outputs correct value; sip event fires when delta > threshold; no false positives on stable weight |
| S2 | `nfc.cpp` | Present same tag 10×, verify single event; present different tag, verify new event | Duplicate suppression works; new UIDs trigger callback |
| S3 | `profiles.cpp` | Serialize 4 profiles to JSON → write to NVS → reboot → deserialize | All fields survive round-trip; default Water profile always present |
| S4 | `leds.cpp` | Trigger each pattern programmatically, visually verify | All 10 patterns render correctly; transient animations return to base state |
| S5 | `ble_service.cpp` | Use nRF Connect app to discover service, read/write/subscribe | All 8 characteristics visible; weight notifies on subscribe; LED write changes LEDs; profile sync stores to NVS |
| S6 | `button.cpp` | Rapid-fire 20 presses in 10s; hold for 3s | All short presses counted (no missed events); long press fires exactly once at 2s mark |

### 3.3 · Android Unit Tests

| # | Module | Test Method | Pass Criteria |
|---|---|---|---|
| A1 | Room Database | Instrumented test: insert/query/delete profiles and sip events | All CRUD operations succeed; LiveData emits updates; foreign key enforced |
| A2 | BLE Scan | Install app, scan for BLE devices | CaffTrak device appears in scan results within 5s |
| A3 | BLE Connect | Connect to ESP32 using nRF Connect first, then with CaffTrak app | GATT service discovered; all 8 characteristics found; notifications arrive |
| A4 | UI Navigation | Launch app, tap each bottom tab | All 5 fragments load without crash; back button behavior correct |
| A5 | Profile CRUD | Add, edit, delete profiles in app | Room database reflects changes; list updates in real time via LiveData |
| A6 | Settings Persistence | Set hydration goal to 3000 mL, kill app, relaunch | SharedPreferences retains value |

---

## 4 · Integration Order

Integration proceeds in 7 stages. Each stage builds on the previous one and has a clear checkpoint before moving forward.

```
Stage 1          Stage 2          Stage 3          Stage 4
ESP32 +          + HX711          + MFRC522        + WS2812B
Serial           Load Cell        NFC Reader       LED Strip
Debug            Weight readings  Tag UIDs         Patterns
                 to serial        to serial        react to
                                                   weight/NFC

     │                │                │                │
     ▼                ▼                ▼                ▼
 Checkpoint:      Checkpoint:      Checkpoint:     Checkpoint:
 Boot, GPIO,      Tare, cal,       UID read,       All patterns
 serial OK        sip detect       dedup OK        render, no
                  on serial                        flicker under
                                                   sensor load


Stage 5          Stage 6          Stage 7
+ BLE GATT       + Android        Full System
NimBLE server    App connects,    End-to-end:
advertise,       reads weight,    place drink →
notify weight    shows profile    NFC auto-select →
+ nRF Connect    on dashboard     sip detection →
verification                      app history →
                                  LED feedback →
                                  calibration wizard

     │                │                │
     ▼                ▼                ▼
 Checkpoint:      Checkpoint:      Checkpoint:
 nRF Connect      App dashboard    All FR and NFR
 sees all 8       live weight,     verified per
 characteristics  profile switch,  acceptance
 read/write/      tare from app    test matrix
 notify work      works
```

### Stage Details

**Stage 1 — ESP32 Baseline (tests H1, H2)**
Wire power only (USB cable). Flash blink sketch. Verify serial monitor output. This confirms the toolchain, board selection, and USB-serial bridge all work. Estimated time: 1 hour.

**Stage 2 — Weight Subsystem (tests H3, H4, S1)**
Wire HX711 + YZC-133 per WIRING.md. Flash weight test sketch. Verify raw readings on serial. Run calibration with known weight. Place/remove a cup repeatedly — verify sip/place/remove detection logs on serial. Estimated time: 3–4 hours (calibration tuning may take iterations).

*Likely issues:* Noisy readings (increase averaging window), creep (check mounting), wrong wiring colors (verify with multimeter). If the HX711 does not respond at all, check DOUT/SCK pin assignments and that RATE pin is tied HIGH.

**Stage 3 — NFC Subsystem (tests H5, H6, S2)**
Wire MFRC522 to VSPI bus per WIRING.md. Flash NFC test sketch. Verify init succeeds (version register). Scan NTAG213 tags — verify UIDs on serial. Test duplicate suppression (hold tag in place for 5s, expect single event). Estimated time: 2 hours.

*Likely issues:* SPI conflict if VSPI is misconfigured (double-check SS = GPIO 5, not GPIO 15). If the reader does not init, try a second module (cheap MFRC522 boards have a ~5% DOA rate). If read range is too short (<10 mm), the antenna trace on the module may be damaged — swap module or switch to PN532.

**Stage 4 — LED Subsystem (tests H7, H8, S4)**
Wire WS2812B strip per WIRING.md (GPIO 4, 330Ω resistor, 1000µF cap). Flash LED test sketch. Cycle through all 10 patterns. Then integrate LED reactions to weight and NFC events (e.g., sip flash triggers when weight module detects sip). Estimated time: 2–3 hours.

*Likely issues:* First LED pixel garbled (data line ringing — ensure 330Ω resistor is close to strip). Random color corruption (interrupt conflict — confirm FastLED is using RMT, not bit-bang). If LEDs don't light at all, check 5V rail with multimeter under load.

**Stage 5 — BLE Subsystem (tests S5)**
Flash full firmware with NimBLE GATT server. Use the **nRF Connect** mobile app (not CaffTrak app) to verify:
- Service `0x0000CAFF-...` is discoverable
- All 8 characteristics are present with correct properties
- Subscribe to Weight characteristic → notifications arrive at ~1 Hz
- Write to LED Command characteristic → LEDs change
- Write to Tare Command → weight resets
- Write to Active Profile → profile index changes
- Write to Profile Sync → JSON blob stores to NVS (reboot and re-read to confirm)

This stage deliberately uses nRF Connect instead of the CaffTrak app, so any BLE issues are isolated to the firmware — not entangled with Android app bugs. Estimated time: 4–6 hours (NimBLE configuration and characteristic debugging).

*Likely issues:* BLE advertising not visible (check `NimBLEDevice::init()` call and TX power). Notifications not received (verify client subscribes to CCCD — nRF Connect has a toggle for this). Write callbacks not firing (check NimBLE callback class registration). Flash overflow (NimBLE + FastLED + MFRC522 may exceed default partition — switch to `min_spiffs` partition scheme if needed).

**Stage 6 — Android App Integration (tests A1–A6)**
Deploy CaffTrak app to Android device. Connect to coaster. Verify:
- Dashboard shows live weight
- Active profile name/color matches coaster state
- Tare button works
- Profile cycle (app and button) stays in sync
- Profile edit → BLE sync → ESP32 NVS update
- History records sip events with correct profile, timestamp, and caffeine
- LED Control screen changes coaster LEDs in real time

Estimated time: 6–8 hours (Android BLE integration is historically the most bug-prone stage).

*Likely issues:* Connection drops (Nordic BLE library's auto-reconnect should handle this; increase connection timeout if needed). Notification data parsing errors (byte order mismatch — verify little-endian on both sides). Profile sync payload exceeds MTU (request MTU 64+ in BleManager init; Nordic library handles chunking). UI doesn't update (ensure LiveData observation happens in `onViewCreated`, not `onCreate`).

**Stage 7 — Full System Validation (acceptance tests, Section 5)**
Run the complete acceptance test matrix with all components connected and the app running. This is the dress rehearsal for the demo. Estimated time: 4–6 hours of structured testing + ad-hoc exploratory testing.

---

## 5 · Acceptance Test Matrix

These tests validate the system against the functional and non-functional requirements from Phase 1.

### 5.1 · Functional Requirements

| Test ID | Requirement | Test Procedure | Pass Criteria |
|---|---|---|---|
| FT-1 | FR-1 Weight Tracking | Place 350g cup on coaster. Observe app dashboard. Take 3 sips (~30g each). | App shows weight within ±2g of actual. Three sip events logged in history with correct deltas. |
| FT-2 | FR-2 Tare | Place empty cup (~50g). Short-press button. App shows ~0g. Take sip. | Weight resets to near-zero after tare. Sip correctly detected from new baseline. |
| FT-3 | FR-2 Calibration | Run calibration wizard from Settings. Use 200g reference weight. | Post-calibration reading within ±1g of reference. Persists across reboot. |
| FT-4 | FR-3 NFC Identification | Place NFC-tagged cup on coaster. | App switches to correct profile within 1s. LED strip shows profile color. |
| FT-5 | FR-4 LED Feedback | Observe LEDs through idle → place drink → sip → remove → error states. | Each pattern matches specification (colors, timing, transitions). |
| FT-6 | FR-5 BLE Communication | Monitor all 8 characteristics via nRF Connect while performing operations. | All notifications fire; all writes take effect; no missed events over 5-minute session. |
| FT-7 | FR-6 Android App | Walk through every app screen; perform all operations. | All screens render correctly; all buttons/controls functional; no crashes over 15-minute session. |
| FT-8 | FR-7 Button Modes | Short-press 5× (cycle profiles); long-press 1× (tare). | Profiles cycle in order; LED confirms each switch; tare zeros weight. No mis-classifications. |
| FT-9 | FR-8 Profile Sync | Edit profile in app (change name and caffeine). Reboot ESP32. Short-press button to cycle. | Edited profile appears with new name. NVS persisted correctly across reboot. |

### 5.2 · Non-Functional Requirements

| Test ID | Requirement | Test Procedure | Pass Criteria |
|---|---|---|---|
| NT-1 | NFR-1 Sampling Rate | Log weight timestamps to serial for 60s. | Average interval ≤ 105 ms (≥9.5 Hz effective). No gaps > 200 ms. |
| NT-2 | NFR-2 LED Timing | Run LED pattern while BLE is actively streaming. Observe for 5 min. | No visible flicker, color corruption, or dropped frames. |
| NT-3 | NFR-3 Power | Measure 5V rail voltage under full load (LEDs at 50%, BLE streaming, sensors polling). | Voltage stays ≥ 4.75V. No brownout resets. |
| NT-4 | NFR-4 Accuracy | Measure 10 known weights (50g, 100g, ... 500g). Record app readings. | All readings within ±1g of actual. |
| NT-5 | NFR-5 BLE Latency | Place weight on load cell, start stopwatch, stop when app updates. Repeat 10×. | Average latency < 800 ms. No individual measurement > 1.5s. |
| NT-6 | NFR-6 Footprint | Measure assembled coaster with calipers. | Fits within 150 × 150 × 30 mm. |
| NT-7 | NFR-7 Cost | Sum actual purchase receipts. | Total ≤ $40. |
| NT-8 | NFR-8 Reliability | Leave system running on desk for 8 hours (simulate workday). Check every hour. | No crashes, resets, or memory leaks. Weight drift ≤ 2g. BLE stays connected (or auto-reconnects within 10s). |
| NT-9 | NFR-9 Safety | Inspect enclosure. Attempt to touch high-current traces. | No exposed conductors on top surface. 5V input protected by USB current limiting. |

### 5.3 · Edge Case Tests

| Test ID | Scenario | Expected Behavior |
|---|---|---|
| ET-1 | BLE disconnect during active tracking | Coaster continues tracking. LEDs switch to disconnected pattern. Sip events buffered. Flushed on reconnect. |
| ET-2 | Rapid sips (3 sips in 10s) | All 3 sips detected and logged individually (no merging or dropping). |
| ET-3 | Unknown NFC tag | UID forwarded to app. App shows "Unknown tag — bind to a profile?" prompt. System stays on current profile. |
| ET-4 | Remove drink mid-sip | Weight drop below REMOVE_THRESHOLD triggers drink-removed event. Session ends. No crash or stuck state. |
| ET-5 | NFC tag stays on coaster for 5 minutes | Single NFC event. No repeated profile switches or UID floods. |
| ET-6 | App force-killed and relaunched | Service reconnects. Dashboard resumes live data. History intact from Room. |
| ET-7 | Reboot ESP32 with drink on coaster | Boot sequence re-tares (weight reads as uncalibrated until tare). User must tare manually or via app. LED shows idle until BLE reconnects. |
| ET-8 | 8 profiles synced, cycle through all via button | Button cycles 0→1→2→...→7→0. Each switch flashes correct color. Active Profile BLE notification fires each time. |
| ET-9 | Place heavy object (>1 kg) on coaster | Weight reads up to 1 kg normally. Above 1 kg, value exceeds rated range — may be inaccurate but no crash. Above 2 kg, out-of-range error triggers. |
| ET-10 | Power cycle during NVS write | NVS write is atomic per key (ESP32 NVS library). On reboot, either old or new value is present — no corruption. |

---

## 6 · Sprint Schedule

Today is **March 4, 2026**. Key deadlines:

| Milestone | Date | Days Away |
|---|---|---|
| Midterm Presentation / Demo | Mar 24 | 20 days |
| Final Presentation / Demo | Apr 19 | 46 days |
| Final Report | May 2 | 59 days |

### Sprint Plan

```
Week 1 (Mar 4–10)        COMPONENT UNIT TESTING
─────────────────────────────────────────────────
 Mon–Wed: Stages 1–2 (ESP32 boot, HX711 + load cell)
 Thu–Fri: Stage 3 (MFRC522 NFC reader)
 Sat–Sun: Stage 4 (WS2812B LED strip)
 
 Deliverable: All hardware unit tests (H1–H10) passing.
 Team split: Member A → weight, Member B → NFC, Member C → LEDs


Week 2 (Mar 11–17)       BLE + FIRMWARE INTEGRATION
─────────────────────────────────────────────────
 Mon–Wed: Stage 5 (NimBLE GATT server, verify with nRF Connect)
 Thu–Fri: Integrate all sensor modules into single firmware
          (weight + NFC + LED + button + BLE all running concurrently)
 Sat–Sun: Firmware module tests (S1–S6), fix concurrency bugs
 
 Deliverable: Standalone firmware with all sensors, LEDs, BLE.
              Verified end-to-end via nRF Connect.
 Team split: Member A → BLE/firmware, Members B+C → start Android app


Week 3 (Mar 18–23)       ANDROID APP + MIDTERM PREP
─────────────────────────────────────────────────
 Mon–Tue: Stage 6 (Android app connects, dashboard shows live weight)
 Wed–Thu: Profile management + LED control in app
          Integration tests for sip → history pipeline
 Fri:     Stage 7 partial — run acceptance tests FT-1 through FT-5
 Sat:     Bug fixes and polish for demo
 Sun:     Rehearse midterm presentation (slides + live demo)
 
 Deliverable: Working demo for midterm (partial system OK).
 Minimum demo capability:
   - Place drink on coaster → weight appears in app
   - Take a sip → sip event logged
   - NFC tag → profile auto-select
   - Button tare → weight resets
   - LEDs react to events
 Team split: All hands on integration and demo prep


─── MIDTERM DEMO: March 24 ───────────────────────


Week 4 (Mar 25–31)       POST-MIDTERM ITERATION
─────────────────────────────────────────────────
 Mon: Debrief — catalog all midterm feedback and known bugs
 Tue–Wed: Fix critical bugs identified during midterm demo
 Thu–Fri: Implement features deferred for midterm:
          - History screen (charts, filters)
          - Calibration wizard
          - Caffeine tracking and warning LED
          - Sip event buffering during BLE disconnect
 Sat–Sun: Settings screen, edge case handling
 
 Deliverable: Feature-complete app and firmware.
 Team split: Member A → firmware fixes, Member B → app features,
             Member C → enclosure prototype


Week 5 (Apr 1–7)         ROBUSTNESS + ENCLOSURE
─────────────────────────────────────────────────
 Mon–Wed: Full acceptance test matrix (FT-1 through FT-9, NT-1 through NT-9)
          Log all failures, triage, fix
 Thu–Fri: Edge case tests (ET-1 through ET-10)
 Sat–Sun: Enclosure assembly (load cell mounting, wire routing, button access)
          8-hour reliability test (NT-8)
 
 Deliverable: All acceptance tests passing. Enclosure assembled.
 Team split: All hands on testing and enclosure


Week 6 (Apr 8–14)        POLISH + FINAL PREP
─────────────────────────────────────────────────
 Mon–Tue: Performance tuning (BLE latency, sampling rate, LED smoothness)
 Wed–Thu: UI polish (app colors, icons, error messages, loading states)
 Fri:     Final round of acceptance testing on assembled enclosure
 Sat:     Record backup demo video (in case live demo has issues)
 Sun:     Rehearse final presentation (slides + live demo + Q&A prep)
 
 Deliverable: Demo-ready system. Backup video. Presentation slides.
 Team split: Member A → firmware tuning, Member B → app polish,
             Member C → presentation slides + video


─── FINAL DEMO: April 19 ─────────────────────────


Week 7 (Apr 20–27)       FINAL REPORT WRITING
─────────────────────────────────────────────────
 Mon–Tue: Outline report. Assign sections.
 Wed–Thu: Draft sections:
          - Member A: System architecture, firmware design, BLE protocol
          - Member B: Android app design, UI, data layer
          - Member C: Requirements, specifications, hardware design, testing results
 Fri–Sat: Peer review all sections. Integrate.
 Sun:     Add diagrams, photos, screenshots. Final polish.
 
 Deliverable: Draft report.


Week 8 (Apr 28–May 2)    REPORT FINALIZATION
─────────────────────────────────────────────────
 Mon–Tue: Revise based on peer review. Add experimental results section.
 Wed:     Final proofread. Format check.
 Thu:     Submit final report.
 
 Deliverable: Final report submitted by May 2, 6 PM.


─── FINAL REPORT DUE: May 2 ──────────────────────
```

---

## 7 · Risk Register

| # | Risk | Likelihood | Impact | Mitigation | Contingency |
|---|---|---|---|---|---|
| R1 | HX711 noise prevents ±1g accuracy | Medium | High | Increase averaging window to 8 samples; add low-pass filter in firmware; ensure solid load cell mounting | Accept ±2g accuracy; document in report as known limitation |
| R2 | MFRC522 read range too short for through-platform NFC | Medium | Medium | Test with antenna flush against coaster surface; try thinner top plate material | Swap to PN532 module (~$8, better range); or move NFC reader to top surface |
| R3 | BLE + FastLED timing conflict (LED corruption during BLE events) | Medium | Medium | FastLED uses RMT (hardware-timed, not CPU-dependent); pin BLE to Core 0 and LEDs to Core 1 | Reduce LED count to 8; lower refresh rate to 30 Hz; disable LED animation during BLE transfers |
| R4 | Android BLE connection instability | High | High | Use Nordic BLE Library (handles retry, reconnect, MTU negotiation); test on multiple phone models | Implement manual reconnect button in app; buffer all events locally; support offline-first workflow |
| R5 | ESP32 flash overflow with all libraries | Low | High | NimBLE is ~100 KB smaller than Bluedroid; use `min_spiffs` partition (1.9 MB app) if needed | Remove ArduinoJson, use manual JSON formatting; strip unused FastLED features via `#define` |
| R6 | Profile sync exceeds BLE characteristic limit | Medium | Low | Keep JSON compact (short keys, no whitespace); Nordic BLE library handles Long Write automatically | Split into 2 writes if needed; or reduce MAX_PROFILES to 4 |
| R7 | Load cell drift over long sessions (>2g in 8 hours) | Medium | Medium | Use temperature-compensated averaging; periodic auto-tare when weight near zero and stable for 5 min | Prompt user to re-tare via app notification after 4 hours |
| R8 | Enclosure does not fit 150×150×30 mm constraint | Low | Low | Design enclosure in CAD first; verify load cell + PCB stack-up height before cutting/printing | Relax height to 35 mm; document deviation in report |
| R9 | Midterm demo fails (live demo malfunction) | Medium | Medium | Have backup demo video recorded in advance; rehearse demo flow 3× before presentation | Show video; explain what went wrong and how it will be fixed for final |
| R10 | Team member availability conflict | Low | Medium | Weekly team meetings (fixed time); shared Git repo; clear task ownership per sprint | Redistribute tasks; escalate to instructor if sustained |

---

## 8 · Iteration Triggers

The design methodology expects revisions to earlier phases. These are the specific conditions that trigger a step-back:

| Trigger | Affected Phase | Action |
|---|---|---|
| HX711 cannot achieve ±1g accuracy after tuning | Requirements (NFR-4) | Relax accuracy spec to ±2g; document rationale |
| MFRC522 replaced with PN532 | Component Design (1.4) | Update COMPONENT_DESIGN.md, WIRING.md pin assignments; re-run Stage 3 tests |
| BLE characteristic payload too large | Specification (Section 3) | Redesign profile sync protocol (split into per-profile writes instead of batch) |
| Load cell mounting causes instability | Architecture (HW block diagram) | Add rubber isolation feet; revise enclosure design; potentially switch to different load cell form factor |
| ESP32 flash overflow | Component Design (2.1) | Switch partition scheme; replace Bluedroid with NimBLE (already done); strip unused library features |
| Android BLE library doesn't support needed operation | Component Design (2.3) | Fall back to raw Android BLE API for that specific operation; wrap in try/catch |
| Sip detection generates false positives | Specification (Section 2) | Increase STABLE_WINDOW_MS; add hysteresis band; re-tune thresholds empirically |
| LED strip draws too much current (brownout) | Requirements (NFR-3), Architecture | Cap brightness to 30% in firmware; use fewer LEDs; or upgrade to 3A power supply |

---

## 9 · Demo Plans

### 9.1 · Midterm Demo (March 24)

**Goal:** Demonstrate core end-to-end functionality. Partial system is acceptable.

**Demo Script (6 minutes):**

```
1. [0:00] Show coaster powered on. LEDs in idle breathe pattern.
         App on phone shows "CaffTrak" dashboard, connected.

2. [0:30] Place empty mug on coaster.
         LEDs switch to default Water profile color (blue).
         App shows live weight (~200g for empty mug).

3. [1:00] Short-press button to cycle to "Coffee" profile.
         LEDs flash brown/amber (Coffee color).
         App dashboard updates profile name and color.

4. [1:30] Place NFC-tagged mug on coaster instead.
         NFC auto-selects correct profile.
         LEDs switch to that profile's color.

5. [2:00] Pour water into mug (simulates "filling a drink").
         App weight increases in real time.

6. [2:30] Take a sip (pour ~50g out).
         LEDs flash white briefly (sip flash).
         App dashboard shows reduced weight.
         History tab shows new sip event with timestamp and delta.

7. [3:30] Long-press button to tare.
         LEDs flash green.
         App weight resets to ~0g.

8. [4:00] Open LED Control screen. Change color to red.
         Coaster LEDs turn red.
         Adjust brightness slider.

9. [4:30] Remove mug from coaster.
         LEDs return to idle breathe.
         App shows "No drink" state.

10.[5:00] Show History tab with logged events.
          Summarize architecture and progress.
```

**Fallback:** If BLE connection is unreliable during the live demo, switch to the pre-recorded backup video at step 2 and narrate over it.

### 9.2 · Final Demo (April 19)

**Goal:** Demonstrate the complete, polished system with all features working.

**Additional Demo Points (beyond midterm):**

```
- Calibration wizard (live: tare → place known weight → confirm accuracy)
- NFC tag binding flow (live: bind new tag to profile from app)
- Caffeine tracking (show cumulative mg on dashboard after multiple sips)
- Caffeine warning LED pattern (simulate approaching daily limit)
- 8-hour reliability claim (show serial log / screenshot from endurance test)
- Enclosure walkthrough (show physical assembly, load cell mounting)
- BLE disconnect/reconnect (pull USB briefly, show reconnect and event flush)
- Edge case: unknown NFC tag → app prompts for binding
```

**Presentation Structure (6 minutes + 4 minutes Q&A):**

```
Slide 1: Title, team members
Slide 2: Problem statement — why track beverage consumption?
Slide 3: System architecture (hardware + software block diagram)
Slide 4: Live demo (see script above)
Slide 5: Key technical challenges and how we solved them
Slide 6: Results — accuracy data, latency measurements, reliability test
Slide 7: Lessons learned and future work
```

---

## 10 · Tools and Workflow

| Purpose | Tool |
|---|---|
| Version Control | Git (GitHub private repo, one per team) |
| Firmware Development | PlatformIO in VS Code / Cursor |
| Android Development | Android Studio |
| BLE Debugging | nRF Connect (Android app by Nordic Semiconductor) |
| Serial Monitoring | PlatformIO Serial Monitor (115200 baud) |
| Current Measurement | USB current meter (inline on power cable) |
| Task Tracking | GitHub Issues or Trello board (one card per test / feature) |
| Communication | Discord / Teams (weekly meeting + async updates) |
| Documentation | Markdown in Git repo (all phase docs committed) |
| Demo Video | Phone camera + OBS for screen recording composite |

### Git Branching Strategy

```
main ─────────────────────────────────────────────▶
  │
  ├── dev ────────────────────────────────────────▶
  │     │
  │     ├── feature/weight-module ──── merge ──▶ dev
  │     ├── feature/nfc-module ─────── merge ──▶ dev
  │     ├── feature/ble-service ────── merge ──▶ dev
  │     ├── feature/android-dashboard  merge ──▶ dev
  │     └── feature/android-profiles ─ merge ──▶ dev
  │
  ├── release/midterm ◀── merge from dev (Mar 23)
  └── release/final   ◀── merge from dev (Apr 18)
```

Each team member works on a feature branch. Merges to `dev` require at least one other member's review (informal — just a thumbs-up in the PR). Release branches are cut the day before each demo and tagged.

---

## 11 · Revision Log for Earlier Phases

As integration reveals issues, this section tracks changes propagated back to earlier design documents.

| Date | Document | Change | Reason |
|---|---|---|---|
| — | — | (to be filled during integration) | — |

This table is updated throughout the integration period. Each entry references the specific section of the affected document and the integration test or risk that triggered the revision. At the end of the project, this log becomes part of the final report's "Implementation and Integration Challenges" section.