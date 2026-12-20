# Current engineering status

## Implemented in the current working tree

- Added `BedwarsArenaCoordinator` and `MinigameArenaCoordinator` as concrete per-match lifecycle APIs.
- Each coordinator provisions a fresh arena world through the existing allocator and attaches a distinct gameplay-state object to its session.
- BedWars player joins are assigned to the least-populated team, with deterministic tie-breaking.
- Both coordinators support player membership, start, elimination, finish, release, and lookup by player/world.
- Coordinator lifecycle operations enforce Paper main-thread execution and roll back registry membership when state membership fails.
- Added static regression coverage in `scripts/test_multi_arena_coordinators.py`.

## Still incomplete

The existing `Bedwars` and `Minigames` plugin entrypoints still run their original singleton event handlers and plugin-wide gameplay collections. The new coordinators are not yet the active queue/join/event execution path. To complete Phase 5, the event handlers, timers, scoreboards, team metadata, block tracking, player collections, and world references must move into per-session controllers. The current work must not be described as simultaneous multi-match gameplay being production-ready.

## Validation boundary

All repository Python `test_*.py` scripts pass, including the new coordinator contract test. Phase 0 and single-server structural validation pass. Maven is not installed in this environment, so Java compilation/dependency resolution was not run. No live Paper server was available for gameplay tests.

## Plugin bug-fix update

- Fixed a single-server join collision where Parkour previously teleported every server joiner out of the lobby and into the course.
- Added explicit Parkour join/leave commands and corrected lobby NPC/menu actions to use them.
- Fixed FFA's unsafe fallback to the first loaded Bukkit world; FFA now only selects configured FFA worlds and refuses entry when none are available.
- Added `scripts/test_single_server_plugin_entry_safety.py` and documented the changes in `docs/PLUGIN_BUGFIXES.md`.


### Shared-server lifecycle hardening (2026-12-19)

- Corrected join/quit broadcast ownership: game modules no longer hide global connection messages when `single-server-mode` is enabled; Lobby remains authoritative.
- Practice and FFA quit handlers now avoid processing players who were not participating in those modes. Practice asynchronous database callbacks are guarded against plugin shutdown races.
- Python regression suite passes after these changes. Java compilation and live Paper validation remain outstanding in this environment.


### Practice JDBC lifecycle hardening

The Practice database wrapper now serializes submission and close, rejects post-close work with a failed future, and performs idempotent connection cleanup on its single JDBC executor. Database initialization completion is marshalled through the plugin's guarded main-thread callback. Static regression coverage was added. This does not replace a live MySQL/Paper shutdown test.


## BedWars session-state contract hardening

- Added explicit per-team elimination and sole-winner queries to the isolated `BedwarsMatchState` model.
- Added `canRespawn(UUID)` so respawn eligibility is derived from the owning team's bed state and membership, rather than inferred from global plugin state.
- Made bed destruction idempotent and covered it with a JDK-executed regression harness.
- Added `scripts/test_bedwars_session_state.py`, which compiles the pure Java state/registry classes and exercises team assignment, bed destruction, final elimination, winner detection, capacity, lifecycle transitions, and index cleanup.
- This hardens the session model; it does not yet migrate the active BedWars event handlers away from their legacy singleton collections.


### BedWars session-state consistency follow-up

- When a round starts, teams without an assigned player are now marked bedless in both the Bukkit-facing team model and the session-owned `BedwarsMatchState`. This prevents the registry-attached state from reporting a respawnable bed for a team that was inactive at round start.
- Extended the Java-executed BedWars state regression test to cover both teams' bed-state transitions and session membership snapshots.
- This is a consistency fix, not completion of multi-match BedWars: the active plugin still owns one live Bukkit gameplay controller and its event handlers are not yet fully extracted into independent session controllers.


## BedWars winner-state correctness follow-up

- Added an explicit surviving-team count to the per-match BedWars state model.
- Match completion now requires exactly one surviving team; a zero-survivor outcome is treated as a draw/abort rather than incorrectly reporting a completed winner state.
- Extended the dependency-free Java regression harness to cover both a sole winner and a zero-survivor match.
- This hardens the state model only; it does not complete the broader migration of every BedWars gameplay subsystem into independent live arena controllers.


### Lobby core spawn safety follow-up (2026-12-19)

