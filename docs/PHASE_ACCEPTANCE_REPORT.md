# NEXUS static acceptance report — implementation pass 26

Date: 2026-12-19

## Checks run

- `python3 maps/tools/validate_manifest.py` — PASS (15 entries, unique IDs/worlds).
- `python3 maps/tools/verify_maps.py` — PASS for the seven maps that have metadata; this is not an all-15 verification.
- `python3 scripts/validate_lobby_config.py` — PASS (six menus; NPC/menu/route/command references valid).
- `python3 installer/acceptance.py` — 9/17 static checks pass; blockers are listed in `phase-acceptance-preflight.json`.
- `node --check website/server.js` — PASS.
- `node --check website/public/app.js` — PASS.
- `bash -n installer/install.sh installer/validate.sh` — PASS.
- `python3 -m py_compile installer/acceptance.py maps/tools/*.py scripts/*.py` — PASS.
- Maven build — NOT RUN: Maven is not installed in the execution environment (`mvn: command not found`).
- Paper/WorldEdit/Bungee/MySQL live integration and gameplay acceptance — NOT RUN.

- `lobby/src/main/resources/config.yml` YAML parse — PASS.

## Important interpretation

A passing manifest validator proves file/identifier consistency only. The schematic verifier currently validates the seven metadata-backed maps, not the eight FFA maps without metadata. The static acceptance script intentionally reports these as blockers. No map is reported as imported into a live Paper world by this pass.

## Production readiness

NOT READY. See `PHASE_COMPLETION_MATRIX.md` for exact open implementation work and operator-only inputs. The additive SQL migration is a schema scaffold and has not been applied to a production database.


Pass 26 also fixes a configured-NPC null dereference and adds the main selector/menu actions. See `PASS_26_CHANGELOG.md`.
