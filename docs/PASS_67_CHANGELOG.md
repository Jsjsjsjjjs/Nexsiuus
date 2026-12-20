# Pass 67 — Map importer startup blocker and manifest validation

## Actual source fixes

- Fixed a Java compilation blocker in `NexusMapImporter.loadManifest()`: the method iterates `YamlConfiguration#getMapList("maps")`, but attempted to read `game` and `queue` from an undefined `ConfigurationSection` named `section`. Those values are now read from the current manifest row (`raw`).
- Added explicit category validation for the supported manifest categories: `practice`, `bedwars`, `parkour`, `minigames`, and `ffa`.
- Added mode metadata validation: Minigames entries must declare `spleef` or `tntrun`; BedWars entries must declare `solo`, `doubles`, or `quads`. Invalid rows are skipped with a warning instead of being silently accepted.
- Tightened import-ledger verification: an entry is no longer treated as unchanged/verified unless its world folder also contains `level.dat`.
- Added `scripts/test_map_importer_manifest_contract.py` to prevent recurrence and verify the 15 manifest rows, unique IDs/worlds, source assets, metadata assets, and Java parser contract.

## Validation

- All `scripts/test_*.py` scripts passed, including the new importer regression test.
- 15 manifest entries and all referenced schematic/metadata files validated.
- Maven compilation and live Paper/WorldEdit import were not run in this environment; the Java source fix is not represented as a successful full build.
