# Sprint 2 - Midterm Integration

**Window:** Mar 23 - Mar 30, 2026  
**Theme:** Convert component-level progress into a reliable midterm demo path.

---

## Objectives

- Integrate hardware, firmware, and app into a demonstrable end-to-end pipeline.
- Validate the minimum viable demo scenario during the midterm presentation window.
- Ensure reconnect and event continuity are robust enough for live presentation.
- Reduce operational risk with a repeatable demo script and fallback plan.

---

## Dependencies / Inputs

Primary references:

- `metadocs/PROJECT.md`
- `metadocs/HARDWARE.md`
- `metadocs/FIRMWARE.md`
- `metadocs/SOFTWARE.md`
- `metadocs/BLE_INTERFACE.md`
- `metadocs/design/INTEGRATION.md`
- `metadocs/design/REQUIREMENTS.md`
- `metadocs/design/SPECIFICATIONS.md`
- `resources/handouts/Schedule.pdf`
- Output from Sprint 1 (`Sprint-1-Core-BLE-Data.md`)

---

## Hardware Track

1. Move from ad hoc bench setup to demo-stable assembly:
   - Secure wiring and strain relief.
   - Confirm repeatable boot and power-up behavior.
2. Validate presentation-day robustness:
   - 30-minute continuous run with repeated cup place/remove cycles.
   - No power sag under active LED + BLE + sensor operation.
3. Prepare demonstration kit:
   - Labeled NFC tags.
   - Spare power cable and adapter.
   - Quick reset and re-pair checklist.

### Hardware Deliverables

- Midterm demo hardware checklist.
- Issue log for any intermittent faults and mitigations applied.

---

## Firmware Track

1. Confirm end-to-end event generation:
   - Weight updates (CAF1), sip events (CAF2), status updates (CAF5), active profile updates (CAF7).
2. Implement/validate disconnect buffering behavior for sip events:
   - Local buffering while central is disconnected.
   - Ordered flush on reconnect.
3. Harden callback and task interactions for presentation reliability:
   - No lockups during repeated connect/disconnect.
   - LED behavior remains coherent during BLE state changes.

### Firmware Deliverables

- Firmware test capture showing successful event sequence through disconnect and reconnect.
- Midterm-ready firmware build tag with known-good configuration notes.

---

## Software Track

1. Complete historical event path for midterm demonstration:
   - Persist CAF2 events.
   - Render these events in History screen with timestamp and caffeine contribution.
2. Align Dashboard behavior with real state:
   - Connection indicator from BLE status.
   - Live weight and active profile presentation.
3. Prepare demo operations:
   - Tare action path verified.
   - Profile switching path verified.
   - Reconnect path tested without app restart.

### Software Deliverables

- Midterm demo script mapped to concrete UI actions.
- Verification checklist for each demo step and expected BLE interaction.

---

## Acceptance Criteria

- Demonstration sequence works end-to-end:
  - Place drink -> weight updates on app.
  - Trigger sip -> event appears in history.
  - Profile selection change reflected in app and firmware state.
  - Tare command succeeds and is visible in app state.
- One intentional BLE disconnect/reconnect test during rehearsal recovers without data loss.
- Team can execute a 5-7 minute demo without unplanned manual recovery steps.

---

## Risks and Fallback Plan

- **Risk:** BLE instability in crowded RF environments during presentation.  
  **Fallback:** Keep a controlled-distance setup and pre-test at venue; include quick reconnect checklist.

- **Risk:** Last-minute hardware intermittency.  
  **Fallback:** Maintain a spare pre-verified wiring assembly and backup cables.

- **Risk:** Live demo regression.  
  **Fallback:** Prepare a short backup walkthrough recording while still prioritizing live demonstration.

