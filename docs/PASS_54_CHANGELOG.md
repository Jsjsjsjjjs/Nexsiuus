# Pass 54 changelog

## Scope
Introduced dependency-free per-match gameplay state models for BedWars and Minigames. These models make mutable match data independently ownable and testable before Bukkit event handlers are migrated.

## Changes
- Added `BedwarsMatchState`: match-local team membership, alive players, bed status, armor tiers and placed-block keys.
- Added `MinigameMatchState`: match-local participants, alive-player set, queued floor-block keys, mode identity and round reset.
- Added `scripts/test_match_state_models.py`, which compiles and exercises both models with the JDK and verifies that mutations in one match do not leak into another.
- Kept Bukkit/world mutation outside the pure state models; those operations must remain on Paper's main thread.

## Validation
- `python scripts/test_match_state_models.py`: 2/2 harnesses passed.
- `python scripts/test_match_session_registry.py`: 2/2 harnesses passed.
- `python scripts/validate_single_server.py`: passed.
- `python scripts/validate_phase0.py`: 26/26 passed.
- Maven build and live Paper tests were not run.

## Important limitation
The existing `Bedwars` and `Minigames` event handlers still use their original plugin-wide mutable fields. The new models are not yet wired into those handlers, so this pass does **not** claim playable simultaneous matches. Next work must migrate handlers, timers, scoreboards, inventories, world/block operations and cleanup to a session-owned runtime object, then test two concurrent matches end-to-end.
