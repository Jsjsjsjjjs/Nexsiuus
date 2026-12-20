# Pass 29 — Phase 0 executable exit gate

## Changes
- Added `scripts/phase0_gate.py`, a reproducible Phase 0 gate that checks Java 21, Maven availability/version, the nine-module Maven reactor, module parent coordinates, and the existing structural audit.
- The gate runs `mvn -B -ntp clean verify` automatically when Maven is present. It records the complete bounded build output in a machine-readable report and fails closed when Maven is absent or the build fails.
- Added `docs/phase0-gate-report.json` as the captured result for this pass.

## Result in this environment
- Java 21: detected.
- Nine Maven modules and their root-parent coordinates: structurally checked.
- Existing Phase 0 structural audit: executed.
- Maven executable: unavailable.
- `mvn clean verify`: not run because Maven is unavailable; it is explicitly BLOCKED, not passed.
- Phase 0 exit gate: PARTIAL.

## How to close the remaining build gate
Run from the repository root on a network-enabled machine with Java 21 and Maven 3.9+:

```bash
python3 scripts/phase0_gate.py
```

The script runs the full reactor build and writes `docs/phase0-gate-report.json`. Resolve any dependency/compiler/test failures and rerun until every automated check passes. Live Paper/BungeeCord regression testing remains a separate acceptance requirement.

## Scope discipline
This pass improves verification and does not claim Java compilation, external dependency resolution, schematic import, or live server behavior without corresponding execution evidence.