- Lobby spawn resolution now tolerates a missing `spawn` configuration section and a configured world that is not loaded. It logs a warning and falls back to a loaded world's spawn; if no worlds are available, it returns no location instead of dereferencing a null world.
- Join, `/spawn`, hub provisioning, and void recovery now handle an unavailable spawn safely. Void recovery remains in the player's current world unless the configured lobby spawn belongs to that same world.
- Added `scripts/test_lobby_core_safety.py`.
- Corrected CI documentation to describe the eight-module default single-server Maven reactor and moved the final Java state-model test ahead of artifact staging, so a failed test cannot leave a seemingly releasable bundle.

Java/Maven compilation remains unverified in this environment because Maven is not installed and outbound DNS/network access is unavailable.


## Imported map terrain protection follow-up

- Added entity- and block-origin explosion handlers for enabled manifest-managed map worlds. Explosions can still apply entity damage, but their block-destruction lists are cleared so TNT and other explosions cannot alter protected map terrain.
- Added the LobbyCore spawn-safety and imported-map protection regression scripts to the required GitHub Actions validation path.
- This is a global map-terrain protection rule; BedWars/Spleef gameplay exceptions remain explicitly controlled by their gameplay event handlers.

### Managed-map protection gameplay compatibility

Fixed a priority interaction where the Map Importer correctly cancelled all placement
inside managed map worlds, but BedWars did not explicitly re-enable validated player
placements. Active BedWars participants can now place tracked blocks after match,
membership, and height checks; custom TNT placement remains cancelled and is handled
by the plugin. Regression coverage verifies the ordering and tracked-block path.


### BedWars respawn eligibility correction (Pass 68)

- Corrected `BedwarsMatchState.canRespawn(UUID)` to require the player to remain in the team's alive set as well as the roster and an intact bed. A finally eliminated player can no longer be treated as respawn-eligible merely because their team's bed remains.
- Added a focused JDK-executed regression harness and extended the existing BedWars session-state test.
- Added the focused test to the required GitHub Actions CI workflow.
- Validation in this environment: all 24 Python regression scripts pass, including the JDK-compiled BedWars/Minigames state tests; Python compilation passes. The installer acceptance preflight still reports known blockers (missing metadata for eight FFA maps, importer backup/restore, requested Practice kit definitions, and active multi-instance managers). Maven and live Paper validation remain outstanding.


## BedWars controller migration follow-up

- Added `BedwarsMatchController` as the per-arena owner of BedWars gameplay state and placed-block tracking.
- `BedwarsArenaCoordinator` now creates and operates controllers rather than constructing bare state objects.
- `MatchSessionRegistry.Session` exposes the controller while preserving the existing state accessor for compatibility with current handlers and Minigames.
- Controller-level join assignment is balanced deterministically, start locks further joins, block tracking is idempotent, and round reset clears only that controller's transient state.
- This is the controller foundation, not completion of the live `Bedwars.java` event-handler migration: the legacy active plugin still has singleton fields and must be moved onto session-resolved controllers before simultaneous live matches are production-ready.

## Live BedWars controller integration (current implementation batch)

- The active `Bedwars` plugin now constructs one `BedwarsMatchController` for its configured live match and attaches that controller to `MatchSessionRegistry`; it no longer attaches a bare state object.
- Queue joins are assigned by the controller using deterministic least-populated-team selection and the configured per-team capacity. The Bukkit-facing team roster is resolved from that authoritative assignment rather than reassigning players during game start.
- Match start, final elimination, bed destruction, respawn eligibility, disconnect cleanup, placed-block tracking, and round reset now route through the active controller.
- The controller's runtime block-key index and pure state index are updated together and cleared together on round reset.
- Updated `scripts/test_gameplay_state_integration.py`, `scripts/test_live_session_wiring.py`, and the JDK-executed controller harness to verify the active controller wiring and team-capacity behavior.
- Validation for this batch: all 25 Python regression scripts and all 8 applicable structural validators pass; Python compilation passes; the JDK-executed BedWars controller/state harnesses pass.
- Scope boundary: the current plugin entrypoint still provisions one active BedWars match per plugin instance. The controller is now the live match's authority, but dynamic multi-arena matchmaking and extraction of all Bukkit runtime resources (timers, NPCs, scoreboards, world handles) into multiple simultaneous live controllers remain subsequent Phase 5 work. Full Maven reactor compilation is still outstanding because Maven and cached Paper API dependencies are unavailable in this environment.

## Latest implementation update — BedWars coordinator lifecycle hardening

