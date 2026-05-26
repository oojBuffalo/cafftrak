# Sprint 5 - Final Hardening

**Window:** Apr 15 - Apr 24, 2026  
**Theme:** Reliability closure and final-presentation readiness.

---

## Objectives

- Close high-risk edge cases and stability defects before final presentation.
- Validate system behavior against integration acceptance criteria.
- Ensure presentation flow is resilient to common live-demo failures.
- Freeze a release candidate configuration for demonstration.

---

## Dependencies / Inputs

Primary references:

- `metadocs/design/INTEGRATION.md`
- `metadocs/design/REQUIREMENTS.md`
- `metadocs/design/SPECIFICATIONS.md`
- `metadocs/HARDWARE.md`
- `metadocs/FIRMWARE.md`
- `metadocs/SOFTWARE.md`
- `metadocs/BLE_INTERFACE.md`
- `resources/handouts/Schedule.pdf`
- Output from Sprint 4 (`Sprint-4-NFC-LED-Calibration.md`)

---

## Hardware Track

1. Finalize physical assembly for presentation:
  - Secure wiring and mounting for transport and repeated handling.
  - Verify button access and NFC usability in assembled state.
2. Run reliability checks:
  - 8-hour desk runtime.
  - Repeated cup placement/removal and tag presentation cycles.
3. Confirm power safety and thermal comfort in expected operating conditions.

### Hardware Deliverables

- Final hardware verification checklist.
- Endurance run summary and observed drift/resets (if any).

---

## Firmware Track

1. Harden error and recovery behavior:
  - Sensor fault signaling via status bits.
  - Controlled fallback behavior when NFC or BLE paths degrade.
  - Add ESP32 task watchdog (`esp_task_wdt_init`) — currently no watchdog; stuck tasks hang silently.
  - Add NFC re-initialization retry — if MFRC522 init fails at boot, it is permanently disabled until reboot.
  - Add NVS integrity checking — profiles, calibration, and settings have no CRC; corruption falls back silently to defaults.
2. Validate concurrency under stress:
  - BLE reconnect storms.
  - Frequent LED commands.
  - Continuous weight sampling and event detection.
  - Add BLE event queue overflow logging — `xQueueSend(..., 0)` silently drops events with no indication.
  - Validate CAF9 settings under stress — rapid writes, NVS persistence across reboots (new characteristic from Sprint 4).
3. Finalize event buffering and flush correctness:
  - No lost ordering for buffered sip events.
  - No duplicate replay after reconnect.
  - Validate disconnect during flush — no partial replay on next reconnect.

### Firmware Deliverables

- Stress-test matrix results (see matrix below).
- Final presentation firmware build and rollback-safe previous build.

### Firmware Stress-Test Matrix

| Test | Procedure | Pass Criteria |
|---|---|---|
| BLE reconnect storm | Rapid connect/disconnect, 10 cycles in 60 s | No crash, no lost sips, advertising resumes each time |
| LED command flood | CAF4 writes at max rate during weight notifications | No LED glitch, weight sampling uninterrupted |
| Queue saturation | Simultaneous weight + NFC + button events | No silent drops (verify via serial log) |
| CAF9 rapid writes | Settings updates while sip detection active | Values persist correctly, detection thresholds update live |
| Sip buffer flush under disconnect | Disconnect mid-flush, reconnect | No duplicate sips, remaining buffer flushed correctly |

---

## Software Track

1. Harden BLE lifecycle handling:
  - Reconnect behavior.
  - Write queue recovery.
  - User-visible connection state transitions.
2. Validate full feature workflow under interruption:
  - Disconnect during profile sync.
  - Disconnect during NFC bind or calibration.
  - App process restart while coaster remains active.
3. Polish presentation UX:
  - Clear status/error messaging.
  - Remove debug-only or placeholder text.
  - Ensure consistent tab-level behavior and state refresh.

### Software Deliverables

- Final presentation app build candidate.
- Feature-level test checklist signed off for live demo readiness.

---

## Acceptance Criteria

- Core demo path executes end-to-end with no blocker defects:
  - Live weight, sip logging, profile switching, NFC bind, LED control, tare/calibration.
- At least one full rehearsal includes intentional disconnect/reconnect and successful recovery.
- CAF9 settings persist across reboot and function correctly at all three sensitivity levels.
- No critical crash or data-loss defect remains open entering final presentation dates.

---

## Risks and Fallback Plan

- **Risk:** Late-breaking regressions from hardening changes.  
**Fallback:** Release-candidate freeze plus fallback to last known-good build.
- **Risk:** Physical transport introduces intermittent faults.  
**Fallback:** Pre-presentation hardware smoke test and spare cable/adapter/tag kit.
- **Risk:** Live BLE interference.  
**Fallback:** Maintain compact RF setup and scripted reconnect flow in presentation runbook.

