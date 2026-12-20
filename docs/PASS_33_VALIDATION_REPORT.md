# Pass 33 validation report

## Automated checks executed locally

| Check | Result |
|---|---|
| Manifest IDs/world names | PASS — 15 maps, all unique |
| Map metadata verifier | PASS — 7 available, 0 failures |
| Generated registry freshness | PASS — 15 records |
| Metadata spawn integration validator | PASS — 7 metadata-backed maps |
| Phase 0 structural audit | PASS — 23/23 |
| Lobby configuration validator | PASS — 6 menus and routes |
| Python syntax compilation | PASS |
| YAML parsing | PASS |
| Maven POM XML parsing | PASS |
| ZIP integrity | to be checked after packaging |

## Not run / blocked

- Maven is not installed in this execution environment; `mvn clean verify` was not run.
- No Paper server or WorldEdit runtime was available; no live schematic paste or in-game spawn verification was performed.
- Eight FFA map entries have no metadata; the implementation intentionally does not invent spawn coordinates.

## Phase impact

This is a concrete Phase 1 improvement: supported map metadata is now consumed by the importer for world spawn placement and validated during preflight. Phase 1 is not complete because replacement/rollback semantics and game-specific arena registration are still outstanding. Phase 2 runtime registry integration also remains open.
