# NEXUS Pass 71 — BedWars team-state authority

Date: 2026-12-20

## Implemented

- Removed the duplicate mutable `alive`, `bedAlive`, and `active` fields from the Bukkit-facing `BwTeam` adapter.
- Added adapter accessors that resolve each team's `TeamSnapshot` from the owning `BedwarsMatchController`.
- Respawn checks, final elimination, win detection, generator activation, bed-break notifications, and scoreboard status now read team state from the match-owned controller.
- Bed destruction and player elimination mutate the controller; the adapter no longer separately mutates a shadow team roster/bed flag.
- Round reset no longer manually clears duplicate Bukkit team status because `BedwarsArenaRuntime`/controller owns and resets it.
- Updated source-contract tests to assert the new authority model and added `test_bedwars_team_state_authority.py`.

## Validation

- Python regression scripts: 30/30 passed.
- New BedWars team authority contract: 10/10 passed.
- Python compileall for `scripts` and `maps/tools`: passed.
- Maven compilation and live Paper-server validation were not run.

## Remaining Phase 5 work

- The live BedWars adapter still has plugin-global match phase/countdown/timing fields and one configured active arena. This pass does not enable multiple live BedWars sessions.
- Event routing and arena allocation must be generalized before claiming simultaneous match support.
- Minigames still needs the equivalent session-owned runtime/resource extraction.
