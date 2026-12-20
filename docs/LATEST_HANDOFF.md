# NEXUS — Current Handoff

**Snapshot date:** 2026-12-20  
**Project version:** `dev.nexus:nexus-network:2.0.0`  
**Topology:** one Paper server; eight plugins in the default Maven reactor.  
**Current engineering state:** source and static validation are present; production acceptance remains open.

Read `IMPLEMENTATION_UPDATE_2026-12-20.md` and `FINAL_ENGINEERING_REPORT_2026-12-20.md` for the latest implementation results and remaining blockers. The checked-in source is authoritative; older pass changelogs are historical records and may describe narrower states.

## Architecture

The default Maven reactor contains `lobby`, `practice`, `bedwars`, `minigames`, `aim-trainer`, `ffa`, `parkour`, and `map-importer`. Java release is 21 and the declared Paper API is 1.21.11. The optional legacy proxy profile is not part of the default single-server build.

## Verified in this handoff

- Full Python unittest discovery: 15 passed.
- Repository validation suite, including the new FFA metadata contract: passed.
- Static installer preflight: 17/17 source/config indicators passed; this is not proof of live multi-match gameplay.
- Eight FFA maps now have 70 provisional metadata spawn points; FFA reads active-map metadata when explicit spawn overrides are absent.
- Map Importer already includes timestamped ZIP backup and staged path-safe restore.
- Python compile checks, Node syntax checks, shell syntax checks, YAML parsing, and Maven POM XML parsing passed.
- JDK 21 is available.

## Build gate still open

Maven was unavailable in this environment and its installation attempt timed out. No claim is made that the Paper plugin reactor compiled. Run the checked-in GitHub Actions workflow; it installs Java 21 and executes `mvn clean verify`, then packages all eight JARs if successful.

## Production blockers

- FFA spawn coordinates are provisional and require in-game inspection (Voidlands especially).
- BedWars and Minigames coordinator/session foundations exist, but active Bukkit adapters still have singleton live match/world state; simultaneous independent matches are not accepted.
- BedWars and Minigames have session/coordinator foundations, but their active Bukkit adapters still contain singleton match/world state. Concurrent live matches are not accepted.
- Live Paper/WorldEdit, database, proxy/network and gameplay tests remain outstanding.

See `docs/IMPLEMENTATION_UPDATE_2026-12-20.md`, `GITHUB_ACTIONS_BUILD_GUIDE.md`, and `docs/FINAL_ENGINEERING_REPORT_2026-12-20.md` and `docs/PHASE_COMPLETION_MATRIX.md` for details.

## Working rules

- Preserve the single-Paper-server architecture.
- Continue actual source/build/test work; do not substitute status-only passes.
- Never claim a successful Maven/Paper build unless the command actually passes.
- Do not fabricate coordinates, loadouts, credentials, ports, or operator decisions.
- Manual/live-server checks are separate gates, not a reason to stop source/build work.
