# Multi-arena runtime coordination

BedWars and Minigames now each expose a dedicated arena coordinator in addition to the low-level world allocator and session registry.

## BedWars

`BedwarsArenaCoordinator` provisions a fresh world from a named template for each match ID, creates a corresponding session, attaches a new `BedwarsMatchState`, assigns joining players to the least-populated configured team, and owns start/eliminate/leave/finish/release operations. Team selection is deterministic when team populations tie.

## Minigames

`MinigameArenaCoordinator` provisions a fresh world per match ID, attaches a mode-specific `MinigameMatchState`, and owns the corresponding player and lifecycle operations.

## Safety contract

- World provisioning, lifecycle transitions, and player membership changes are main-thread-only.
- A failed state attachment attempts to unload and delete the newly provisioned world.
- A player is removed from the registry if state membership fails, preventing split ownership.
- Arena release remains guarded by the allocator: no registry participants, no loaded-world players, and only eligible lifecycle states.
- World and player lookups resolve to the owning session, rather than assuming a single global match ID.

## Integration boundary

These coordinators provide the multi-match lifecycle API, but the existing `Bedwars` and `Minigames` monolithic event handlers still use plugin-wide gameplay collections and a single configured world. The coordinators are not yet the active join/event path. Therefore simultaneous independent gameplay is **not yet accepted as complete**. The remaining Phase 5 work is to move the current gameplay collections, timers, scoreboard state, team/world metadata, and event handling into per-session controllers and route every event through the owning coordinator.
