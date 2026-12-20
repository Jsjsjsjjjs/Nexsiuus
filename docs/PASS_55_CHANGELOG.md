# NEXUS Pass 55 — session-owned gameplay state

## Implemented

- Each BedWars and Minigames `MatchSessionRegistry.Session` can now own exactly one typed gameplay-state object.
- State attachment validates that the gameplay state's match ID equals the owning session ID.
- State attachment is only allowed while the session is waiting and cannot be replaced after attachment.
- Closing a session stops its owned gameplay state before removing participant/world indexes.
- Registry tests now compile the corresponding state model together with the registry and verify independent ownership and cleanup for two sessions.
- CI now runs the isolated gameplay-state model harness explicitly.

## Scope and limitations

This is a real lifecycle/ownership integration between the session registry and the previously standalone state models. It does **not** yet migrate the existing BedWars/Minigames Bukkit event handlers, timers, inventories, scoreboards, NPCs, or arena reset operations onto these sessions. The existing plugin entrypoints still run their legacy single-match gameplay flow. Simultaneous live matches are therefore not complete.

## Validation performed

- `scripts/test_match_state_models.py` — 2/2 harnesses passed.
- `scripts/test_match_session_registry.py` — both module registry harnesses passed, including state ownership and close cleanup.
- Backend registry tests — 4/4 passed.
- Backend fleet tests — 4/4 passed.
- FFA mode tests — passed.
- Single-server match-isolation audit tests — 3/3 passed.
- Single-server validation — passed (8 Paper modules; proxy excluded from default reactor).
- Phase 0 structural audit — 26/26 passed.

Maven clean verify and live Paper tests were not run in this environment and are not claimed.
