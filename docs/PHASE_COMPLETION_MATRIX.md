# NEXUS phase completion and acceptance matrix

This matrix is deliberately evidence-based. A phase is not marked complete merely because documentation or a configuration placeholder exists. Run `python3 installer/acceptance.py` for a read-only static preflight. A clean Maven build and live server tests are separate gates.

| Phase | Scope | Current evidence | Status |
|---|---|---|---|
| 0 | Repository audit, dependency/build baseline, proxy consistency | Baseline inventory plus Pass 28 structural audit (23/23 checks), explicit Java 21 compiler-plugin pin, and module-entrypoint validation are documented. Maven clean verify and live runtime regression tests have not run in this environment. | PARTIAL — build/runtime gates open |
| 1 | Manifest, all map metadata, safe importer, dry-run, hashes, backup/restore, registration | 15 manifest entries and schematic files exist. All eight FFA maps now have schematic-relative candidate spawn metadata generated from the authored map-builder geometry; all paths and coordinates pass the new metadata contract test. Importer supports non-mutating `--dry-run`, SHA-256 idempotency, backup-first replacement, and conservative restore-to-missing-folder. Live geometry/spawn verification and import/recovery rehearsal remain open. | PARTIAL — metadata coverage implemented; live import/recovery gate open |
| 2 | Shared registry and startup validation across game modules | Manifest is a common source, but runtime adapters and startup validation are incomplete. | PARTIAL |
| 3 | FFA mode/map separation, independent stats/populations | Current FFA plugin is still primarily a single configured kit/world lifecycle. FFA metadata and kit rules are not authoritative. | NOT COMPLETE |
| 4 | Practice kit catalog, queues, per-kit rating, isolated arenas | Existing six kits remain. New rulesets are not safely specified and simultaneous arena isolation is not proven. | NOT COMPLETE |
| 5 | BedWars/Minigames multi-instance lifecycle and reset | Session registry, allocator, world manager, per-match state models, and dedicated BedWars/Minigames arena coordinators now exist. Coordinators provision isolated worlds, attach independent state, manage player membership, balanced BedWars team assignment, lifecycle transitions, and world/player lookup. Existing plugin event handlers still use singleton world/player/team/timer collections and do not invoke these coordinators as the active join/event path. | IN PROGRESS — coordinator API implemented; live gameplay integration and reset pool open |
| 6 | Lobby NPCs, selectors, proxy registry | Pass 26 fixes configured NPC provisioning, adds six selector menus and validates NPC/menu/route/command references. Proxy availability/full-server handling and live transfer tests remain open. | PARTIAL |
| 7 | Shared DB migration and authoritative website integration | Additive SQL migration scaffold added. Existing Practice schema and website data paths still require adapter implementation, migration rehearsal and integration tests. | PARTIAL |
| 8 | Installer, health checks, rollback, deployment acceptance | Existing shell/PowerShell installer scaffolding and static preflight exist. Deployment/rollback and panel profiles are not live-tested. | PARTIAL |

## Why this cannot honestly be called complete yet

The specification explicitly forbids inventing map coordinates, kit rules, credentials, ports, or dependency versions. The repository has no FFA metadata for eight maps, and the proposed SMP / Diamond Pot / Netherite Pot / Mace / UHC rules need operator confirmation. A live Minecraft server, compatible WorldEdit runtime, Bungee deployment, database, and gameplay playtesting are also required to pass the specified gates. Static code edits cannot establish those facts.

## Remaining operator inputs

1. Supply or approve spawn/metadata for the eight FFA maps; do not fabricate coordinates.
2. Confirm the exact NethPot, Diamond Pot, Mace, UHC and SMP rulesets/loadouts.
3. Supply real backend ports, public domain, firewall/forwarding secret and database credentials through protected deployment configuration.
4. Choose final NPC locations and run live playtests for all maps, game modes and match reset/recovery.

## Required engineering gates before production

- Java 21 + Maven environment: `mvn clean verify`.
- WorldEdit/Paper compatibility verified against official supported versions.
- Importer dry-run, first import, second import, changed-source backup/force, restore and partial-failure recovery tested on disposable worlds.
- Simultaneous Practice, BedWars and Minigames matches tested for state isolation.
- FFA mode separation, respawn and per-mode statistics tested.
- Bungee routing and backend network isolation verified from the actual host firewall.
- Database migration rehearsed on a copy, website API authorization/rate limits tested, and rollback demonstrated.

## Pass 47 — single-process multi-match source audit

A new static source-shape audit and unit tests were added for BedWars and Minigames. It detects the current plugin-wide state/player-set/world-field pattern and deliberately reports both modules as **not multi-match ready**. This is a guard against treating `single-server-mode: true` as proof of simultaneous match support. It does not claim gameplay isolation or replace runtime tests.



## Pass 51 — world-based session lookup

Both session registries now expose case-insensitive `forWorld(String)` lookup, with tests for unknown and closed worlds. This provides a routing seam for future event handlers. The static audit still detects singleton state in both gameplay main classes; Phase 5 remains in progress.
