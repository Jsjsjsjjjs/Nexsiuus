# Pass 70 — BedWars Paper resources become session-owned

## Implemented

- Added `BedwarsArenaResources`, a Paper-facing resource owner bound to one match session and one concrete world.
- Attached resources to `BedwarsArenaRuntime` with strict session/world identity checks; a runtime cannot be rebound to another resource owner.
- Moved player scoreboard ownership, shop NPC identity/entity ownership, and scheduled task handles out of plugin-global collections and into the active arena resource owner.
- Shop interactions now validate the clicked NPC against the active session's resource registry.
- Generator and countdown tasks are registered with their owning arena resources. Resource shutdown cancels owned tasks and removes owned shop entities.
- Round reset closes the old resource owner before the next session runtime is created.
- Added `gameWorld()` so gameplay world operations resolve through the active session's resource binding rather than directly through the bootstrap world field.
- Updated the dependency-free BedWars state harnesses with a Paper-resource stub, keeping pure state tests independent of Paper API classes.
- Added `scripts/test_bedwars_session_resources.py` for the new ownership contract.

## Validation

- Python regression scripts: 29/29 passed.
- New BedWars resource contract: 10/10 passed.
- Python compileall: passed.
- Phase 0 structural audit: 26/26 passed.
- Single-server validator: passed (8 Paper modules; proxy excluded from default reactor).
- Installer static acceptance remains 14/17; Practice kit catalogue and full live BedWars/Minigames instance managers remain open.

## Boundary

This pass advances the live BedWars adapter's resource ownership but does not complete simultaneous multi-arena BedWars. The Bukkit-facing team catalogue/alive model and several match-wide settings still belong to the plugin adapter, and full event routing across multiple concurrently active BedWars sessions is not complete. Maven compilation and live Paper testing were not run in this environment.
