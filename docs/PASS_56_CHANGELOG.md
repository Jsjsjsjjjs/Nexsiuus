# Pass 56 — Gameplay state integration

## BedWars
- Added an owning `BedwarsMatchState` to the existing single configured match runtime.
- Initialises state with the configured `match-api.match-id` (or a stable local fallback) and mirrors configured team IDs.
- Synchronises match start, player team assignment, bed destruction, armour tiers, placed-block tracking, block removal/explosion cleanup, player elimination and quit handling.
- Clears placed-block runtime tracking and stops the gameplay state when the match returns to waiting.

## Minigames
- Added an owning `MinigameMatchState` to the existing single configured game runtime.
- Initialises mode and match identity from configuration.
- Synchronises queue joins, match start, eliminations, quits, TNT Run pending floor blocks and delayed block consumption.
- Clears pending runtime block state and stops the gameplay state after a round.

## Validation
- `scripts/test_gameplay_state_integration.py`: PASS.
- `scripts/test_match_session_registry.py`: PASS (2/2).
- `scripts/test_match_state_models.py`: PASS (2/2).
- `scripts/test_ffa_modes.py`: PASS.
- `scripts/test_backend_registry.py`: PASS (4/4).
- `scripts/test_backend_fleet.py`: PASS (4/4).
- `scripts/test_single_server_match_isolation_audit.py`: PASS (3/3).
- `scripts/validate_single_server.py`: PASS.
- `scripts/validate_phase0.py`: PASS (26/26).
- Python compileall: PASS.
- Maven compilation and live Paper testing were not performed.

## Limitations
This integrates the state models with the current single-match gameplay handlers. It does not yet provide multiple simultaneously active arena instances, per-session world/entity/timer/scoreboard adapters, or automated arena recycling. Those remain required before Phase 5 can be considered complete.
