# NEXUS — Plugin Implementation & JAR Build Handoff

## Assignment

Take ownership of the eight Paper plugin modules in this pack. Improve, complete, debug, and integrate their implementation according to this handoff and the included architecture/operations documents. Then build the actual deployable plugin JARs and return them with the modified source tree and build/test evidence.

This is an implementation task, not a documentation-only review. Make source changes wherever required. Do not merely report recommendations, TODO lists, or static analysis results.

## Non-negotiable architecture

- **One Paper server process.** All eight plugins run together on the same Paper server.
- Do not introduce BungeeCord/Velocity routing, remote backend fleets, Redis-based cross-server orchestration, or a multi-server deployment requirement.
- Use local world transfers and in-process services/events.
- Java 21; target the Paper API version pinned in the root `pom.xml` unless a demonstrated compatibility issue requires a coordinated, documented change.
- Preserve existing plugin names, commands, permissions, configuration compatibility, map identifiers, and user-facing behavior unless a fix requires a migration. Document any unavoidable breaking config change.
- Do not fabricate map coordinates or claim that schematic assets are already imported as live worlds.

## Plugin modules to complete

1. `lobby/` — central hub, menus/NPC routing, safe local-world navigation.
2. `practice/` — practice queue/duels, kits, arena lifecycle, database safety.
3. `bedwars/` — BedWars teams, beds, generators, shops, combat, match lifecycle.
4. `minigames/` — game modes, player lifecycle, timers, scoreboards, arena lifecycle.
5. `aim-trainer/` — aim trainer gameplay and configuration.
6. `ffa/` — FFA modes, map selection/rotation, spawn safety.
7. `parkour/` — parkour entry, checkpoints, timing and exit behavior.
8. `map-importer/` — safe WorldEdit-backed map import and validation.

## Highest-priority implementation: BedWars and Minigames

The existing coordinators, session registries, allocators and runtime foundations are not enough by themselves. The live Bukkit event adapters must use them as the actual source of ownership.

### BedWars requirements

- Complete `BedwarsArenaRuntime` as the owner of all mutable state/resources for one match session: world, team roster and team state, bed status, placed blocks, generator state/tasks, shop/NPC entities, scoreboard/objectives/teams, timers/tasks, player membership/alive/respawn state, and other arena-scoped metadata.
- Remove plugin-global singleton gameplay collections and global `activeSessionId` assumptions from live event paths.
- For every player event, resolve the session using player UUID; for world/block/entity events, resolve using the owning world/session. Ignore events that do not belong to a registered active session.
- Commands, interactions, combat attribution, block place/break, bed destruction, generators, respawns, eliminations, team assignment, scoreboard refresh, countdown, match end and reset must all operate on the resolved runtime only.
- A delayed callback must capture a session identity/generation and verify that the same runtime is still registered, active and owns the relevant player/world before mutating anything.
- Match reset/release must cancel tasks, remove owned entities, restore player scoreboards/inventory/state as appropriate, clear runtime data, unload/delete only managed worlds, and never affect another session.
- Queue/match creation must provision and register a runtime before players are admitted. Roll back world/session/player changes atomically on failure.

### Minigames requirements

- Complete `MinigameArenaRuntime` as the authoritative owner of mode, lifecycle state, world, waiting/spawn locations, player/alive sets, floor/block state, scoreboards, tasks, entities, countdown and mode-specific mutable data.
- Remove plugin-global state fields/collections that can diverge across sessions. A small plugin-level service/registry is acceptable; mutable match state is not.
- Route join/quit, movement, damage, block interaction, mode-specific events, commands, scoreboards and all scheduled callbacks through the owning player/world session.
- Ensure delayed tasks validate runtime identity/generation and are tracked/cancelled by that runtime.
- Runtime close must be idempotent; closed runtimes cannot accept tasks/entities/players. Recycle only after registry membership and loaded-world player checks pass.
- Provision/attach runtime before admitting players; roll back partial failures.

### Shared session invariants

