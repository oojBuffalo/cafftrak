# Sprint 0 - Prototype Baseline

**Window:** Jan 12 - Mar 4, 2026  
**Purpose:** Capture actual implementation progress before planning remaining sprints.

---

## Objectives

- Record what is already implemented in `Cafftrak_APP_Prototype/`.
- Map implemented items against requirements and specification targets.
- Identify high-impact technical gaps for post-baseline sprints.
- Prevent re-planning completed prototype UI work.

---

## Dependencies / Inputs

Primary references used to establish this baseline:

- `metadocs/PROJECT.md`
- `metadocs/HARDWARE.md`
- `metadocs/FIRMWARE.md`
- `metadocs/SOFTWARE.md`
- `metadocs/BLE_INTERFACE.md`
- `metadocs/design/README.md`
- `metadocs/design/REQUIREMENTS.md`
- `metadocs/design/SPECIFICATIONS.md`
- `metadocs/design/ARCHITECTURE.md`
- `metadocs/design/COMPONENTS.md`
- `metadocs/design/INTEGRATION.md`
- `resources/handouts/Schedule.pdf`
- `Cafftrak_APP_Prototype/`

---

## Hardware Track (Current State)

- Breadboard-level system architecture is documented and pin-mapped for ESP32 + HX711 + MFRC522 + WS2812B + button.
- Power and signal routing constraints are documented (5V rail capacity, LED resistor/capacitor, level-shift considerations).
- Baseline reflects documentation and bring-up readiness, not final enclosure validation.

### Hardware Baseline Outcome

- Ready for repeatable bench bring-up in Sprint 1 and Sprint 2.
- Not yet finalized for enclosure-level endurance claims.

---

## Firmware Track (Current State)

- Firmware modules and interfaces are fully specified in docs:
  - `weight`, `nfc`, `profiles`, `leds`, `ble_service`, `button`.
- BLE contract is already defined (CAF1-CAF8), including payload formats and notification semantics.
- FreeRTOS task architecture and integration stages are documented.

### Firmware Baseline Outcome

- Design-level readiness is strong.
- Main risk remains runtime interaction under concurrent BLE, LED, and sensor activity.

---

## Software Track (Current State)

Prototype status in `Cafftrak_APP_Prototype/`:

- Implemented:
  - Single-activity shell with 3 tabs (Dashboard, History, Settings).
  - Manual beverage logging flow and charted history UI.
  - SharedPreferences-backed settings behavior.
- Not implemented:
  - Production BLE stack and complete GATT client workflow.
  - Room persistence for profiles and sip events.
  - Profile CRUD and profile-sync user flows.
  - NFC binding flow.
  - LED control screen.
  - Calibration wizard.

### Software Baseline Outcome

- UI scaffold is complete enough for iterative delivery.
- Core feature closure required by `metadocs` remains open and drives remaining sprints.

---

## Requirements Coverage Snapshot

| Area | Baseline Status | Notes |
|---|---|---|
| Live weight over BLE | Not complete | Prototype currently uses manual logging path. |
| Sip event persistence | Partial | History UI exists, but no durable Room-backed pipeline yet. |
| Profile lifecycle | Not complete | No dedicated profile CRUD flow yet. |
| NFC UID binding | Not complete | No end-to-end bind and sync behavior implemented. |
| LED command control | Not complete | No dedicated LED control UX/CAF4 path in app. |
| Calibration workflow | Partial | Settings exists, but full CAF6 wizard path is missing. |
| Reliability/reconnect handling | Not complete | Requires lifecycle hardening and queueing behavior. |

---

## Exit Criteria for Sprint 0

- Baseline captured unambiguously:
  - What is complete.
  - What remains.
  - What must be prioritized next.
- Future sprint docs focus on implementation closure rather than redesigning prototype UI.

---

## Risks Carried Forward

- Prototype architecture (shared in-memory state) needs migration to service/repository patterns.
- BLE reconnect and write-queue behavior may require additional hardening time.
- Presentation windows constrain delivery, so integration reliability is the dominant schedule risk.

