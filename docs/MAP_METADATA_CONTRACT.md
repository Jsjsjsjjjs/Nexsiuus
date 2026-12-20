# NEXUS map metadata contract

The map manifest is schema version `1`. The importer refuses unsupported manifest schema versions instead of silently loading a partial catalogue.

Metadata files are schematic-relative. The configured paste origin is added exactly once by the importer. Supported coordinate groups are:

- `waiting`, `start`, and each item in `spawns`: `[x, y, z, yaw?, pitch?]`.
- BedWars `teams[]`: unique safe `name`, required `spawn`, `bed`, and `gen`, plus optional `shop` coordinates.
- `size`: optional positive `[width, height, length]` bounds used to validate coordinate groups.

The runtime map registry now includes the complete parsed metadata document plus `metadata-valid` (and `metadata-error` when invalid). Consumers should not route players to a map unless its world is imported and verified and its metadata is valid. Maps without metadata remain supported but must use their backend's explicit fallback/configuration; the importer does not invent team coordinates.

`/nexusmaps check <id|category|all>` validates metadata before any world is created. `/nexusmaps import ... --dry-run` remains non-mutating. This validation does not replace in-game inspection of imported geometry, spawn safety, bed placement, generator placement, or map balance.