- Hardened `BedwarsArenaCoordinator` joins so session registration and team assignment are atomic: missing controllers or failed/capacity-limited assignments do not leave a player indexed in the session.
- Added an explicit team-capacity join overload and a default capacity derived from the session capacity and configured controller team count. The session-wide capacity remains the final hard cap.
- Enforced Paper main-thread access before every coordinator join path touches the thread-confined session registry.
- Tightened start sequencing: a session is only marked `PLAYING` after its controller starts successfully; controller rejection or an exception returns the session from `STARTING` to `WAITING`.
- Added a dedicated coordinator contract regression test and updated the multi-arena coordinator audit for the capacity-aware API.
- This improves the reusable arena coordinator, but it does **not** yet make the live `Bedwars` Bukkit event handlers multi-arena. The active plugin runtime still owns one configured world and one set of Bukkit gameplay collections; per-session event routing remains the next major Phase 5 migration.

## BedWars per-arena runtime ownership

- Added `BedwarsArenaRuntime`, attached directly to each BedWars `MatchSession`.
- Runtime now owns its player-to-team assignments and placed-block keys alongside its dedicated match controller.
- `BedwarsArenaCoordinator` provisions and attaches the runtime for every allocated arena, routes joins through it, and removes participants through the owning runtime.
- Session exposes the runtime as an optional arena-owned object; legacy controller/state accessors remain for compatibility.
- The live `Bedwars.java` event adapter still contains legacy plugin-global collections and remains a migration target. This batch establishes the per-session runtime boundary but does not claim full Bukkit event isolation.

## BedWars live adapter runtime ownership — 2026-12-19

- The live `Bedwars` Paper adapter now constructs and attaches a `BedwarsArenaRuntime` to its registered session during enable and round recreation.
- Live participant admission routes team assignment through `arenaRuntime.join`; failed team resolution rolls back both runtime and registry membership.
- Disconnect cleanup routes controller membership removal through the arena runtime after recording active-match elimination.
- Placed-block tracking and round reset now route through the attached runtime, while Bukkit `Block` references remain in the adapter for explosion/event handling.
- This is a single-active-arena adapter migration step, not a claim of complete simultaneous multi-arena event routing. Bukkit team presentation, scoreboards, NPCs, combat attribution, generator/countdown tasks, and world references remain adapter-global and must be moved into per-session Paper runtime objects before multiple BedWars matches can safely run concurrently.

### BedWars live roster/combat migration (2026-12-20)

- Removed plugin-global `teamOf`, `players`, `armorTier`, and `lastHit` maps/sets.
- Added runtime-owned armor-tier and recent-hit metadata with player membership guards.
- Updated live BedWars join/quit, damage attribution, death, shop access, starter
  equipment, and scoreboard iteration to resolve state through `BedwarsArenaRuntime`.
- The Bukkit `BwTeam` catalogue and alive display remain adapter-owned and still
  require a full per-session conversion before simultaneous arenas are supported.

## BedWars session-owned Paper resources — Pass 70

- Added a Paper resource owner attached to `BedwarsArenaRuntime`, bound to a concrete world and validated against the runtime session ID/world name.
- Moved scoreboards, shop NPC references, countdown/generator task handles into the resource owner; resource close cancels tasks and removes its shop NPCs.
- Live shop interaction now checks NPC ownership through the active session resource. Gameplay world lookups for entity spawning, item drops, nearby-entity checks and TNT creation now resolve through the session resource binding.
- Round reset closes the previous resource owner before creating the next runtime.
- Validation: all 29 Python regression scripts pass; Python compileall, Phase 0 (26/26), single-server validation and the new 10/10 resource contract pass.
- Scope boundary: Bukkit team catalogue/alive state and complete multi-session event dispatch remain unextracted. This is not production-ready simultaneous BedWars. Maven and live Paper tests remain outstanding.

## Pass 71 — BedWars team-state authority (2026-12-20)

The live BedWars adapter no longer keeps duplicate mutable team alive/bed/active state. It reads team snapshots from the session-owned `BedwarsMatchController`; elimination and bed destruction mutate only that authoritative state. Generator activation, respawn eligibility, win checks, bed notifications, and scoreboard status now derive from the controller. All 30 Python regression scripts pass. Maven and live Paper validation were not run. This does not yet provide simultaneous live multi-arena BedWars; global match phase/countdown fields and single-active-session wiring remain.

## Pass 72 — map verifier schema compatibility

Fixed `maps/tools/verify_maps.py` to recognize the current FFA metadata schema, which intentionally has no legacy `type` key. FFA spawn candidates flagged for operator verification are explicitly deferred by the static verifier; all other supported map types continue through coordinate checks. `validate_manifest.py` passes for 15 unique maps, and `verify_maps.py` completes with zero static failures. Live FFA spawn verification remains outstanding. See `docs/PASS_72_CHANGELOG.md`.
