# NEXUS Pass 36 — Practice runtime map registry integration

## Implemented

- Practice now reads `maps/generated/runtime-map-registry.yml` when `use-runtime-registry: true` (default).
- Only enabled, fingerprint-verified `practice` records with a real `level.dat` world folder are eligible.
- Verified Practice worlds are loaded through Bukkit before arena coordinates are resolved.
- Configured duel arenas are retained only when both spawn locations point to the same verified Practice world.
- Stale, unverified, missing-world, malformed, and cross-world arena entries are excluded from matchmaking without deleting their saved configuration.
- Legacy/manual arena configuration remains available when the runtime registry file is absent, or when registry use is explicitly disabled.
- `/pvp reload` refreshes the runtime registry reconciliation after reloading configuration.
- Added static contract checks for the importer → FFA + Practice registry integration.

## Important limitation

The runtime registry currently contains verified world availability and fingerprints, not a complete per-map arena-instance model. Practice still uses the two configured spawn coordinates for each arena. The current Aether Ring configuration is one arena instance; the same world can support additional instances only after their distinct spawn pairs are configured. This pass does not invent extra coordinates or duplicate arenas.

## Validation

- `scripts/validate_runtime_map_registry.py`: 14 contract checks passed.
- Manifest uniqueness: 15 IDs and 15 distinct world names.
- Maven compile and live Paper validation were not available in this pass; do not treat this as a compiled/runtime acceptance result.
