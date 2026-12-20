# NEXUS — Validation Report

**Snapshot:** 2026-12-20

## Executed checks

| Check | Result | Notes |
|---|---|---|
| Python regression suite | 27/27 PASS | 26 tests passed in one batch; `test_world_template_copier.py` passed separately |
| Structural validators | 8/8 PASS | `validate_backend_registry.py` skipped: no operator-generated registry is present |
| Python compileall | PASS | `scripts` and `maps/tools` |
| BedWars pure Java core compile | PASS | JDK 21; state, controller, registry and arena runtime |
| Project archive integrity | PASS | Verified with `unzip -t` |
| Installer acceptance preflight | 12/17 | Five blockers; details in `LATEST_KNOWLEDGE.md` |
| Full Maven reactor | NOT RUN | Maven unavailable |
| Live Paper integration | NOT RUN | Requires a running target Paper server |

## Exact test suite

The 27 scripts are the files matching `scripts/test_*.py` in the source archive. They cover arena recycling/release/allocator/world manager, backend registry/fleet, BedWars coordinator/runtime/controller/respawn/session state, external plugin audit, FFA modes, gameplay integration, live session wiring, lobby spawn safety, map manifest/metadata/world protection, match session/state/coordinators, Practice database lifecycle, session event ownership, single-server isolation/entry safety, and world template copying.

## Acceptance blockers

The static preflight reports 12/17. Eight FFA metadata records are missing; importer backup/restore is not implemented; requested Practice kit definitions are incomplete; and full live instance managers for BedWars and Minigames remain incomplete.
