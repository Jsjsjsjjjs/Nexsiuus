# NEXUS — Latest Knowledge Base

**As of:** 2026-12-20  
**Source of truth:** the complete project tree in `NEXUS_PROJECT_LATEST.zip`.

## 1. Architecture

NEXUS defaults to one Paper server running all game modes as plugins in one process. Root Maven coordinates are `dev.nexus:nexus-network:2.0.0`, Java release 21, Paper API `1.21.11-R0.1-SNAPSHOT`.

Default Maven modules (8):
1. `lobby`
2. `practice`
3. `bedwars`
4. `minigames`
5. `aim-trainer`
6. `ffa`
7. `parkour`
8. `map-importer`

`proxy/` and backend orchestration scripts are legacy/optional and excluded from the default reactor. Do not change the default topology to multiple backend servers.

## 2. Current phase

**Phase 5 — BedWars and Minigames multi-instance gameplay migration.**

### BedWars implementation present
- `BedwarsMatchState`: pure match/team/bed/elimination/respawn/winner/reset model.
- `BedwarsMatchController`: per-match controller, balanced team assignment, team capacity, start lock, placed-block tracking and reset.
- `MatchSessionRegistry`: multi-session registry with player/world ownership lookups and session lifecycle.
- `BedwarsArenaCoordinator`: arena provisioning, atomic join/start, join-available selection, elimination, finish/release and owner lookup.
- `BedwarsArenaRuntime`: session-owned team assignments, player roster, placed block keys, armor tiers and recent combat attribution.
- Active `Bedwars.java` has been wired to one controller/runtime and migrated for player admission/removal, team assignment lookup, combat attribution, armor tier, respawn, block ownership and round reset.

### BedWars gaps
The live adapter still has one configured match/world and plugin-global Bukkit resources. In particular, Bukkit team catalogue/presentation and alive flags, world references, scoreboards, NPC/shop entities, generators, countdowns and other scheduled tasks are not fully session-owned. Event routing is not yet comprehensively session-resolved. Do not claim simultaneous live BedWars matches are ready.

### Minigames implementation present
- Per-match state model and session registry support.
- `MinigameArenaCoordinator` provisions distinct worlds/sessions and owns state lifecycle operations.
- Main-thread lifecycle and event ownership protections exist.

### Minigames gaps
The live `Minigames.java` adapter still needs its event handlers, player/team/mode state, world references, scoreboards, timers, entities and reset resources extracted into independent session-owned runtimes. Coordinator foundation is not equivalent to live multi-instance gameplay.

## 3. Other project areas

- **Lobby:** single-server routing, safe spawn handling, persistent tagged NPCs and menu/route validation. Lobby owns global join/quit messaging in single-server mode.
- **Practice:** queue/challenge/duel lifecycle hardening, arena validation and JDBC lifecycle protection. Requested expanded kit definitions and isolated per-duel worlds remain incomplete.
- **FFA:** configured map selection/rotation and multiple modes. Map metadata coverage and live spawn verification still need work.
- **Parkour:** explicit join/start/leave entrypoints; no automatic routing of every player into Parkour on the shared server.
- **Map importer:** WorldEdit-backed, explicit and non-destructive import with manifest validation, dry-run and SHA-256 import ledger. It refuses overwriting changed/untracked worlds. Backup/restore is not implemented.
- **Maps:** 15 schematic assets and manifest entries. Pass 69 added schematic-relative candidate spawn metadata for all eight FFA maps, generated from the authored map-builder geometry. Spawn collision/headroom/fall-safety and balance still require live Paper verification.
- **Database:** shared schema/migration foundation exists; end-to-end website/profile/leaderboard integration is not accepted as complete.
- **Installer/CI:** Java 21/Maven 3.9+ build and staging scripts plus GitHub Actions workflows exist. Full Maven build is not verified in this environment.

## 4. Acceptance blockers (latest static preflight)

`python installer/acceptance.py` reported **12/17**:

