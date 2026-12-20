# NEXUS Map Importer

This is a Paper plugin that turns the repository's Sponge `.schem` files into persistent Bukkit worlds using the public WorldEdit API.

## Requirements

- Java 21
- Paper 1.21.11 (matching the root project's Paper API target)
- WorldEdit installed in the backend's `plugins/` directory. The module compiles against WorldEdit Bukkit API 7.3.19, whose published compatibility range includes Bukkit/Paper 1.21.4–1.21.11.
- `maps/manifest.yml` and the referenced `maps/schematics/*.schem` files copied beside the server's world directory.

## Install and use

1. Build the project with `mvn clean verify`.
2. Install `map-importer/target/nexus-map-importer-2.0.0.jar` and a compatible WorldEdit plugin into the Paper backend's `plugins/` directory.
3. Copy the repository `maps/` directory to the backend server root (the same directory that contains `plugins/` and the world folders).
4. Start the server. Check the console for the number of manifest entries loaded.
5. Run `/nexusmaps status` to see which worlds already exist.
6. Run `/nexusmaps import <map-id>` for one map, `/nexusmaps import <category>` for one category (`ffa`, `practice`, `bedwars`, `minigames`, or `parkour`), or `/nexusmaps import all` for every enabled map. Tab completion lists available IDs and categories.

## Safety and behavior

- Import is manual; the plugin does not edit worlds automatically at startup.
- Existing world folders are skipped. There is no overwrite or reset command.
- The default paste minimum corner is `0,64,0`. Change `paste-origin` in `plugins/NexusMapImporter/config.yml` before importing if your deployment requires another origin.
- A new normal world is created for each manifest world name. It is saved by Bukkit after the paste.
- Imports run synchronously through WorldEdit. Schedule them during maintenance; a large paste can pause the server.
- If a paste fails after world creation, the importer attempts to unload and remove only the world folder created by that import attempt. If rollback fails, inspect the logged folder manually before retrying.
- This importer does not automatically configure game plugin arena registries, lobby NPCs, proxy server routing, BedWars resets, or Minigame lifecycle. Those integrations must be implemented and configured separately.

## Sixth-pass safety improvements

- Manifest entries with unsafe IDs, world names, absolute schematic paths, or `..` path segments are rejected at load time.
- Duplicate map IDs and duplicate destination world names are rejected rather than silently competing for the same world.
- Only one import batch may run at a time; a second `/nexusmaps import ...` request is refused while the first is active.
- A failed paste attempts to unload and remove only the destination world created by that exact import attempt. Existing world folders are still skipped and never overwritten.
- A failed rollback is reported with the exact folder to inspect; do not retry against a partially-created folder until it has been inspected.

Imports remain synchronous WorldEdit operations and should be run during maintenance. This does not yet implement live multi-arena allocation or game-instance orchestration.


## Category-based imports (21st pass)

The importer accepts a manifest category as the second argument. For example, `/nexusmaps import ffa` imports only enabled FFA entries, while `/nexusmaps import bedwars` imports only enabled BedWars entries. IDs, categories, and `all` are offered through command tab completion. Category imports are still sequential, synchronous WorldEdit pastes; they are not background jobs and should be scheduled during maintenance.

The imported worlds are persistent world folders, not automatic game registrations. In particular, the current BedWars and Minigames plugins still use their separately configured single game-world/template settings. Importing several maps does not make those plugins rotate or queue across those maps. FFA has its own configured world list; Practice arena registration still needs matching world/spawn configuration.

## Preflight before importing

Use `/nexusmaps check all` (or a category/map ID) before a maintenance-window import. The check validates that each selected schematic exists under the server's `maps/` directory, is readable by WorldEdit, has a permitted volume, and does not target an existing world folder. The importer now repeats these checks for the entire selected batch before creating the first world; if any selected entry is blocked, the batch is cancelled without creating worlds.

Examples:

- `/nexusmaps check practice`
- `/nexusmaps check bedwars`
- `/nexusmaps check all`
- `/nexusmaps import practice`

Preflight is deliberately non-mutating. It cannot guarantee enough heap/RAM, protection from server watchdog timeouts, or successful live WorldEdit pasting. Imports still run synchronously on the server thread and should be performed during maintenance. Existing worlds are never overwritten.


## Batch reporting and reload (23rd pass)

- `/nexusmaps check <id|category|all>` and `/nexusmaps import <id|category|all>` now share tab-completion selectors.
- `/nexusmaps reload` reloads the plugin configuration and map manifest without restarting Paper. It is refused while an import batch is active.
- Import batches now report succeeded and failed/skipped counts instead of printing an unconditional success message. Unexpected per-map runtime errors are logged and the batch proceeds to the next selected map.
- The importer still pastes synchronously on the server thread. Use a maintenance window and test on a disposable server; this pass does not claim lag-free or transactional imports.


## Import dry-run and idempotency ledger

Use `/nexusmaps import <id|category|all> --dry-run` to inspect the selected import batch without creating or changing worlds. After a successful import, the plugin stores the source schematic SHA-256, optional metadata SHA-256, destination world and import timestamp in `plugins/NexusMapImporter/imports.yml`. Re-running an unchanged import safely skips the world. If a world exists but has no matching ledger record, or its source fingerprint changed, the importer refuses to overwrite it. Back up the world manually before any future replacement workflow; this version does not implement destructive replacement or restore.


## Pass 31 — verification and operator backups

- `/nexusmaps verify <id>` checks that the destination world has a `level.dat` and that the current schematic/metadata/origin/importer fingerprint matches the successful-import ledger. It reports whether the world is loaded. This is a file/source verification only; it does not certify gameplay coordinates or plugin registration.
- `/nexusmaps backup <id>` saves the loaded world (when applicable) and creates an atomic ZIP snapshot under `plugins/NexusMapImporter/backups/`. Symbolic links are refused. `session.lock` is omitted because it is a transient lock file.
- Backups are manual and non-destructive. The importer still refuses to overwrite an existing world; restore and force-replacement are intentionally not exposed until an independently tested restore path exists.


## World backup and recovery

- `/nexusmaps backup <id>` saves the loaded world and creates a timestamped ZIP in `plugins/NexusMapImporter/backups/`. Backups are snapshots, not proof that the map is playable.
- `/nexusmaps restore <id> <backup-file.zip>` restores a timestamped backup for that exact map ID, but only when the destination world folder is missing and the world is not loaded.
- Restore extracts into a temporary sibling directory, rejects unsafe archive paths, enforces an 8 GiB expanded-size ceiling, requires `level.dat`, then moves the completed directory into place.
- Restore never overwrites an existing world. If a destination exists, the operator must preserve it and resolve the conflict manually; do not delete it blindly.
- After restore, restart or load the world during maintenance, then run `/nexusmaps verify <id>`. The source fingerprint ledger is not reconstructed by restore, so the map may show as saved/unverified until re-import/ledger reconciliation. Do not run import against the restored existing folder: the importer will refuse it unless its ledger fingerprint matches.

This recovery path is intentionally conservative. Force-replacement of a live world is not implemented because it needs a tested player evacuation, unload, backup, rollback and game-plugin deregistration workflow.

## Pass 34 — protected replacement of changed maps

A changed or unverified destination world remains protected by default. An operator can now explicitly request replacement with:

- `/nexusmaps import <id> --replace`
- `/nexusmaps import <category> --replace`
- `/nexusmaps import all --replace`

Replacement is refused if the target world is loaded with players. Before changing anything, the importer creates a timestamped ZIP backup using `/nexusmaps backup`'s same backup routine. It then unloads an empty loaded world, stages the previous world folder under a temporary quarantine name, and creates/pastes the new map. The import ledger is committed only after the new world has been saved. If the new import fails before commit, the new partial folder is removed and the prior folder is moved back. If cleanup of the old quarantine fails after commit, the new map remains active and the quarantine path is logged for manual cleanup.

`--replace` is not a gameplay reset or live arena migration. Run it during maintenance, evacuate players first, and ensure disk space is sufficient for both a ZIP backup and a new world. The plugin does not deregister maps from Practice/BedWars/Minigames/FFA or guarantee that other plugins have released world references. A restored/replaced world should be checked with `/nexusmaps verify <id>` and then manually inspected in-game before being advertised.

> **Superseding note:** The earlier sections above describe the importer before Pass 34. The `--replace` workflow documented in Pass 34 is now implemented as an explicit opt-in path; it does not change the default non-destructive behavior.


## Runtime map registry

The importer publishes `maps/generated/runtime-map-registry.yml` beside the manifest. Each entry includes its stable ID, category, world name, source/import fingerprints, folder readiness, loaded state, and a `verified` flag. A map is verified only when its world folder has `level.dat` and its current schematic/metadata fingerprint matches the successful-import ledger. The FFA plugin reads verified FFA entries automatically when `use-runtime-registry: true`; it falls back to the explicit `maps` config list when the registry is absent or has no verified FFA maps. This registry does not configure game-specific spawn/team/bed coordinates and does not make a map gameplay-ready by itself.
