# Design Documents

This directory contains the design documentation for CaffTrak, organized according to the **5-phase embedded system design methodology** covered in ECE 5466 Lectures 3 & 4.

## The 5 Phases

| Phase | Document | Description |
|---|---|---|
| 1 · Requirements | [`REQUIREMENTS.md`](REQUIREMENTS.md) | Plain-language description of what the system must do — name, purpose, inputs, outputs, functions, performance, cost, power, and size constraints. |
| 2 · Specification | [`SPECIFICATIONS.md`](SPECIFICATIONS.md) | Precise, implementation-neutral description of data formats, user interface elements, operations, and background tasks (event-driven vs. periodic). |
| 3 · Architecture | [`ARCHITECTURE.md`](ARCHITECTURE.md) | Major hardware and software components (MCU, sensors, radios, app) and the interfaces between them. Block diagrams for both hardware and software. |
| 4 · Component Design | [`COMPONENTS.md`](COMPONENTS.md) | Detailed design of each individual hardware and software component — ready-made, modified, or built from scratch. |
| 5 · System Integration | [`INTEGRATION.md`](INTEGRATION.md) | Assembly, testing plan, and integration notes. Documents bugs, iterations, and any backtracking through earlier phases. |

## Process Notes

The phases are sequential but not strictly linear. Integration testing commonly surfaces issues that require revisiting earlier phases — this is expected and accounted for in the design process.
