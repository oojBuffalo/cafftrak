# CaffTrak Sprint Docs

Progress-aware sprint planning for CaffTrak, aligned to course schedule constraints and current app prototype status.

---

## Source-of-Truth Inputs

These sprint docs are explicitly aligned with the full required documentation set:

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

## Scheduling Anchors

Schedule constraints integrated into sprint windows:

- Spring break: **Mar 16-20** (no class)
- Midterm project presentations: **Mar 25-30**
- Final project presentations: **Apr 20-24**
- Final report due target: **May 2**

---

## Sprint Timeline

| Sprint | Window | Primary Outcome |
|---|---|---|
| [Sprint 0 - Prototype Baseline](Sprint-0-Prototype-Baseline.md) | Jan 12 - Mar 4 | Freeze baseline of completed prototype work and open technical gaps. |
| [Sprint 1 - Core BLE + Data](Sprint-1-Core-BLE-Data.md) | Mar 5 - Mar 15 | Replace manual app data path with BLE + persistence foundations. |
| [Sprint 2 - Midterm Integration](Sprint-2-Midterm-Integration.md) | Mar 23 - Mar 30 | Deliver stable midterm demo path across hardware, firmware, and app. |
| [Sprint 3 - Profiles + Sync](Sprint-3-Profiles-Sync.md) | Apr 1 - Apr 7 | Implement profile lifecycle and CAF7/CAF8 synchronization. |
| [Sprint 4 - NFC + LED + Calibration](Sprint-4-NFC-LED-Calibration.md) | Apr 8 - Apr 14 | Complete CAF3/CAF4/CAF6 user-facing workflows. |
| [Sprint 5 - Final Hardening](Sprint-5-Final-Hardening.md) | Apr 15 - Apr 24 | Reliability, edge-case closure, and final presentation readiness. |
| [Sprint 6 - Report Wrap](Sprint-6-Report-Wrap.md) | Apr 25 - May 2 | Consolidate evidence and produce final report package. |

---

## Cross-Track Definition of Done

Each sprint doc uses the same structure and completion criteria:

- Objectives
- Dependencies / inputs
- Hardware track
- Firmware track
- Software track
- Acceptance criteria
- Risks and fallback plan

A sprint is complete only when all three tracks are coherent with the BLE contract, requirement coverage, and integration milestones.

---

## Notes on Progress Awareness

- Existing prototype UI work is treated as completed baseline context, not re-planned feature work.
- Remaining sprint scope prioritizes closure of core system behaviors (BLE, profile sync, NFC, LED, calibration, persistence, reliability).
- Requirement traceability is carried through acceptance criteria in each sprint file.

