# NEXUS Pass 59 — Match registry lifecycle and shutdown safety

## Implemented
- Added `cancelStart(sessionId)` to both BedWars and Minigames session registries. A reserved `STARTING` session can return to `WAITING` after a cancelled countdown, while invalid lifecycle transitions remain rejected.
- Added `closeAll()` for deterministic plugin-shutdown cleanup. It closes every registered session using the existing close path, clears player/world indexes, stops attached gameplay state, and then checks registry consistency.
- Added `assertConsistent()` to detect session/world index drift, missing player mappings, and orphan player mappings.
- Expanded the dependency-free Java registry harness to exercise cancellation/retry, capacity preservation, index invariants, and bulk shutdown cleanup for both modules.

## Validation
- Match session registry Java harnesses: PASS (2/2).
- Match state model Java harnesses: PASS (2/2).
- Gameplay state integration and disconnect lifecycle audits: PASS.
- FFA mode tests: PASS.
- Backend registry tests: PASS (4/4).
- Backend fleet tests: PASS (4/4).
- Single-server isolation audit: PASS (3/3).
- Single-server structural validation: PASS.
- Phase 0 structural audit: PASS (26/26).

## Scope and limitations
- This improves the session registry foundation; the current BedWars and Minigames Bukkit event handlers still operate their existing single configured match. It does not claim live simultaneous arena gameplay, world cloning, physical map reset, or automated arena recycling.
- Maven dependency resolution/compilation and live Paper/WorldEdit testing were not performed in this environment.
