# Pass 27 changelog — safer map import reruns

## Implemented
- Added a non-mutating `--dry-run` option to `/nexusmaps import`.
- Added persistent SHA-256 import fingerprints in the plugin data folder.
- Fingerprints include schematic content, optional metadata content and path, destination world, configured paste origin and importer version.
- Repeat imports skip only when the destination world exists and its recorded fingerprint matches current inputs.
- Existing worlds with no matching ledger record or changed inputs are refused. The importer does not overwrite or delete them.
- Status output distinguishes verified unchanged imports from merely existing/unverified world folders.
- Import preflight checks metadata paths when a manifest entry declares metadata.

## Not implemented
- World backup/restore or destructive replacement.
- Metadata creation for the eight FFA schematics.
- Full runtime registration with Practice, FFA, BedWars, Minigames or Parkour.
- Live Paper/WorldEdit validation and Maven build.

## Checks
- 15-map manifest validator: PASS.
- YAML and POM XML parse: PASS.
- Python compile: PASS.
- Website JavaScript syntax: PASS.
- Installer shell syntax: PASS.
- Static acceptance: 11/17 PASS; remaining blockers are documented in `docs/phase-acceptance-preflight.json`.
- Maven: NOT RUN (Maven executable unavailable).
- Live server: NOT RUN.
