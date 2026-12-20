# NEXUS Pass 37 — BedWars and Minigames imported-map template integration

## Implemented

- BedWars and Minigames now accept an optional stable `map-id` setting.
- When configured, each plugin resolves that ID from the Map Importer's runtime registry.
- The selected record must match the plugin category and be enabled, fingerprint-verified, and marked world-folder-ready.
- The resolved world must contain `level.dat` before it can be used.
- The imported map world becomes the immutable source template from which the existing resettable game world is copied on first startup.
- Existing installations retain their current `template-world` workflow when `map-id` is blank.
- Missing, invalid, unverified, unavailable, or wrong-category map IDs fail closed rather than silently starting on a different map.
- Runtime registry now also publishes optional `game` and `queue` fields from the manifest.
- Minigames rejects a selected map whose declared game (`spleef` / `tntrun`) conflicts with the configured game.
- Added static integration validation and CI coverage.

## Configuration

Set one of the IDs from `maps/manifest.yml` in the relevant backend's `config.yml`:

- BedWars: `bedwars_astral_divide_solo`, `bedwars_orbit_8_doubles`, or `bedwars_event_horizon_quads`.
- Minigames: `minigames_frostbite` or `minigames_fusefall`.

The backend's existing team/spawn/floor coordinates remain operator-configured and must match the selected schematic. This pass does not invent or automatically translate game-specific objectives.

## Limitation

This is imported-map selection for one configured match per backend instance. It does not yet provide multiple simultaneous matches in one Paper process. The game-world copy is created only when absent; existing game-world folders are deliberately preserved. Replacing/resetting an existing game world remains a separate safe lifecycle operation.

## Validation

Run `python scripts/validate_game_map_registry.py`. Maven compilation and live Paper testing must still be performed in a Java 21 + Maven + Paper environment.
