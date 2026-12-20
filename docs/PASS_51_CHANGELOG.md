# Pass 51 — World-based session lookup

## Phase
**Phase 5 — BedWars and Minigames multi-instance lifecycle** remains IN PROGRESS.

## Implemented
- Added `MatchSessionRegistry.forWorld(String)` to BedWars and Minigames.
- World lookup is case-insensitive and returns no session for null, blank, unknown, or closed worlds.
- Documented the method as the routing seam for future Bukkit event handlers, which must resolve a match from the event world's name before mutating match state.
- Extended the shared registry harness to verify world lookup and cleanup after session closure.

## Validation
- `python3 scripts/test_match_session_registry.py`: PASS (both Java registries compile with `javac`; both behavioural harnesses pass).
- `python3 scripts/audit_single_server_match_isolation.py`: correctly reports both gameplay main classes still have singleton match state; neither is multi-match ready.
- Maven/Paper compilation and live server tests were not run.

## Remaining Phase 5 work
The registries are not yet wired into gameplay handlers. BedWars still stores teams, players, placed blocks, timers and world in plugin-wide fields. Minigames still stores its game state, players, world, spawns and timers globally. Those fields must be moved into per-session state and every event/task must route through the event world's session before true simultaneous matches can be claimed.
