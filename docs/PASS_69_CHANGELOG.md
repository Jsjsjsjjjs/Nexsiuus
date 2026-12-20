# Pass 69 — FFA map metadata coverage

## Implemented

- Added schematic-relative spawn metadata for all eight FFA schematics.
- Spawn candidates are derived from the authored geometry in `maps/tools/build_ffa_maps.py`; the metadata records its source and explicitly requires in-game operator verification.
- Added `maps/tools/generate_ffa_metadata.py` and wired it into the FFA schematic-generation script so regenerated maps also regenerate their metadata.
- Added all eight metadata paths to `maps/manifest.yml`.
- Added `scripts/test_ffa_metadata_contract.py` to validate IDs, schema version, coordinate space, dimensions, spawn counts, uniqueness and bounds.
- Corrected `installer/acceptance.py` metadata block parsing and its importer backup/restore source indicator. The previous metadata check incorrectly searched for an `id:` line without the YAML list marker, and the backup/restore check remained hard-coded false despite the implementation already existing.

## Validation

- FFA metadata contract test: PASS (8 maps, 64 candidate spawn points).
- `maps/tools/validate_manifest.py`: PASS (15 unique map IDs and worlds).
- Installer static acceptance preflight: 14/17; remaining blockers are Practice kit catalogue and BedWars/Minigames live instance integration.

## Boundary

Spawn candidates are derived from map-builder geometry, but no Paper server was available to verify headroom, collisions, fall safety, or actual gameplay balance. Do not mark FFA maps live-ready until playtested.
