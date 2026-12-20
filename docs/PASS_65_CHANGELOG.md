# Pass 65 — BedWars resource lifecycle hardening

## Implemented
- BedWars arena resources now preserve each participant's pre-match scoreboard and restore it when that participant leaves or the plugin shuts down.
- The sidebar assignment path records the original scoreboard before applying the arena scoreboard.
- The countdown, generator loop, match heartbeat, scoreboard refresh, delayed respawn, and delayed match-end callbacks are registered with the arena resource owner for shutdown cancellation.
- Respawn callbacks now require the player to remain a member of the currently registered match.
- The delayed end-of-match callback captures and validates its session ID and runtime before performing round reset/routing, preventing stale callbacks from mutating a later session.

## Validation
- Python source/contract tests: run separately; see the handoff for exact outcomes.
- `compileall`: passed.
- Maven/Paper compilation and live-server verification were not available in this environment.

## Scope note
- This remains the project's required single-Paper-server architecture. The BedWars Bukkit adapter still has one active match runtime; this pass hardens resource ownership and stale-task behavior rather than claiming simultaneous live arena support.
