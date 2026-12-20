# NEXUS Pass 33 — metadata-aware map spawn placement

## Implemented

- The map importer now reads supported schematic-relative spawn data from each map's metadata file.
- Spawn selection precedence is `waiting`, then `start`, then the first entry in `spawns`.
- Coordinates are translated by the configured paste origin before setting the imported world's spawn.
- Y coordinates are checked against the created world's height range; non-finite and unreasonable coordinates are rejected.
- Import preflight now parses supported metadata spawn coordinates before creating any world, so malformed spawn metadata blocks the import before mutation.
- Maps with no supported spawn field retain the previous schematic-centre fallback, with an explicit warning.

## Scope and limitations

This applies only to the Bukkit world spawn. It does not yet configure per-team BedWars bases, generators, practice duel pair spawns, minigame player slots, parkour checkpoints, or FFA spawn rotations in their respective game plugins. Those systems need backend-specific metadata integration and gameplay validation. Metadata files remain source-of-truth and are not modified.

## Validation

- Static source assertions: pending in the generated pass report.
- Manifest metadata inventory: 7 metadata-backed maps; 8 FFA maps currently have no metadata and are not assigned invented coordinates.
- Maven compilation and live Paper/WorldEdit import testing remain unavailable in this environment; no runtime success is claimed.
