# Sprint 6 - Report Wrap

**Window:** Apr 25 - May 2, 2026  
**Theme:** Convert finished system work into a complete and defensible final report package.

---

## Objectives

- Consolidate evidence from hardware, firmware, and software tracks.
- Produce complete traceability from requirements through implementation and testing.
- Finalize report artifacts (figures, tables, logs, screenshots, and architecture references).
- Ensure final submission is technically coherent and schedule-compliant.

---

## Dependencies / Inputs

Primary references:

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
- Output from Sprint 5 (`Sprint-5-Final-Hardening.md`)
- Final presentation outcomes and feedback notes

---

## Hardware Track

1. Finalize hardware evidence:
   - BOM final values.
   - As-built wiring and assembly photos/diagrams.
   - Power and reliability measurements.
2. Document any deltas between planned and final hardware decisions.
3. Package hardware test outcomes for report-ready tables.

### Hardware Deliverables

- Final hardware appendix material.
- Requirement coverage notes for physical constraints (size, power, cost, reliability).

---

## Firmware Track

1. Finalize firmware evidence:
   - BLE payload conformance examples (CAF1-CAF9, including new coaster settings characteristic).
   - Task timing, buffering behavior, and failure-recovery logs.
2. Document key implementation decisions and trade-offs:
   - Weight module consolidation: 3-state raw-based detection replacing 2-state calibrated-gram machine.
   - CAF9 coaster settings: configurable sensitivity and removal timeout via BLE + NVS persistence.
   - Sprint 5 hardening: task watchdog timer (8s auto-reboot), NFC re-initialization retry (30s periodic), NVS boot validation (range checks with logging), BLE event queue overflow logging, sip buffer flush race condition fix (copy-by-value + advance-before-notify).
   - Memory/performance considerations.
   - Concurrency choices and mitigation strategies.
3. Prepare concise defect-and-resolution summary from integration/hardening period.

### Firmware Deliverables

- Firmware implementation and validation section inputs.
- Protocol and reliability evidence set suitable for report inclusion.
- Sprint 5 stress-test matrix results (BLE reconnect storm, LED flood, queue saturation, CAF9 rapid writes, sip flush under disconnect).

---

## Software Track

1. Finalize software evidence:
   - UI screenshots of all completed feature flows.
   - Data model and persistence behavior summary.
   - BLE lifecycle and reconnect behavior documentation.
2. Map app features to requirements and specification sections.
3. Capture remaining limitations and future-work items clearly and honestly.

### Software Deliverables

- Complete software section inputs for final report.
- Requirement-to-feature traceability matrix.

---

## Acceptance Criteria

- Final report source material covers all three tracks with aligned terminology and no unresolved contradictions.
- Every core requirement has a corresponding implementation and validation reference.
- All final report figures/tables/claims are supported by captured evidence from completed sprints.
- Team has a single final pre-submission checklist and pass confirmation before May 2 deadline.

---

## Risks and Fallback Plan

- **Risk:** Inconsistent wording or mismatched claims across sections.  
  **Fallback:** One editorial pass focused on terminology and requirement traceability.

- **Risk:** Missing raw evidence for a reported claim.  
  **Fallback:** Replace unsupported claim with bounded statement and documented limitation.

- **Risk:** Deadline pressure compresses quality checks.  
  **Fallback:** Freeze content 24 hours early and reserve final day for proofing and formatting only.