1. Missing metadata for eight FFA maps: `ffa_colosseum`, `ffa_ashen_kingdom`, `ffa_voidlands`, `ffa_neon_district`, `ffa_desert_outpost`, `ffa_frostfall`, `ffa_netherforge`, `ffa_sakura_garden`.
2. Importer backup/restore is not implemented; current importer is deliberately non-destructive and refuses replacement.
3. Requested Practice kit definitions are incomplete (acceptance checks for `nethpot`, `diamond_pot`, `mace`, `uhc`, `smp`).
4. Full BedWars instance manager / live runtime extraction remains incomplete.
5. Full Minigames instance manager / live runtime extraction remains incomplete.

The preflight is static and does not replace compile or live-server acceptance.

## 5. Validation snapshot

- 27 Python regression tests: PASS, executed in batches (26 in one batch, final world-template copier test separately).
- 8 applicable structural validators: PASS.
- Backend registry validator: skipped because generated operator registry is absent.
- `python -m compileall -q scripts maps/tools`: PASS.
- JDK 21 compile of dependency-free BedWars state/controller/registry/runtime classes: PASS.
- Installer acceptance before Pass 69: 12/17. After FFA metadata coverage and correcting stale acceptance checks: 14/17; remaining static blockers are the requested Practice kit catalogue and BedWars/Minigames live instance integration.
- Full Maven/Paper reactor: NOT RUN; Maven executable unavailable.
- Live Paper integration: NOT RUN.

## 6. Important files

- `pom.xml` — default single-server reactor and optional legacy profile.
- `bedwars/src/main/java/dev/nexus/bedwars/Bedwars.java` — live BedWars Paper adapter.
- `bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaRuntime.java` — arena-owned BedWars data.
- `bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaCoordinator.java` — BedWars lifecycle/matchmaking foundation.
- `bedwars/src/main/java/dev/nexus/bedwars/MatchSessionRegistry.java` — session/player/world registry.
- `minigames/src/main/java/dev/nexus/minigames/MinigameArenaCoordinator.java` — Minigames coordinator.
- `map-importer/` — importer implementation and operating instructions.
- `maps/manifest.yml`, `maps/metadata/`, `maps/schematics/` — map source assets.
- `scripts/test_*.py` — regression suite.
- `scripts/validate_*.py` — structural validators.
- `installer/acceptance.py` — static phase acceptance preflight.
- `docs/CURRENT_ENGINEERING_STATUS.md`, `docs/PHASE_COMPLETION_MATRIX.md`, `docs/ROADMAP.md` — detailed engineering history and phase tracking.

## 7. Interpret old documentation carefully

The repository contains historical pass changelogs and older status paragraphs. They record incremental changes at the time they were written and can contain narrower or stale statements. For current status, prioritize source code, `CURRENT_ENGINEERING_STATUS.md`, the current validation report in this handoff pack, and this knowledge base. Never promote a foundation API or source-level structural test into a claim of live production functionality.

## Pass 70 update — BedWars Paper resource ownership

The active BedWars runtime now owns a `BedwarsArenaResources` object bound to its session and world. Scoreboards, shop NPC entities, and countdown/generator task handles are held by this resource owner; close cancels tasks and removes NPCs. Shop interaction checks session-owned NPC identity, and active gameplay world operations resolve through the resource-bound world. Round reset closes the prior owner before re-creating the runtime. This remains a single-active-arena adapter: Bukkit team catalogue/alive state and complete multi-session event routing are still open. Validation: 29/29 Python regression scripts, Python compileall, Phase 0 26/26, single-server validator, and resource contract 10/10. Maven/live Paper not run.

## Pass 71 update (2026-12-20)

BedWars team status is now authoritative in `BedwarsMatchController`/`BedwarsMatchState`. The Bukkit `BwTeam` wrapper retains map/config metadata only; duplicate alive, bedAlive, and active fields were removed. Respawn, elimination, win detection, generator activation, bed-break notifications, and scoreboard status read controller snapshots. Round cleanup relies on the session-owned runtime/controller reset. Validation: 30/30 Python regression scripts passed; Python compileall passed. Maven and live Paper were not run. Simultaneous live multi-arena support is still incomplete because match phase/countdown/timing and active-session adapter wiring remain global. Next: move match lifecycle/countdown/timing into per-session runtime and add session-aware event routing; then extract equivalent runtime ownership for Minigames.
