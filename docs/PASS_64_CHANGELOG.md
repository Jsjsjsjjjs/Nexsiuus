# Pass 64 — Attach gameplay state to its owning session

## Implemented

- BedWars now attaches its `BedwarsMatchState` to the corresponding registry session immediately after initial session creation.
- Minigames now attaches its `MinigameMatchState` in the same way.
- Both plugins repeat the attachment when a completed round creates its next WAITING session.
- This activates the existing registry-owned state lifecycle: closing a session stops the state model, and each new session exposes the correct model through `Session.matchState()`.
- Extended the live-session source audit to require the attachment hook.

## Scope

This fixes a missing ownership link in the existing one-active-match runtime. It does not make the plugins multi-arena: event handlers, world references, timers, teams, scoreboards, and physical resets still use plugin-wide fields. The allocator remains not yet used by the live queue/gameplay flow.

## Validation

Source-level checks only. Maven compilation and live Paper tests were not run in this environment.
