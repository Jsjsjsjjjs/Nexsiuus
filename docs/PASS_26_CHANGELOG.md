# NEXUS implementation pass 26

## Implemented

- Fixed a startup-time null dereference in configured NPC provisioning: route/command NPCs without a menu no longer dereference a missing menu section while resolving their display name.
- Added six concrete lobby selector menus: main, Practice unranked, Practice ranked, FFA, BedWars and Minigames.
- Added the main-hub NPC routes for Practice, BedWars and Minigames lobbies, plus FFA, Parkour and Aim Trainer actions.
- Wired the Practice lobby NPCs to the existing `/queue` and `/ranked` kit selectors; BedWars and Minigames lobby NPCs to their existing join commands; FFA to `/ffa join`.
- Added `scripts/validate_lobby_config.py`, a read-only YAML validator for NPC menu references, menu actions, route destinations and declared plugin commands.
- Integrated that validator into the static acceptance preflight and corrected the NPC acceptance indicator to test the actual persistent-data/entity-interaction implementation rather than requiring Citizens.

## Validation

- Lobby configuration validator: PASS — six menus; all NPC references, route destinations and menu command targets validated.
- Static project preflight: 9/17 checks pass. The remaining blockers are explicitly listed in `docs/phase-acceptance-preflight.json`.
- YAML syntax: PASS for the updated lobby config.
- Maven build: NOT RUN; Maven is not installed in this environment.
- Paper/WorldEdit/Bungee/MySQL runtime tests: NOT RUN.

## Phase status impact

Phase 6 has stronger static evidence for the existing lightweight Villager NPC implementation and a complete configured selector/menu path. It remains PARTIAL because real Paper interaction, proxy destination availability/full-server handling and actual backend transfers have not been tested. This pass does not claim any phase is complete.

## Known blockers unchanged

- Eight FFA maps still lack metadata/spawn definitions; no coordinates were invented.
- Importer still lacks persistent hash ledger, explicit dry-run, backup and restore.
- FFA mode separation, additional Practice rulesets, simultaneous BedWars/Minigames instances, shared-data adapters and production deployment/rollback remain incomplete.
