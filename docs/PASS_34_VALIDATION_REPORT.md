# NEXUS Pass 34 validation report

## Passed in the available environment

- Manifest validation: 15 entries, 15 unique IDs and worlds.
- Existing schematic metadata verifier: 7 metadata-backed maps, 0 failures; 8 FFA entries still require operator-supplied metadata.
- Generated map registry: current, 15 stable records.
- Phase 0 structural audit: 23/23.
- Lobby routing validator: 6 menus and configured NPC/menu routes pass.
- Importer metadata spawn validator: 7 supported metadata records pass.
- New map replacement source guardrail validator: 10/10.
- Python syntax compilation, website Node syntax, installer shell syntax, YAML parsing and all Maven POM XML parsing pass.
- Changed Java source lexical delimiter check passes. This is only a lightweight source sanity check, not Java compilation.

## Blocked / not claimed

- `scripts/phase0_gate.py` reports 5 passed / 2 blocked and `phase0_exit_gate=PARTIAL`; Maven executable is unavailable, so `mvn clean verify` did not run.
- No live Paper/WorldEdit server is available here. World unload, backup ZIP, folder staging, WorldEdit paste, rollback, and target-host filesystem semantics have not been runtime-tested.
- No automatic deregistration/re-registration with FFA, Practice, BedWars, Minigames or Parkour is included. Perform replacement only during maintenance and manually validate game-plugin references afterward.
- Eight FFA map entries still have no metadata; spawn/objective coordinates were not fabricated.

## Gate status

Phase 1 has gained explicit replacement and rollback handling at source level, but is still PARTIAL until Java build and live importer tests pass and game-plugin registration is integrated.
