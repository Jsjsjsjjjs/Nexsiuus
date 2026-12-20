# NEXUS engineering update — 20 December 2026

## Implemented in this source pass

- Added schematic-relative spawn metadata for all eight FFA maps, using the candidate spawn pads documented in `maps/FFA-MAP-PACK.md`, then adjusted each coordinate to the nearest free-air standing block in its actual schematic.
- Wired FFA spawn selection to consume the active map's metadata from the Map Importer runtime registry when explicit `spawns` overrides are absent. The importer now publishes its exact `paste-origin` in the runtime registry, and FFA uses that explicit origin to translate schematic-relative coordinates without depending on integer-rounded Bukkit world-spawn values.
- Preserved explicit `spawns` configuration as the highest-priority operator override.
- Confirmed Map Importer already implements timestamped ZIP backups, staged restore into missing worlds, path traversal checks, size limits, and backup-first opt-in replacement; updated the stale acceptance report accordingly.
- Added a CI contract test for FFA metadata and runtime spawn integration.
- Regenerated the deterministic map registry.

## Validation executed

- Manifest validation: passed (15 maps, unique IDs/worlds).
- Generated registry freshness: passed (15 metadata files available).
- Importer metadata integration: passed.
- Map replacement/backup/restore source safety: passed (10/10 checks).
- FFA metadata integration: passed (70 spawn points across 8 maps).
- Full schematic spawn-safety scan: passed (zero invalid spawn points across all 15 maps).
- Maven/Paper compilation: not run in this environment because Maven installation timed out. GitHub Actions remains the authoritative Java build gate.

## Remaining major implementation blocker

BedWars and Minigames each contain arena world managers, allocators, session registries, match state/controller foundations, and coordinators. However, their active Bukkit gameplay adapters still hold singleton mutable match/world fields and do not route every event, command, task, player action, and scoreboard through a per-session runtime. This is not safely solved by simply creating more sessions: it requires a broad gameplay-adapter refactor and live Paper testing. The current implementation therefore remains single-active-match per plugin module.

## Map review caution

The FFA spawn pads were derived from the map pack and adjusted against the actual schematic block data so each point has free air at the player position and head position with a solid floor. The metadata marks them `operator-review-required: true`; static block validation is not a substitute for visual in-game inspection on the target Paper/WorldEdit version, especially for Voidlands.

## Release status

The source package is improved and CI-ready, but not production-final. Static source/config preflight is 17/17; this does not close the two unresolved live BedWars and Minigames multi-instance integration blockers. A passing GitHub Actions Maven build is still required before deployment.
