# Pass 68 — BedWars respawn eligibility

## Change

`BedwarsMatchState.canRespawn(UUID)` now requires all three conditions:

1. The player belongs to a configured team and remains on its roster.
2. The team's bed remains alive.
3. The player remains in the team's alive set.

Final elimination removes the player from the alive set, so an intact bed cannot accidentally make an eliminated player respawn-eligible.

## Regression coverage

- Extended `scripts/test_bedwars_session_state.py`.
- Added `scripts/test_bedwars_respawn_contract.py`, compiled and executed with the JDK.
- Added the focused test to `.github/workflows/ci.yml`.

## Validation boundary

All 24 `scripts/test_*.py` scripts pass and Python compilation passes. `installer/acceptance.py` remains at 12/17 because several broader project requirements are still incomplete. Maven compilation and live Paper integration were not run in this environment.
