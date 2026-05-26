# Sprint 4 - NFC + LED + Calibration

**Window:** Apr 8 - Apr 14, 2026  
**Theme:** Complete remaining interaction loops driven by CAF3, CAF4, and CAF6.

---

## Objectives

- Deliver NFC UID capture and profile binding flow end-to-end.
- Deliver app-to-coaster LED control path with immediate visual feedback.
- Deliver calibration/tare user workflow aligned with firmware behavior.
- Close major functional gaps before final hardening.

---

## Dependencies / Inputs

Primary references:

- `metadocs/BLE_INTERFACE.md`
- `metadocs/SOFTWARE.md`
- `metadocs/FIRMWARE.md`
- `metadocs/HARDWARE.md`
- `metadocs/design/SPECIFICATIONS.md`
- `metadocs/design/REQUIREMENTS.md`
- `metadocs/design/INTEGRATION.md`
- Output from Sprint 3 (`Sprint-3-Profiles-Sync.md`)

---

## Hardware Track

1. Confirm NFC read reliability for intended user interaction:
   - Repeated tag place/remove cycles.
   - Distinguish true new-tag events from duplicate read noise.
2. Validate LED power integrity under dynamic pattern/brightness updates.
3. Validate calibration setup conditions:
   - Stable flat surface.
   - Known reference weight procedure repeatability.

### Hardware Deliverables

- NFC read reliability table (success rate and response latency observations).
- LED power check under max expected brightness mode.
- Calibration setup checklist used by app wizard.

---

## Firmware Track

1. Finalize CAF3 behavior:
   - Emit UID once per new placement.
   - Suppress repeated notifications for stationary tag.
2. Finalize CAF4 behavior:
   - Parse mode + RGB + brightness payload.
   - Apply updates without destabilizing core tasks.
3. Finalize CAF6 behavior:
   - Tare command path.
   - Enter/confirm/cancel calibration modes.
4. Confirm status bit reporting for calibration and error states via CAF5.

### Firmware Deliverables

- CAF3/CAF4/CAF6 behavior verification report with payload examples.
- Calibration persistence verification across reboot.

---

## Software Track

1. Implement NFC bind flow in profile management:
   - "Bind NFC Tag" action opens waiting state.
   - Capture CAF3 UID notification.
   - Save UID to selected profile and re-sync profiles via CAF8.
2. Implement LED control screen:
   - Mode selector and color/brightness controls.
   - Immediate CAF4 writes with visual confirmation.
3. Implement calibration UX in settings:
   - Guided step flow for tare, known weight input, confirm/cancel.
   - CAF6 command sequence and result handling.
4. Ensure state messaging is clear for failure cases (timeout, invalid UID, disconnected BLE).

### Software Deliverables

- Working NFC bind user journey.
- Working LED control screen and real-time command path.
- Working calibration wizard integrated with settings.

---

## Acceptance Criteria

- User can bind a new NFC tag to a profile from app and observe correct auto-selection behavior afterward.
- LED controls update coaster behavior in near real time using CAF4.
- Calibration flow completes with confirm/cancel handling and persists resulting parameters.
- Tare works from app and physical button with consistent resulting state.
- All affected features function after reconnect and app relaunch.

---

## Risks and Fallback Plan

- **Risk:** NFC read instability with specific cup/tag geometries.  
  **Fallback:** Add placement guidance in UI and keep manual profile fallback always available.

- **Risk:** Frequent LED writes interfere with BLE/event responsiveness.  
  **Fallback:** Rate-limit command emission and coalesce slider updates.

- **Risk:** Calibration UX becomes error-prone in noisy conditions.  
  **Fallback:** Add explicit stability checks and retry loop before final confirm.

