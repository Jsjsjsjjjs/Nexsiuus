# NEXUS — Single-Server Edition

NEXUS is configured by default to run as **one Paper server**. All modes are installed together as Paper plugins and use local worlds; no BungeeCord/Velocity proxy or separate backend processes are required.

| Feature | Plugin folder | Runs inside |
|---|---|---|
| Main lobby, NPCs and hotbar selector | `lobby/` | One Paper server |
| Practice duels and queues | `practice/` | One Paper server |
| BedWars | `bedwars/` | One Paper server |
| Spleef / TNT Run | `minigames/` | One Paper server |
| Aim Trainer | `aim-trainer/` | One Paper server |
| FFA | `ffa/` | One Paper server |
| Parkour | `parkour/` | One Paper server |
| Map importing | `map-importer/` | One Paper server + WorldEdit |

## Build and stage

Use Java 21, Maven 3.9+, and Python 3. The default Maven reactor builds only the eight Paper plugins. Run `./installer/install.sh` (Linux/macOS) or `./installer/install.ps1` (Windows PowerShell); the bundle is staged under `deploy/single-server/`. Install the eight JARs from its `plugins/` directory into the `plugins/` folder of your single Paper server.

The old BungeeCord proxy module and backend orchestration scripts remain in the repository for reference, but they are **not used by the default single-server build or deployment**. The optional legacy proxy build is `mvn -Pmulti-server clean verify`.

## Setup notes

1. Use a Paper server running Java 21 and install the staged NEXUS plugins. Install WorldEdit if you intend to use `NexusMapImporter`.
2. Copy the staged plugin configs into the corresponding `plugins/<PluginName>/` directories and review the world names and game coordinates.
3. Import or upload the actual map worlds using the supported host workflow. A schematic filename alone does not create a playable world.
4. Configure Practice arena spawn pairs, FFA spawns, Aim Trainer booths, and Parkour checkpoints in-game using each plugin's admin commands.
5. Review `single-server/README.md` and `single-server/NEXUS_LOBBY_MAP.md` for lobby setup and player navigation.

The one-server process shares CPU, RAM, disk I/O and player capacity across every game mode. Some gameplay systems still have documented limitations, including single configured BedWars/Minigames matches and incomplete round reset/reuse. Do not interpret one-server deployment as unlimited simultaneous matches.

## Automated setup (new)

The repository includes a versioned map manifest, a WorldEdit-backed runtime importer, and validation/build helpers:

- `maps/manifest.yml` — stable IDs and intended backend/world names for all 15 schematics.
- `python3 maps/tools/validate_manifest.py` — validates all manifest entries and available metadata.
- `installer/install.sh --check` / `installer/install.ps1 --check` — checks prerequisites and validates the manifest.
- `installer/install.sh` / `installer/install.ps1` — builds the Maven reactor and stages plugin JARs under `deploy/`.

Read `installer/README.md` and `docs/IMPLEMENTATION_STATUS.md` before deployment. The installer stages the importer and map assets but does not automatically paste schematics during installation. Imports are an explicit in-game/console operation. The importer has not yet been compiled or live-tested in this environment; validate it on a disposable Paper backend before production use.

### Runtime schematic import

The `map-importer` module provides an explicit, non-destructive WorldEdit-backed importer. Install WorldEdit on each Paper backend, copy that backend's `maps/` directory beside the server folder, start the server, then run `/nexusmaps status`, `/nexusmaps check <category>`, `/nexusmaps import <category> --dry-run`, and finally `/nexusmaps import <category>` (for example `ffa` or `bedwars`) or `/nexusmaps import all`. Unchanged worlds with a matching SHA-256 import ledger are skipped; untracked or changed existing worlds are refused rather than overwritten. Use `--dry-run` first. Import during maintenance: WorldEdit clipboard pastes run synchronously and can temporarily pause a backend. See `map-importer/README.md` for the exact steps and limitations.

### Fifth-pass safety notes

BedWars and Minigames now preserve existing game-world folders on startup. They only copy a configured template when the destination world does not exist, and they fail closed if the source/destination world is invalid. This avoids the previous startup behavior that recursively erased the game world. It also means operators must use a deliberate backup/reset procedure to restore a template; startup is no longer a reset mechanism.

Practice includes the Aether Ring spawn pair derived from its metadata and the importer's default paste origin. Verify both spawn points in-game before opening the server to players.


### Practice queue validation (sixth pass)

Practice now checks arena spawn configuration at startup/reload and warns when an arena's world is not loaded. Disconnected queue entries and expired duel requests are cleaned automatically. Direct challenges are rejected when either player is already queued or duelling. This is still the existing shared-arena duel system; per-match isolated worlds are not yet implemented.

### Legacy multi-server code (not used by the default deployment)

The repository retains the old BungeeCord proxy, backend provisioning and fleet-management utilities for reference. They are excluded from the default Maven reactor and installer. Do not follow the historical proxy-pool or multi-backend instructions below for the NEXUS single-server deployment. The optional legacy proxy module can be included with `mvn -Pmulti-server clean verify`.

### Single-server deployment and lobby

The default deployment is one Paper process with local lobby/world navigation. See [`single-server/README.md`](single-server/README.md), [`single-server/NEXUS_LOBBY_MAP.svg`](single-server/NEXUS_LOBBY_MAP.svg), and [`single-server/NEXUS_LOBBY_MAP.md`](single-server/NEXUS_LOBBY_MAP.md). The lobby plugin provisions configured hub worlds, basic plazas, persistent NPCs and the selector hotbar item. Game maps still need to be imported or uploaded through the host's supported workflow.

Current gameplay limits remain: one configured BedWars match and one configured Minigames game per Paper process; complete post-match reset/reuse is not guaranteed yet. This is a single-server topology, not unlimited simultaneous arena matchmaking.

### Phase 0 build gate

On a build host with Java 21, Maven 3.9+, and repository access, run `python3 scripts/phase0_gate.py` from the repository root. It performs the structural audit and runs `mvn clean verify` when Maven is available. The JSON report is written to `docs/phase0-gate-report.json`. A missing Maven executable is a blocking result, never a successful build.

### Latest implementation pass: Pass 42

The default Maven build and installer now target one Paper server: eight Paper plugins, local-world routing, and a single-server deployment bundle. The BungeeCord module is optional and excluded by default. See `docs/PASS_42_CHANGELOG.md`. Maven compilation and live Paper testing remain outstanding.
Map metadata contract and importer validation: `docs/MAP_METADATA_CONTRACT.md`.


## Latest implementation status

See [`docs/IMPLEMENTATION_UPDATE_2026-12-20.md`](docs/IMPLEMENTATION_UPDATE_2026-12-20.md) for the latest completed work, validation results, and remaining release blockers.
