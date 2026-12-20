# Pass 44 — Single-server FFA mode selection

## Implemented
- Added player-selectable FFA rulesets: `sword`, `uhc`, and `mace`.
- Added `/ffa mode` to display the current selection and available rulesets.
- Added `/ffa mode <name>` to persist a player's selection and immediately reapply their kit when they are in an FFA world.
- Respawns now restore the selected ruleset's kit.
- Players in different FFA rulesets cannot damage one another, including via player-fired projectiles.
- Added a default mode and copied the same configuration into the staged single-server bundle.
- Added CI regression checks for mode definitions, persistence, kit selection, and cross-mode combat isolation.

## Important scope notes
- This is selectable ruleset support inside the existing FFA arena/world system; it does not yet create physically separate mode arenas or separate per-mode leaderboards.
- FFA statistics remain shared across rulesets in this pass.
- Mode kits are configurable in `ffa/src/main/resources/config.yml` and the staged `single-server/configs/NexusFFA/config.yml`.
- Live Paper gameplay and Maven compilation have not been performed in this environment.

## Validation
- `python scripts/test_ffa_modes.py` — PASS.
- `python scripts/validate_single_server.py` — PASS.
- Python syntax checks — PASS.
