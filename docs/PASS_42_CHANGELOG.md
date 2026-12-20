# Pass 42 — single-server default architecture

## Implemented

- Made one Paper server the default NEXUS deployment architecture.
- Removed the BungeeCord proxy module from the default Maven reactor; retained it behind the explicit `multi-server` profile.
- Changed Linux and Windows installers to build and stage only eight Paper plugins into `deploy/single-server/`, with maps and matching configs.
- Updated CI to validate and package the single-server bundle.
- Added `scripts/validate_single_server.py` for deployment structure/config checks.
- Updated the main README, installer guide, and single-server architecture notes.

## Validation

- Single-server validator: PASS.
- Phase 0 structural audit: 26/26 PASS.
- Backend registry tests: 4/4 PASS.
- Backend fleet helper tests: 4/4 PASS (legacy helper retained, not part of deployment).
- Map manifest: 15 unique entries, PASS.
- Python compilation and Bash syntax: PASS.
- Maven build: NOT RUN; Maven is unavailable in this environment.
- Live Paper/Aternos deployment: NOT RUN.

## Important scope

This pass changes the default deployment/build topology; it does not magically add unlimited simultaneous matches. BedWars and Minigames still have the documented single-match and reset limitations.
