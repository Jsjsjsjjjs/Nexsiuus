# NEXUS — Current Handoff

**Snapshot date:** 2026-12-20  
**Project version:** `dev.nexus:nexus-network:2.0.0`  
**Topology:** one Paper server; eight plugins in the default Maven reactor.  
**Current engineering phase:** Phase 5 — BedWars and Minigames live multi-instance gameplay migration.

## What this pack contains

- `NEXUS_PROJECT_LATEST.zip`: complete source snapshot of the latest project tree, including plugins, maps, configs, scripts, tests, CI and project documentation.
- `LATEST_KNOWLEDGE.md`: current architecture, implementation facts, known gaps and operational boundaries.
- `MEMORY_CONTEXT.md`: durable continuation instructions and project constraints for a new chat/branch.
- `IMPLEMENTATION_PACK_INDEX.md`: source/module inventory and where implementation work lives.
- `VALIDATION_REPORT.md`: checks actually executed for this snapshot, plus checks not possible in this environment.

## Current state — read before changing code

The 20 December update added metadata for all eight FFA maps, wired FFA to consume runtime-registry spawn metadata, and added a CI contract test. The importer already contains backup/restore. See `docs/IMPLEMENTATION_UPDATE_2026-12-20.md`.

BedWars has a reusable multi-arena coordinator and session-attached `BedwarsArenaRuntime`. The active `Bedwars.java` adapter has been migrated for player/team roster, armor tier, combat attribution, match controller, player lifecycle and placed-block ownership. However, the active Bukkit adapter still has one configured live arena and adapter-global Bukkit presentation/runtime resources. The project is **not** yet accepted as supporting simultaneous independent live BedWars matches.

Minigames has isolated state models, a session registry and a coordinator foundation, but its live event handlers still require equivalent per-session runtime extraction and routing. Do not infer production multi-instance support from coordinator/state tests alone.

## Immediate next engineering work

1. Continue BedWars extraction: put Bukkit team definitions/state, world handles, scoreboards, NPC/shop entities, generator tasks, countdown tasks and other arena resources behind a session-owned Paper runtime.
2. Change every BedWars event/command/task path to resolve the owning session by player or world. Do not use a singleton `activeSessionId` as the routing authority for all arenas.
3. Add lifecycle cleanup for tasks, entities, scoreboards, players and world resources on finish/release; make round reset deterministic and isolated.
4. Connect queue/matchmaking to actual runtime provisioning and live event dispatch, not only the pure coordinator API.
5. Apply the same live-runtime migration to Minigames.
6. Run the full Maven reactor on a build host with Maven 3.9+, JDK 21 and Paper/WorldEdit repository access; fix all compile failures before claiming a plugin build.
7. Perform live Paper validation only after source/build work is ready. Manual server checks are not a reason to stop source implementation.

## Validation honesty

The Python regression suite was executed in batches: 26 tests passed in one batch and the world-template copier test passed separately (27 total). Eight applicable structural validators passed; `validate_backend_registry.py` was skipped because no operator-generated backend registry exists in the source snapshot. Python `compileall` passed. The dependency-free BedWars core classes, including `BedwarsArenaRuntime`, compiled with JDK 21. Maven is not installed in this environment, so the full Paper plugin reactor was not built. No live Paper server test was performed.

The static installer preflight now reports **17/17 source/config indicators** after FFA metadata and importer backup/restore checks were corrected. This is not production acceptance: BedWars and Minigames live adapters still use one active match/world per module, and FFA spawn pads require in-game inspection.

## Working rules

- Implement actual source/build/test changes; do not substitute status-only passes.
- Skip only checks that genuinely require a live/manual environment and continue implementing everything possible.
- After a meaningful implementation batch, report a concise checklist and truthful validation results.
- Preserve the single-Paper-server architecture. The optional legacy proxy profile is not the default deployment.
- Never claim a successful Maven/Paper build unless it was actually run and passed.
- Treat the checked-in source as authoritative; historical pass notes can be stale or narrower than the current state.
