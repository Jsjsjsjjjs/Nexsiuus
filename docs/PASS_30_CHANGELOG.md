# Pass 30 changelog — repeatable CI build path

## Implemented

- Added `.github/workflows/ci.yml`, triggered by pushes to `main`/`master`, pull requests, and manual dispatch.
- CI checks map manifest and metadata, the Phase 0 structural audit, lobby routing, Python/Node/shell syntax, repository YAML and Maven POM XML parsing.
- CI runs the complete nine-module Maven reactor with Java 21 using `mvn --batch-mode --no-transfer-progress clean verify`.
- On successful build only, CI stages all nine plugin JARs with map assets and single-server sample configs into a downloadable artifact.
- Added `docs/CI_BUILD_AND_RELEASE.md` with the exact process for obtaining and interpreting a real remote build result.

## Local verification performed for Pass 30

- `maps/tools/validate_manifest.py`: PASS (15 maps, 15 unique IDs, 15 unique worlds).
- `scripts/validate_phase0.py`: PASS (23/23 structural checks).
- `scripts/validate_lobby_config.py`: PASS (6 menus and all references/targets).
- Python compileall: PASS.
- Workflow YAML syntax and complete Maven build: not locally executable/verified; GitHub Actions must run it.

## Still open

- Maven `clean verify` has not succeeded in this environment because Maven is unavailable.
- No live Paper/BungeeCord/WorldEdit/database tests were run.
- Phase 0 remains PARTIAL until the remote or local Maven reactor build succeeds and the remaining baseline acceptance evidence is recorded.
