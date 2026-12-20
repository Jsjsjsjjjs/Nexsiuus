# Pass 63 — Live single-match session lifecycle wiring

## Implemented

- Connected the existing BedWars and Minigames runtime handlers to their `MatchSessionRegistry` instances.
- Each plugin now registers its configured active match against its loaded gameplay world and configured capacity.
- Player joins and departures are mirrored into the session participant index.
- Countdown start, cancellation, transition to PLAYING, and match ENDING are mirrored into the registry.
- At round completion, the ended session is closed and a fresh WAITING session is registered against the same configured world, allowing the existing single-world round loop to continue without stale session state.
- Plugin shutdown cancels the countdown task and closes registry sessions.
- Added `scripts/test_live_session_wiring.py` to guard the runtime integration points.

## Scope and limitations

This is live lifecycle integration for the existing one-world/one-match-per-plugin configuration. It does **not** yet create simultaneous arena instances, route players between different match worlds, or make all event handlers session-scoped. The `ArenaSessionAllocator` remains groundwork for the next multi-arena integration stage. Physical arena restoration is still separate from the in-memory round-state reset.

## Validation

Run the source-level regression scripts from the project root. Maven compilation and live Paper testing are not claimed by this pass.
