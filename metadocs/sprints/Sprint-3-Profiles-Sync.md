# Sprint 3 - Profiles + Sync

**Window:** Apr 1 - Apr 7, 2026  
**Theme:** Establish profile lifecycle as a first-class, synchronized system capability.

---

## Objectives

- Implement complete drink-profile lifecycle in app and firmware.
- Make CAF7/CAF8 synchronization deterministic and testable.
- Ensure caffeine accounting references active profile data, not static defaults.
- Prepare the system for NFC UID binding in Sprint 4.

---

## Dependencies / Inputs

Primary references:

- `metadocs/SOFTWARE.md`
- `metadocs/FIRMWARE.md`
- `metadocs/BLE_INTERFACE.md`
- `metadocs/design/SPECIFICATIONS.md`
- `metadocs/design/REQUIREMENTS.md`
- `metadocs/design/INTEGRATION.md`
- Output from Sprint 2 (`Sprint-2-Midterm-Integration.md`)

---

## Hardware Track

1. Validate NFC detection envelope on the current physical setup:
  - Cup/tag placement repeatability.
  - Reader orientation and distance consistency.
2. Document practical tag placement guidelines for profile association flow.
3. Confirm there are no hardware changes needed for reliable profile-triggered behavior before Sprint 4.

### Hardware Deliverables

- NFC placement validation notes usable by software UX flow.
- Go/no-go decision on whether reader positioning changes are required.

---

## Firmware Track

1. Implement and harden profile synchronization (CAF8 full-replace semantics):
  - Parse compact JSON profile payload.
  - Validate array bounds and field constraints.
  - Persist profile set to NVS atomically.
2. Enforce active profile rules (CAF7):
  - Clamp invalid indices.
  - Notify on button cycle, NFC selection, and app write.
3. Guarantee "Water" baseline behavior:
  - Index 0 always present.
  - Safe fallback on malformed sync payload.

### Firmware Deliverables

- Profile sync validation checklist (valid payload, malformed payload, oversized payload, reconnect sync).
- NVS persistence verification across reboot.

---

## Software Track

1. Introduce profile data model and persistence:
  - Profile entity, DAO, repository.
  - Fields aligned to BLE payload (`n`, `c`, `r`, `u`, `l` semantics).
2. Add profile management UI:
  - List/add/edit/delete profiles.
  - Enforce non-deletable Water profile.
3. Implement BLE sync orchestration:
  - Serialize full profile list to CAF8 after create/update/delete.
  - Write active profile selection to CAF7.
  - Re-sync full list on connect.
4. Update caffeine attribution path to use selected profile concentration, not static beverage constants.

### Software Deliverables

- Fully functional profile management path in app.
- Confirmed end-to-end profile sync and active profile parity with firmware.

---

## Acceptance Criteria

- App can create/edit/delete profiles (except Water delete is blocked).
- Profile updates are reflected on firmware after CAF8 sync and survive reboot.
- CAF7 change from either side stays synchronized in app UI and firmware state.
- Caffeine calculations reference profile concentration from persisted profile data.
- At least one reconnect cycle validates automatic profile re-sync behavior.

---

## Risks and Fallback Plan

- **Risk:** JSON payload growth approaches characteristic limits.  
**Fallback:** Keep compact keys, validate MTU negotiation, and split writes if needed.
- **Risk:** Desynchronization between app and firmware profile indexes.  
**Fallback:** Force full-profile refresh on connect and after any write failure.
- **Risk:** Legacy prototype settings conflict with new profile model.  
**Fallback:** Add one-time migration defaults and deprecate static beverage constants gradually.