- A player belongs to at most one active game session across the relevant game plugin's registry.
- A world belongs to at most one active session.
- Session membership and state transitions are atomic from the main-thread perspective.
- Do not recycle STARTING or PLAYING sessions. Release only an empty WAITING or ENDING session after all player/entity/task/resource cleanup succeeds.
- Never delete an untracked or modified world. Keep the map-importer's safe ownership/hash protections.
- No stale timer, respawn, generator, scoreboard or delayed-end callback may mutate a replacement session.
- On plugin disable, close all runtimes and restore players safely.

## Remaining known work to verify and complete

- FFA: supply/validate metadata for the eight currently flagged maps (`ffa_colosseum`, `ffa_ashen_kingdom`, `ffa_voidlands`, `ffa_neon_district`, `ffa_desert_outpost`, `ffa_frostfall`, `ffa_netherforge`, `ffa_sakura_garden`). Do not invent spawn positions; implement explicit admin verification/configuration flow and mark incomplete maps unavailable until valid metadata exists.
- Map importer: implement safe backup/restore if feasible without weakening existing no-overwrite protections. Include manifest/hash validation, rollback on partial import, and tests. Never overwrite untracked/changed worlds silently.
- Practice: verify all configured kits and their item/effect definitions, queue/duel rollback, disconnect handling, arena cleanup and database lifecycle. Ensure kit IDs remain stable.
- Lobby: verify all destinations exist and are enabled before routing; prevent players from being stranded on missing worlds; verify persistent NPC/entity cleanup and menus.
- Aim Trainer and Parkour: verify command/permission registration, world isolation, disconnect/disable cleanup and config defaults.
- Across all modules: inspect plugin.yml commands/permissions/dependencies, config defaults, null handling, scheduler safety, async Bukkit API access, memory/resource leaks, and Paper 1.21.11 compatibility.

## Build and test requirements

1. Build the default eight-plugin reactor from the root:
   `mvn -U clean verify`
2. Use JDK 21 and Maven 3.9+; resolve Paper and WorldEdit dependencies.
3. Fix all compilation and test failures. Do not skip failing modules or hide failures with `-DskipTests`.
4. Run the included/available regression checks and add tests for each bug fixed, especially session ownership, stale callbacks, cleanup, rollback, and single-server architecture.
5. Produce exactly the eight plugin JARs from the default reactor and list their names, sizes, and SHA-256 hashes.
6. Return the complete modified source pack plus a separate `plugins/` folder containing the eight built JARs, build log, test report, and concise changelog.
7. If a live Paper server is unavailable, clearly separate compile/test results from live-server checks still required. Do not claim live validation.
8. Do not mark the pack final until the default reactor builds successfully and the known acceptance blockers are either fixed or explicitly documented as requiring operator-supplied map data/live-server verification.

## Required deliverables

- Updated source for all eight plugin modules.
- Eight compiled JARs (or a precise build blocker report if dependency/build environment prevents compilation).
- `BUILD_REPORT.md` containing exact JDK/Maven/Paper versions, commands, pass/fail results, test names and remaining manual checks.
- `CHANGELOG.md` describing actual code changes by plugin.
- SHA-256 manifest for every JAR.

## Included reference documents

- `docs/MULTI_ARENA_RUNTIME.md` — current coordinator/runtime integration boundary.
- `docs/SINGLE_SERVER_IMPLEMENTATION.md` — mandatory deployment topology.
- `docs/PLUGIN_BUGFIXES.md` — prior fixes and ownership notes.
- `docs/PRACTICE_OPERATIONS.md` — Practice operational contract.
- `docs/MAP_METADATA_CONTRACT.md` — map metadata contract.
- `docs/LATEST_HANDOFF.md` and `docs/PASS_66_CHANGELOG.md` — snapshot context.
- `single-server/configs/` — intended single-server plugin configuration bundle.

## Important honesty rule

Do not label source-level harnesses as a successful Paper build. Do not claim a plugin is complete just because it compiles. Report what was actually changed and tested, and return the built artifacts.
