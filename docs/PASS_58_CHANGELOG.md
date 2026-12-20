# NEXUS Pass 58 — Round lifecycle reset

## Implemented
- Added `BedwarsMatchState.resetForNextRound()` to clear participant/team membership, alive state, armour tiers, placed-block tracking, and restore configured teams' bed state while retaining the match ID and team catalogue.
- Added `MinigameMatchState.resetForNextRound()` to clear participants, alive players, pending TNT Run floor blocks, and running state.
- Wired both end-of-round cleanup paths to reset their state models.
- Reset BedWars runtime team membership, active flags, bed status, armour upgrades, and hit tracking after the round ends.
- Extended Java state-model harnesses to prove that both modes can accept a fresh set of players and start another round without stale state.

## Validation
- Java state-model harnesses: pending at packaging time.
- Gameplay integration audit: pending at packaging time.
- Maven/Paper integration build and live server tests are not claimed.

## Scope note
This fixes repeated-round state reuse for the existing single configured BedWars and Minigames arenas. It does not yet implement simultaneous isolated arena instances or world cloning/recycling.
