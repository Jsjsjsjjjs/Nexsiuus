# NEXUS engineering handoff — 20 December 2026

## Scope and truth status

This is the complete source snapshot prepared for GitHub Actions. It retains the single-Paper-server default Maven reactor and all eight plugin modules. It is **not a production-complete or fully accepted release**. The repository itself identifies unresolved requirements and runtime integration work; this report does not relabel those as finished.

## Modules included

- `lobby` — lobby navigation, selectors, NPC integration
- `practice` — practice modes and persistence layer
- `bedwars` — BedWars gameplay and current arena/session foundations
- `minigames` — minigame gameplay and current arena/session foundations
- `aim-trainer` — aim trainer
- `ffa` — FFA modes
- `parkour` — parkour
- `map-importer` — WorldEdit-backed map import

The default Maven reactor builds the eight Paper plugins. The legacy proxy is an optional `multi-server` Maven profile and is not part of the default single-server deployment.

## Validation executed for this handoff

- Full Python unittest discovery: **15 tests passed**.
- Repository-specific validation/test scripts: **19/19 passed**.
- Python `compileall`: passed.
- Python source compilation checks: passed.
- Node syntax checks for `website/server.js` and `website/public/app.js`: passed.
- Shell syntax checks for installer scripts: passed.
- YAML and Maven POM XML parsing: passed.
- ZIP integrity: passed.
- JDK 21 is present.

## Not verified here

- Maven is not installed in the execution environment; an installation attempt timed out. Therefore `mvn clean verify` and the actual Paper plugin JAR compilation were **not run**.
- No live Paper server, WorldEdit runtime, Bungee deployment, database, or gameplay playtest was available.

GitHub Actions workflow `.github/workflows/ci.yml` is configured to install Temurin Java 21, run repository validation, execute `mvn clean verify`, stage all eight plugin JARs, and upload the build bundle. The GitHub Actions run is the next required build gate; inspect its result and fix any reported compiler/dependency errors before deployment.

## Open acceptance blockers (17/17 static source/config indicators passed; live acceptance remains open)

1. BedWars live multi-instance manager integration is incomplete. The active Bukkit adapter still owns one configured live arena and singleton mutable match/world state.
2. Minigames live multi-instance manager integration is incomplete for the same reason.
3. FFA spawn metadata now covers all eight FFA maps and 70 spawn points pass schematic-level free-air/solid-floor checks. Operator visual review is still required before public use, especially for Voidlands.
4. Operator confirmation is still needed for unspecified game rules/loadouts and live deployment details. Do not invent these values.

## GitHub Actions build

Push this repository to `main` or `master`, or manually run the `NEXUS continuous integration` workflow. A successful CI run must include the `Build and test default single-server Maven reactor` step and upload the `NEXUS-single-server-bundle-<commit>` artifact. A passing Python/static test suite alone is not a successful plugin build.

## Deployment caution

Do not deploy to a production server until the Maven reactor succeeds, the open acceptance blockers are resolved or explicitly waived, and the required live-server tests have been performed.
