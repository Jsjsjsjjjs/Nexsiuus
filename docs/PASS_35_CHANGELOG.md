# NEXUS Pass 35 changelog

## Runtime map registry and FFA discovery

- The map importer now publishes `maps/generated/runtime-map-registry.yml` on startup, manifest reload, and after successful imports or failed replacement attempts.
- Each registry entry contains the stable map ID, category, world name, enabled state, world-folder readiness, current source fingerprint, recorded import fingerprint, verification state, and loaded state.
- `verified` is true only when the enabled map has a world folder with `level.dat` and the current schematic/metadata fingerprint matches the import ledger.
- The FFA plugin now discovers verified FFA maps from this registry by default. It falls back to the explicit FFA `maps` config list when the registry is absent or contains no verified FFA maps.
- FFA gameplay world checks, admin map selection, map listing, and rotation now use the discovered map set, rather than continuing to rely on a stale static config list after registry discovery.
- The FFA plugin selects the first available verified map if the configured active map is not in the discovered set.
- Added `scripts/validate_runtime_map_registry.py` to CI.

## Map generation clarification

Each manifest entry targets its own named Bukkit world. The importer reads the corresponding `.schem` using the installed WorldEdit API, creates that world through Bukkit's `WorldCreator`, pastes the schematic at the configured origin, applies supported metadata spawn coordinates, saves the world, and records its fingerprint. The 15 manifest entries have 15 distinct world names. These are separate worlds within a Paper server, not automatically 15 separate backend server processes.

## Validation

- Runtime registry contract: 7 checks passed.
- Manifest: 15 entries, 15 unique IDs, 15 unique world names.
- Existing map verifier: 7 metadata-backed maps checked, 0 failures; 8 FFA maps still lack metadata.
- Map replacement safety source checks: 10/10.
- Metadata spawn integration checks: passed.
- Phase 0 structural audit: 23/23.
- Lobby routing checks: passed.
- Python, Node, shell, YAML, Maven POM XML: passed.
- Maven `clean verify` and live Paper/WorldEdit integration: not run in this environment.

## Remaining boundaries

- Only FFA currently consumes the runtime registry. Practice, BedWars, Minigames, Parkour, and lobby still need their own runtime consumers/arena lifecycle integration.
- The registry does not invent missing FFA spawn/objective coordinates; eight FFA maps still need valid metadata and in-game review.
- Importing schematics remains a synchronous WorldEdit operation and should be performed during maintenance.
