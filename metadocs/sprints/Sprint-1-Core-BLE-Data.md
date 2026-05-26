# Sprint 1 - Core BLE + Data

**Window:** Mar 5 - Mar 15, 2026  
**Theme:** Replace prototype manual data flow with real BLE and persistence foundations before spring break.

---

## Objectives

- Establish stable bench-level integration for repeatable BLE and sensor validation.
- Implement Android BLE connectivity and notification ingestion against CAF1-CAF8.
- Introduce durable app-side event persistence to replace in-memory-only history.
- Preserve existing Dashboard/History UX while swapping underlying data source.

---

## Dependencies / Inputs

Primary references:

- `metadocs/HARDWARE.md`
- `metadocs/FIRMWARE.md`
- `metadocs/SOFTWARE.md`
- `metadocs/BLE_INTERFACE.md`
- `metadocs/design/REQUIREMENTS.md`
- `metadocs/design/SPECIFICATIONS.md`
- `metadocs/design/ARCHITECTURE.md`
- `metadocs/design/COMPONENTS.md`
- `metadocs/design/INTEGRATION.md`
- `resources/handouts/Schedule.pdf`
- `Cafftrak_APP_Prototype/`

---

## Hardware Track

1. Build a stable bench configuration matching documented pin mapping and power constraints.
2. Validate baseline instrumentation:
   - Serial debug at 115200.
   - 5V rail stability under LED + sensor load.
   - No intermittent connector faults during 30-minute continuous run.
3. Produce a repeatable bring-up checklist used by firmware and app testing sessions.

### Hardware Deliverables

- Bench setup checklist signed off by all team members.
- Current draw and voltage observations captured for test conditions used in Sprint 1.

---

## Firmware Track

1. Lock BLE characteristic semantics for:
   - CAF1 (Weight), CAF2 (Sip Event), CAF5 (Device Status), CAF7 (Active Profile).
2. Verify notification cadence and throttling:
   - Weight notify on >=1 g change.
   - 1 Hz heartbeat while drink present.
3. Confirm clean behavior for connect/disconnect callbacks:
   - Correct status bit transitions.
   - No deadlock between BLE and sensor/LED tasks.
4. Execute nRF Connect validation for service/characteristic discoverability and payload shape.

### Firmware Deliverables

- Test log proving expected CAF payload sizes and byte order.
- Disconnect/reconnect trace showing stable status transitions and resumed notifications.

---

## Software Track

1. Add production BLE client foundation:
   - Manifest permissions and BLE feature declarations.
   - Runtime permission handling for supported Android versions.
   - BLE manager/service scaffolding and lifecycle binding from app shell.
2. Implement characteristic ingestion path:
   - Parse CAF1, CAF2, CAF5, CAF7 notifications.
   - Update Dashboard live state from BLE rather than manual entries.
3. Introduce initial persistence layer:
   - Add Room entities/DAO/repository for sip events.
   - Save incoming sip events durably.
   - Drive History from repository query results.
4. Keep existing UI screens operational during migration (no visual regressions as core data path changes).

### Software Deliverables

- App can connect, subscribe, and ingest live BLE events.
- History survives process restart (no longer dependent on in-memory list only).

---

## Acceptance Criteria

- Device discovered as `CaffTrak-XXXX` and connected from app.
- GATT service `0000CAFF-0000-1000-8000-00805F9B34FB` is discovered with expected characteristics.
- Dashboard weight reflects CAF1 notifications in near real time.
- At least 20 sip events from CAF2 are persisted and rendered in History after app restart.
- BLE disconnect does not crash app; reconnect resumes streaming without manual app restart.

---

## Risks and Fallback Plan

- **Risk:** Android BLE permission behavior differs by OS version.  
  **Fallback:** Ship a compatibility permission matrix and explicit user flow per API level.

- **Risk:** Notification throughput causes UI jank.  
  **Fallback:** Stage incoming events through repository/view-model buffering and UI-rate throttling.

- **Risk:** Firmware payload mismatch versus parser assumptions.  
  **Fallback:** Add a temporary raw-payload debug view and lock parser tests to captured bytes.

