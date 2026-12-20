# NEXUS Pass 31 changelog

## Implemented
- Added `/nexusmaps verify <id>` with world-folder and source-fingerprint checks.
- Added `/nexusmaps backup <id>` with world save, ZIP snapshot, atomic finalization, and symlink refusal.
- Added deterministic manifest compiler `maps/tools/compile_registry.py`.
- Added `maps/generated/map-registry.json` with stable IDs, backend/world identifiers, source hashes, optional queue/game fields, and explicit metadata status.
- Added registry freshness verification to GitHub Actions CI.
- Updated importer and map documentation plus implementation status.

## Validation
- All 15 map entries compile into the registry.
- Seven metadata files are present; eight FFA maps are explicitly marked as requiring operator-supplied metadata.
- Registry freshness check passes.
- Existing manifest, schematic metadata, structural, lobby, syntax, YAML and POM checks are rerun for this pass.
- Maven and live Paper/WorldEdit verification are not claimed.

## Remaining Phase 1/2 work
- Safe restore and force-replacement workflow with tested rollback.
- Parse/validate all metadata at runtime and register imported worlds into game plugins.
- Runtime registry availability/status integration and health checks across backends.
