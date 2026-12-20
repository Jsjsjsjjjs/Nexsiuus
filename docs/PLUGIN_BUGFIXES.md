# Plugin bug fixes — single-server entry and world safety

## Fixed

### Parkour entry collision with the lobby
- In single-server mode, `Parkour` no longer treats every Paper `PlayerJoinEvent` as a request to enter the course.
- Added explicit `/parkour join` (also `/parkour start`) and `/parkour leave` (also `/parkour exit`) flows.
- Updated both lobby NPC and selector-menu actions to run `parkour join`.
- Leaving Parkour clears its run state and restores player collision before returning to the configured local lobby world.
- Standalone legacy mode retains automatic course entry and BungeeCord return behavior.
- Course entry now reports an actionable message if start/finish coordinates are not configured.

### FFA map fallback could target the wrong world
- FFA no longer falls back to the first loaded Bukkit world when its configured active map is unavailable.
- The selected world must belong to the explicitly loaded FFA map set.
- If no verified FFA world is loaded, joining/respawning now stops with a clear message rather than teleporting the player to the lobby or an unrelated world.
- If the configured active map is unavailable but another configured FFA map is loaded, the first available configured FFA map is used.

## Regression coverage

`scripts/test_single_server_plugin_entry_safety.py` verifies the single-server entry guards, explicit Parkour join/leave commands, lobby actions, and FFA no-cross-world fallback.

## Validation boundary

Python regression scripts and structural validators can verify source contracts, but cannot replace a Maven Java build or live Paper gameplay test. Those remain required before deployment.


## Shared-server disconnect and callback isolation follow-up

- Game plugins now suppress Bukkit's global join/quit broadcast only in legacy standalone mode. In single-server mode, the Lobby plugin remains the sole owner of those global messages.
- Practice disconnect handling now exits immediately for players with no Practice queue, challenge, or duel state, avoiding unrelated lobby disconnect cleanup. Its JDBC-to-main-thread callback helper discards completions after plugin shutdown and catches scheduler shutdown races. Ranked database initialization also ignores late completion after disable.
- FFA disconnect handling now exits before kill attribution and persistence for players with no FFA world or FFA runtime state.
- Regression coverage asserts shared-server message ownership and unrelated-player disconnect isolation.


## Practice database shutdown safety

- Practice JDBC submissions are serialized against database shutdown. Calls made after close now receive a failed future rather than being submitted to a stopped executor.
- Database close is idempotent and queues connection cleanup behind in-flight JDBC work before shutting down the executor.
- Ranked database initialization completion is handed back to the Paper main thread through the guarded scheduler helper before updating plugin state or logging readiness.


## BedWars inactive-team bed-state synchronization

At round start, teams that receive no players are now marked bedless in both the runtime team model and the attached `BedwarsMatchState`. The session-owned state can no longer claim that an inactive team's bed is available for respawns. Regression coverage checks the bed state for both teams and verifies session membership snapshots.

### BedWars placement compatibility with managed-map protection

The Map Importer cancels block placement in managed map worlds at LOWEST priority.
BedWars now explicitly re-allows ordinary placement only after confirming that the match
is playing, the player belongs to that match, and the configured build-height limit is
respected. TNT remains handled as a custom placement action and stays cancelled as a
vanilla block placement. This preserves protected map terrain while allowing BedWars
players to build during an active match.

### Live BedWars controller wiring

The active BedWars plugin now attaches a `BedwarsMatchController` to its session and uses it for team assignment, match start, elimination, bed destruction, respawn checks, disconnect cleanup, placed-block tracking, and round reset. Team capacity is enforced during queue assignment. This removes the previous duplicate team assignment at game start and makes the active match controller the authority for pure gameplay state. Dynamic provisioning and simultaneous live multi-arena runtime resources remain in progress.

### BedWars coordinator: atomic player assignment and start rollback

The reusable arena coordinator now checks for an attached controller before reserving a player, applies a team-capacity limit during least-populated-team assignment, and removes the session reservation when assignment fails. Coordinator registry access is main-thread guarded. Match startup now publishes the session as `PLAYING` only after the controller accepts the start; failed starts return the reservation to `WAITING` rather than leaving a half-started session.

### BedWars arena runtime ownership
- Added a session-attached `BedwarsArenaRuntime` so player/team membership and placed-block tracking are owned by each arena instance.
- Coordinator provisioning, matchmaking joins, and participant departures now use that runtime rather than mutating the controller directly.
- Runtime/controller/session identifiers and world names are validated at attachment time.

## BedWars runtime integration

The live BedWars adapter now attaches `BedwarsArenaRuntime` to its session and uses it for player/team admission, player removal, placed-block bookkeeping, and round reset. The Bukkit `Block` identity set remains in the adapter because event callbacks require live block references. Full multi-arena support is still pending migration of remaining Bukkit presentation/entity/task state and event dispatch to the owning session.

## BedWars arena-owned roster and combat metadata

The live BedWars adapter no longer keeps plugin-global player/team, armor-tier,
or last-hit collections. `BedwarsArenaRuntime` now owns the participant roster,
team IDs, armor tiers, and recent combat attribution. The Paper adapter resolves
its configured `BwTeam` view from the runtime's team ID and reads the participant
snapshot from the runtime. Join, quit, shop, damage, death, respawn, and scoreboard
paths now use that runtime-backed view. Runtime departure clears player-scoped
combat metadata, and round reset clears all runtime-owned transient data.

This is a single active Paper adapter migration step, not proof of simultaneous
multi-arena event routing; the plugin's global Bukkit world, team catalogue,
scoreboards, NPC collection, and task lifecycle still need session-scoped owners.
