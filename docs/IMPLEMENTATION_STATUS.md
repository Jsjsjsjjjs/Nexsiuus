# NEXUS implementation status (first automation pass)

This pass adds safe repository-level automation and fixes one confirmed lobby routing mismatch. It does **not** claim that the runtime world importer, NPC layer, multi-instance game engines or new PvP modes are complete.

## Completed in this pass
- Added `maps/manifest.yml` with stable IDs and unique destination world names for all 15 supplied schematics.
- Added `maps/tools/validate_manifest.py` to validate manifest uniqueness, file presence, JSON metadata structure, declared sizes and known metadata coordinates.
- Fixed the lobby PvP destination from `pvp` to the existing proxy server ID `practice`.
- Added Linux and PowerShell preflight/build/staging scripts.
- Added a clear deployment warning: scripts do not pretend to paste schematics or configure a live host.

## Not yet implemented
- Runtime `.schem` importer using a verified WorldEdit/FAWE API.
- Creation/loading of persistent Paper worlds and automated metadata-to-world registration.
- Practice arena instance pool and per-kit new modes.
- Multi-mode FFA and per-map populations.
- Concurrent BedWars/minigame instance managers and reset systems.
- General lobby NPC integration (Citizens or another compatible dependency).
- Shared database migration, distributed state and website profile/leaderboard integration.

These are substantial runtime changes. They require dependency compatibility checks and integration tests against the exact Paper build. They must not be represented as completed merely because a manifest exists.

## Current operator steps
1. Install Java 21+, Maven 3.9+ and Python 3.
2. Run `installer/install.sh --check` or `installer/install.ps1 --check`.
3. Run the build/staging script after resolving any baseline compile errors.
4. Configure proxy forwarding, server addresses/ports and database secrets separately.
5. Import maps only using the current documented WorldEdit workflow until the runtime importer is implemented. Do not run a speculative script that creates empty worlds and calls them imported.

## Second implementation pass — runtime map import

Implemented in this pass:
- Added the `map-importer` Maven module (`NexusMapImporter`). It uses the public WorldEdit Bukkit API and requires WorldEdit to be installed on each Paper backend where maps are imported.
- The importer reads `maps/manifest.yml`, validates safe schematic paths, reads Sponge schematics, creates persistent Bukkit worlds, and pastes each clipboard at the configured origin.
- Added `/nexusmaps status`, `/nexusmaps import <id>`, and `/nexusmaps import all` (permission: `nexus.maps.admin`). Existing world folders are deliberately skipped; the importer never overwrites a world.
- Import operations are explicitly started by an admin, one map at a time. This avoids surprising server startup edits and lets operators schedule the synchronous paste during maintenance.
- Installer staging now places the map assets and importer plugin on all Paper backend folders.

Important operating constraints:
- Install a Paper-compatible WorldEdit build on each map-hosting backend. The project pins the WorldEdit 7.3.19 API, documented as compatible with Paper/Bukkit 1.21.4–1.21.11.
- Copy the generated `deploy/<backend>/maps/` directory beside that backend's server world directory. Start the backend once, then run `/nexusmaps status` and `/nexusmaps import all` from console or an operator account.
- Schematic pastes are synchronous and can temporarily pause a server. Import during maintenance and do not run all imports simultaneously across multiple backends.
- Importer creates persistent worlds but does not yet register those worlds with BedWars/Minigames queues, configure proxy routing, create lobby NPCs, or implement cross-server arena orchestration. Those remain separate gameplay integration work.
- Failed imports can leave a newly-created partial world folder. Inspect server logs and remove that specific partial folder only after confirming it contains no player data, then retry.

Verification status: manifest and Python map checks are available; Java compilation has not been run in this environment because Maven is not installed. Treat the new Java module as source-added but not yet build-verified until `mvn clean verify` succeeds on a machine with Maven 3.9+ and network access to PaperMC and EngineHub repositories.

## Third implementation pass — lobby navigation

- Added persistent, invulnerable, non-AI villager game NPCs to the existing lobby plugin. Admins can run `/nexusnpc create <game-key>` at a location; right-clicking the NPC routes through the existing BungeeCord plugin-message connection flow. `/nexusnpc remove` removes NEXUS-created NPCs within four blocks.
- Expanded the game selector configuration to include FFA, Aim Trainer, and Parkour alongside BedWars, Practice, and Minigames.
- Replaced remaining BLOCKRIFT branding in the lobby config with NEXUS.

NPCs use Bukkit entities and persistent-data tags; no Citizens dependency is required. Verify entity persistence and proxy routing on the actual Paper + proxy versions before production use.

## Third implementation pass — FFA map rotation

- FFA now reads an explicit list of imported world names from `ffa/config.yml` and loads existing configured map folders on startup. Missing folders are logged and skipped; the plugin does not create placeholder arenas.
- Added `/ffa maps` to show configured/loaded maps, `/ffa map <world>` to select an active map, and `/ffa rotate` to select the next loaded map.
- FFA spawn selection now filters manually configured spawn points to the active world. If no spawn points exist for that world, it uses that world's Bukkit spawn location.
- `maps/tools/validate_manifest.py` now checks that the FFA runtime map list matches the FFA entries in the source manifest.
- Operators should still inspect each imported FFA world and run `/ffa addspawn` at safe locations in that world before opening the server to players. The importer-generated default world spawn is a fallback, not a verified gameplay spawn.

Not completed in this pass: BedWars multi-arena matchmaking/reset lifecycle, minigame multi-instance orchestration, practice map-to-arena registration, ranked database/leaderboard completion, and end-to-end live-server testing.

## Fourth implementation pass — FFA rotation hardening

- Fixed a Java string-literal compile blocker in FFA world-name validation (`\\-` was an illegal Java escape; the hyphen is now placed at the end of the character class).
- Added optional timed map rotation using `rotation-seconds` in `ffa/config.yml`. `0` keeps rotation manual; a positive value rotates through configured worlds that are actually loaded.
- Automatic rotation reuses the same map-switch path as `/ffa rotate`, persists the selected active world, and respawns online players into that world's configured spawn points (or world spawn fallback).
- Updated validation: all 15 manifest entries pass; existing metadata verifier reports zero failures; all POMs parse as XML; all repository YAML files parse; installer shell scripts pass `bash -n`.

This remains source-level validation only. A full Java compile and live Paper test have not been performed because Maven is unavailable in the build environment. Timed rotation is disabled by default.

## Fifth implementation pass — Practice arena wiring and world safety

- Practice now has an initial Aether Ring arena entry derived from `maps/metadata/aether_ring.json` and the map importer's configured default paste origin `(0,64,0)`. The two spawn locations remain subject to in-game validation; operators can override them with the existing `/pvp arena` command.
- Practice matchmaking now continues checking other kit queues when one queue has no free arena, instead of returning early and starving all later queues.
- BedWars and Minigames no longer recursively delete their `bw-game` / `mg-game` folders at every startup. Existing worlds are loaded without destructive replacement. If neither a valid existing game world nor a valid template (`level.dat`) exists, the plugin disables itself instead of silently using the server's default world.
- This is a data-preservation correction, not multi-arena/multi-instance support. BedWars and Minigames still run their existing single-instance game model, and world reset automation remains unfinished.


## Sixth implementation pass — Practice queue and challenge hardening

- Added startup validation for configured Practice arena spawn locations and loaded worlds; invalid arenas now produce actionable warnings instead of failing silently during matchmaking.
- Added a warning when no kits are configured.
- Made command registration defensive so a missing `plugin.yml` command is logged rather than causing an immediate null dereference.
- Matchmaking now prunes disconnected queue entries and expired/disconnected duel requests on its regular tick.
- Added guards against stale kit references and challenges involving players already queued or duelling.
- Reloading Practice config now revalidates arena locations.

Validation: manifest, map metadata, POM XML, and selected YAML checks pass. Maven is not installed in this environment, so Java compilation and live Paper testing remain outstanding. These changes harden the existing single-server Practice flow; they do not yet implement isolated per-duel world instances or additional kits.

## Seventh implementation pass — map importer hardening

- Added strict manifest entry checks for stable IDs, world names, and schematic path traversal.
- Duplicate map IDs and destination world names are rejected.
- Added a single-batch lock to prevent overlapping import commands.
- Added best-effort rollback of a newly-created destination world if schematic paste/import fails; pre-existing worlds remain protected by the existing skip check.
- Documented rollback behavior and manual inspection requirements.

Validation: manifest and metadata scripts, YAML/XML parsing, installer shell syntax, Java source structural checks, and ZIP integrity were run. Maven compilation remains unavailable in this environment; runtime WorldEdit/Paper behavior is not claimed as tested.

## Eighth implementation pass — Practice lifecycle and operations

- `/leave` now exits a matchmaking queue or surrenders an active duel after the countdown; it cannot cancel a countdown already in progress.
- A challenger has one outgoing direct challenge at a time; sending another replaces the earlier outgoing request.
- Practice arena names configured through `/pvp arena` are validated and normalized to lowercase before being written.
- Added `docs/PRACTICE_OPERATIONS.md` with setup, command, and operational guidance.
- This does not implement isolated cloned worlds or multi-server matchmaking. Practice continues to allocate configured, already-loaded arenas on the current server.

## Ninth implementation pass — game startup and match safety

- BedWars now refuses startup unless at least two valid teams are configured and the configured minimum player count fits the available team capacity.
- BedWars and Minigames coordinate parsing now rejects malformed coordinate strings rather than allowing a `NumberFormatException` to interrupt plugin startup.
- Both games re-check connected participant counts before transitioning from lobby to active play, preventing a stale countdown from starting an under-populated match.
- Countdown notices and sounds are sent only to registered match participants, not every player connected to that backend.
- Minigames now validates the selected mode (`spleef` or `tntrun`), player limits, and floor block configuration at startup.

This remains a single-match-per-backend architecture. It does not implement concurrent arena instances, match isolation, or automatic arena cloning. Java compilation and live Paper testing remain outstanding where Maven/server runtime are unavailable.

## Tenth implementation pass — configurable backend world identity

- BedWars and Minigames now read `game-world` from their config rather than hard-coding `bw-game` / `mg-game`.
- Both modules validate the configured game-world and template-world folder names and reject path separators, traversal strings, invalid characters, and identical source/destination names.
- This enables **horizontal multi-instance deployment**: operators can run several independent Paper backends, each with a distinct game-world folder and its own game configuration, then route players through the proxy. It does not create concurrent match instances inside one Paper process, nor does it add automatic matchmaking/arena cloning.
- Defaults remain `bw-game` and `mg-game`, preserving existing installations.

Validation for this pass: Python manifest and metadata checks, XML/YAML parsing, shell syntax, Java source structural checks, and ZIP integrity. Maven compilation and live Paper tests are not claimed because Maven/server runtime are unavailable in this environment.

### Eleventh pass — proxy backend pools

Added `/play <pool>`/`/join` with least-populated eligible backend selection, optional per-backend capacity limits, `/network`/`/nexusstatus` pool availability reporting, and live player counts in `/servers`. Added example backend registrations for separate Practice, BedWars mode, Spleef, and TNT Run servers. Legacy `practice`, `bedwars`, and `minigames` destinations remain registered for the current lobby selector. This is proxy routing only; it is not a matchmaking queue or match reservation system. Build/live compatibility remains to be verified against the exact BungeeCord API artifact.


### Twelfth pass — proxy allocation reservations

- `/play <pool>` now reserves one temporary backend slot before initiating the connection, so concurrent allocation requests account for in-flight connections rather than all selecting the same apparently-free slot.
- Capacity checks and least-populated sorting include active temporary reservations.
- Reservations are released when BungeeCord reports that the connection attempt completed, whether it succeeded or failed; live connected-player counts remain the long-term source of truth.
- The reservation is deliberately short-lived and proxy-local. It is not a durable match reservation, does not allocate arenas, and does not coordinate multiple proxy processes.

Validation: source-level structural checks, XML/YAML parsing, map manifest and metadata checks, installer shell syntax, and ZIP integrity. Maven compilation and live BungeeCord tests remain unverified because Maven and a running proxy are not available in this environment.


### Thirteenth pass — live match directory API foundation

- Added the `live_matches` SQL table with match identity, game/mode, backend, map, lifecycle state, player counts, and heartbeat timestamps.
- Added public `GET /api/live-matches` (optionally filtered by game). It only returns active lifecycle states with a heartbeat in the last 90 seconds, so stale records from crashed servers disappear from the public directory.
- Added authenticated internal `POST /api/internal/matches/heartbeat` and `/api/internal/matches/finish` endpoints. They validate identifiers, state values, and player counts; the shared secret is read from `NEXUS_MATCH_API_KEY` and is never returned by public endpoints.
- This is a website/database registry foundation only. BedWars and Minigames do not yet publish heartbeats, so the endpoint will remain empty until those game plugins are integrated. It does not allocate arenas or create matches.

Validation: Node syntax checks, Python map manifest/metadata checks, POM XML parsing, YAML parsing, installer shell syntax, and ZIP integrity. MySQL integration and live backend publication were not run; Java compilation remains unverified.

### Fourteenth pass — BedWars and Minigames live heartbeat publishers

- BedWars and Minigames now optionally publish match records to the thirteenth-pass website heartbeat endpoint.
- Added per-backend `match-api.url`, `match-api.key`, `match-api.backend`, and `match-api.match-id` settings plus `map-name` and game mode metadata.
- Publishers send WAITING/STARTING/PLAYING/ENDING state and player/capacity counts every 30 seconds. Publishing is disabled safely when URL/key are not configured or identifiers are invalid.
- HTTP requests use Java's asynchronous `HttpClient`; Bukkit state is read on the main server thread and requests do not block gameplay.
- This still represents one match per game backend. A backend must have a unique `match-id`; the code does not yet create or allocate concurrent arenas. ENDING records age out of the public active list after the heartbeat window.

Validation: Node syntax, POM XML, YAML parsing, map manifest/metadata, shell syntax, Java source structure, and ZIP integrity. Full Java compilation and a live MySQL/website/Paper integration test were not available and are not claimed.


### Fifteenth pass — repeatable isolated arena backend provisioning

- Added `scripts/provision_arena.py`, a Python standard-library provisioner for BedWars Solo/Doubles/Quads and Minigames Spleef/TNT Run.
- It validates template worlds (`level.dat` required; symlinks rejected), refuses existing output paths, stages the copy, excludes `uid.dat`/`session.lock`, and creates unique world/backend/match IDs plus a plugin config.
- Added `docs/AUTOMATIC_ARENA_PROVISIONING.md` with deployment examples, proxy registration steps, secret handling, and explicit limitations.
- This enables repeatable horizontal scaling: one isolated arena match per Paper backend. It does not create concurrent arena instances inside one Paper JVM, launch servers, assign ports, hot-register proxy backends, or clean up live matches.

Validation: Python syntax compilation and provisioner smoke tests against temporary fixture worlds; YAML/XML parsing, existing map manifest/metadata checks, Java source structural checks, and ZIP integrity. Full Maven compilation and live Paper/proxy/MySQL integration remain unverified.

## Seventeenth implementation pass — batch backend orchestration

- Added `scripts/orchestrate_backends.py` as a batch controller over the existing single-host backend manager.
- Supports selected/all backend `start-all`, `stop-all`, and `status` operations, plus a non-mutating `--dry-run` preview.
- Validates registry structure and selected backend names before invoking any manager process.
- Processes start requests in stable sorted order and stop requests in reverse order; reports partial failures with a non-zero exit code.
- Does not claim player-aware draining, match allocation, proxy hot-reload, world deletion/reset, or crash recovery. Those remain future work.
- Validation performed: Python syntax compilation, CLI help, dry-run and invalid-name tests against a temporary registry, plus archive integrity. Full Paper/Maven integration was not performed.


## Eighteenth pass — single-server profile

Added an additive one-Paper-server profile for local-world routing. Lobby destinations can now resolve to worlds in the same server, BedWars and Minigames have opt-in join commands and scoped listeners for single-server mode, match completion returns participants to a local lobby without shutting down Paper, and Parkour can return locally. FFA is opt-in through `/ffa join`; Practice, FFA and Parkour protection listeners are scoped to their configured worlds so those plugins do not globally cancel events in the lobby or other modes. Added `single-server/configs/`, `single-server/README.md`, and combined single-server staging to both installer scripts. This profile still has one BedWars match and one Minigames match per plugin instance; complete round reset/reuse is not implemented. Maven compilation and live Paper/Aternos tests were not performed in this environment.

## Nineteenth pass — GUI-first hub network and lobby map blueprint

- Reworked `NexusLobby` menus into config-driven nested inventory GUIs. Menu items can open another menu (`menu:`), route to a local destination world (`route:`), or dispatch an existing player command (`command:`).
- Added the main selector and three sub-lobby destinations: Practice, BedWars and Minigames. The compass hotbar selector is restored whenever a player enters any configured hub world.
- Added Practice unranked/ranked kit menus and an FFA join menu; BedWars and Minigames GUI buttons call their existing `/bwjoin` and `/mgjoin` entry points.
- Updated NPC creation so `/nexusnpc create <menu-key>` creates a persistent villager that opens the selected menu. NPC interaction and inventory menus are protected from item movement.
- Enabled local single-server mode in the sample configs for Practice, BedWars, Minigames, FFA and Parkour. Added compatibility destination aliases for the existing multi-server names.
- Added `single-server/NEXUS_LOBBY_MAP.svg` and `single-server/NEXUS_LOBBY_MAP.md`, a conceptual top-down build blueprint and the world/NPC setup procedure. The SVG is not a Minecraft `.schem` or ready-made world.

Validation: YAML parsed for all project config files; menu references and route destinations validated; POM XML parsed; Java source delimiter checks; Python scripts compile; website JavaScript syntax and installer shell syntax checked. Maven is unavailable, so Java compilation and live Paper/Aternos testing were not performed.

Limitations: the BedWars plugin still has one configured match/team size per Paper process, and Minigames still runs one configured game type per process. The new GUIs provide entry points to those existing systems; they do not create independent multi-mode queues or simultaneous arena instances. Ranked Practice still requires a configured database.

## Twentieth pass — automatic single-server hub provisioning

The single-server lobby now performs first-boot hub provisioning when `single-server.automation.enabled` is true. It checks/creates the configured hub worlds, sets their spawn points, builds a basic safe plaza from configurable materials, and spawns persistent NPCs from configuration only when an NPC ID is not already present in that world. Main-lobby NPCs route directly to the Practice, BedWars and Minigames lobbies; sub-lobby NPCs open the configured queue/kit GUIs. The hotbar selector remains automatically issued on join and hub-world changes. Added `/nexussetup` (and `/nexussetup reload`) to rerun provisioning after an administrator changes configuration.

Added a GitHub Actions workflow (`.github/workflows/build-single-server.yml`) to build the Maven modules and publish a downloadable single-server release artifact on manual dispatch or version tags. Updated the single-server guide to distinguish automatic in-game setup from provider-level deployment.

Validation completed: map manifest (15 maps), YAML parsing, Java source brace/feature checks, Python syntax, Node syntax, shell syntax, Maven POM XML and ZIP integrity. Java compilation and live Paper/Aternos testing remain unverified because Maven is unavailable in this environment. Aternos/provider file uploads, custom-JAR permissions, importing authored game maps, and external service credentials cannot be automated from this repository without supported provider access. Basic hub plazas are generated; they are not the detailed authored map schematic.


## Twenty-first implementation pass — category-scoped map imports

- Extended `/nexusmaps import` to accept a manifest category as well as a single map ID or `all`. Supported category values are taken directly from enabled manifest entries (currently `practice`, `bedwars`, `parkour`, `minigames`, and `ffa`).
- Added tab completion for `status`, `import`, all enabled map IDs, and available categories.
- Updated importer usage documentation and clarified that creating persistent map worlds does not automatically register them with the single-instance BedWars/Minigames engines or populate Practice arena spawns.
- Retained the existing non-overwrite guard, one-batch lock, synchronous paste behavior, and best-effort rollback.

Validation in this pass: source structure and YAML/POM parsing are checked by the repository validation commands; full Maven compilation and live Paper/WorldEdit testing remain unperformed in this environment. Category imports must be tested on a disposable Paper server before production use.

## Twenty-second pass — map import preflight

- Added `/nexusmaps check <id|category|all>` to validate selected schematics without creating worlds.
- Import now preflights the complete selected batch before creating the first world; any blocked map cancels the batch before mutation.
- Added operator documentation and command examples.
- Safety remains conservative: existing world folders are never overwritten, schematic paths are constrained to the maps directory, and oversized schematics are rejected.
- Validation: static checks and repository packaging performed. Maven compilation and live Paper/WorldEdit import testing require a compatible Java 21 + Paper 1.21.11 + WorldEdit server environment and are not claimed here.


## Twenty-third pass — importer operations and batch result reporting

- Added `/nexusmaps reload` to reload the importer configuration and manifest, with a guard preventing reload during an active import batch.
- Added tab completion for `check` selectors as well as `import` selectors.
- Replaced the unconditional batch-finished message with succeeded/failed-or-skipped totals. Unexpected per-map runtime errors are logged and counted so the next selected map can still be processed.
- Updated command usage and importer documentation.

Validation: YAML/POM parsing, Python map manifest validation, Java source structural checks, Node syntax, shell syntax, Python syntax and ZIP integrity. Maven compilation and live Paper/WorldEdit tests remain unverified. Import remains synchronous and must be tested during maintenance on a disposable server.


## Twenty-fourth pass — specification-aligned Phase 0 baseline audit

- Added `docs/PHASE0_BASELINE_AUDIT.md` as the baseline record against the supplied authoritative Claude implementation specification.
- Confirmed the current BungeeCord production baseline; single-server mode remains a separate testing profile.
- Recorded the manifest gap: eight FFA entries have no metadata path and no corresponding FFA metadata JSON files were present.
- Recorded the current importer limits and the distinction between imported worlds and game-plugin registration.
- Manifest validation passed for 15 unique IDs/worlds; `verify_maps.py` passed its seven metadata-backed maps.
- Maven build and Java compilation were not run because Maven is not installed; live server testing remains outstanding.

## Additional implementation pass — acceptance and shared-data scaffold

- Added `database/migrations/001_shared_pvp_data.sql`, an additive migration for UUID player identity, per-mode ratings, match records, participants and admin audit events. Existing tables are not dropped or rewritten.
- Added `installer/acceptance.py`, a read-only static preflight that records schematic SHA-256 checksums and reports phase-level blockers in `docs/phase-acceptance-preflight.json`.
- Added `docs/PHASE_COMPLETION_MATRIX.md` with evidence-based phase statuses and explicit production gates.
- This pass does not claim phases 1–8 complete: runtime multi-instance gameplay, importer idempotency/backup/restore, missing FFA metadata, NPC implementation, database/website adapters, Maven build and live acceptance tests remain open.


## Twenty-seventh implementation pass — importer dry-run and persistent idempotency

- Added `/nexusmaps import <id|category|all> --dry-run`. It performs the same complete-batch preflight and reports ready versus unchanged maps without creating or modifying worlds.
- Added a persistent `plugins/NexusMapImporter/imports.yml` ledger. Successful imports record a SHA-256 fingerprint covering the schematic bytes, optional metadata bytes/path, destination world, paste origin and importer version.
- An unchanged world with a matching ledger entry is safely skipped on repeat import. An existing world without a matching ledger entry, or with changed source inputs, is refused; no automatic overwrite or deletion occurs.
- Preflight now checks declared metadata paths when present. The eight FFA entries still have no metadata files, so their spawn/objective metadata remains unresolved and has not been invented.
- Backup/restore, force-replacement, full map-to-game-plugin registration and live in-game verification remain unimplemented.

Validation performed: 15-map manifest validation passed; YAML and Maven POM XML parsing passed; Python syntax compilation passed; website JavaScript syntax passed; installer shell syntax passed; static acceptance reported 11/17 checks passing. Maven is not installed in this environment, so Java compilation was not run. No Paper/WorldEdit live import was performed.


## Pass 28 — Phase 0 build-baseline hardening

- Pinned `maven-compiler-plugin` 3.13.0 with Java 21 `release` and UTF-8 encoding in the root reactor.
- Added `scripts/validate_phase0.py`; 23/23 structural checks passed, including all nine module POMs and all declared plugin/proxy entrypoint classes.
- Added `docs/PHASE0_COMPLETION_REVIEW_PASS28.md` with reproducible evidence and the remaining exit gates.
- Maven is still unavailable in this environment; package-manager installation timed out. `mvn clean verify`, dependency resolution and live server regression tests remain unverified. Phase 0 therefore remains PARTIAL rather than being falsely closed.

## Pass 29 — executable Phase 0 exit gate

- Added `scripts/phase0_gate.py` to check the Java 21 runtime, Maven 3.9+ availability, all nine Maven reactor modules, their parent coordinates, and the existing structural audit.
- When Maven is installed, the gate executes `mvn -B -ntp clean verify`; it records actual output and fails closed on missing Maven or a failed build.
- Captured this environment's result in `docs/phase0-gate-report.json`.
- Validation: structural audit 23/23; manifest 15/15; seven metadata-backed map verifications; lobby configuration; all POM XML; all YAML; Python compilation; Node syntax; shell syntax; ZIP integrity.
- Phase 0 remains PARTIAL: Java 21 is available, but Maven is not installed, so the full Maven reactor build and external dependency resolution were not run. Live Paper/BungeeCord regression testing also remains outstanding.

## Thirtieth implementation pass — continuous integration build path

- Added a push/PR/manual GitHub Actions workflow that validates maps, Phase 0 structure, lobby routing, Python/Node/shell syntax, YAML and Maven descriptors, then runs `mvn clean verify` across all nine Maven modules on Java 21.
- Successful CI runs stage all nine plugin JARs together with map assets and single-server sample configs as a downloadable artifact. The workflow is read-only and does not attempt provider deployment or access production secrets.
- Added `docs/CI_BUILD_AND_RELEASE.md` explaining how to trigger the workflow and what a successful result does and does not prove.

Pass 30 local checks: 15-map manifest PASS; seven metadata-backed map checks PASS with zero failures; Phase 0 structural audit 23/23 PASS; lobby config 6 menus PASS; Python, Node, shell, YAML and POM parsing PASS. Maven was not available locally, so no Java build success is claimed. Phase 0 remains PARTIAL pending a successful CI Maven run and live-server acceptance.


## Pass 31 — Phase 1 map safety and Phase 2 registry foundation

- Added `/nexusmaps verify <id>` to check the destination `level.dat` and match the current source fingerprint against the successful-import ledger. The command explicitly does not claim in-game validation or game-plugin registration.
- Added `/nexusmaps backup <id>` to save a loaded world and create an atomic ZIP snapshot under the importer plugin data folder. Symbolic links are refused. Existing-world overwrite and restore are still not enabled.
- Added `maps/tools/compile_registry.py` and checked-in `maps/generated/map-registry.json`. The generated index carries stable map IDs, backend/world routing identifiers, source hashes, and explicit metadata completeness. CI now checks that the compiled registry is current.
- Registry output contains all 15 manifest entries. Seven have metadata; eight FFA entries are marked `operator_data_required`. No spawn locations or game coordinates were fabricated.

Pass 31 validation: manifest validation, metadata geometry verification, registry compilation/currentness, Phase 0 structural audit, lobby config validation, Python syntax, Node syntax, shell syntax, YAML parsing, Maven POM XML parsing, and ZIP integrity. Maven compilation and live Paper/WorldEdit tests remain unverified in this environment.

Phase status: Phase 1 has improved import verification and backup support but is not complete (restore/force-replacement and full game-plugin registration remain open). Phase 2 has a stable compiled registry foundation but is not complete (runtime shared registry integration and backend availability/status are still open). Phases 3–8 remain in progress/not complete.


## Pass 32 — conservative map backup restore

- Added `/nexusmaps restore <id> <backup-file.zip>` for timestamped backups created by this plugin. The filename must belong to the requested map ID.
- Restore is permitted only when the destination world folder is absent and the world is not loaded; it never overwrites an existing world.
- Archive extraction occurs in a temporary sibling directory. Absolute paths, parent traversal and backslash paths are rejected; extraction is capped at 8 GiB and must contain `level.dat` before the staging directory is moved into place. Failed extraction cleans up the staging directory on a best-effort basis.
- Added restore tab completion and updated plugin command usage/documentation.

Pass 32 validation: source-level review of archive path checks, staging/cleanup and overwrite refusal; Python map manifest and registry checks; Phase 0 structural audit; YAML and Maven POM parsing; Python compilation; website Node syntax; installer shell syntax; ZIP integrity. Java compilation and live Paper/WorldEdit restore testing remain unverified because Maven and a live server are unavailable.

Phase 1 remains PARTIAL: safe restore is now implemented, but force-replacement and automatic registration with game plugins are still open. Phase 2 runtime registry consumers remain open. The later gameplay phases have not yet been completed.

### Pass 33 update — importer metadata spawn integration

The map importer now uses metadata-relative `waiting`, `start`, or first `spawns` coordinates to set each imported world's Bukkit spawn after applying the configured paste origin. Preflight parses supported coordinates before world creation and rejects invalid numeric coordinates. Unsupported/missing spawn metadata falls back to the prior schematic-centre spawn with a warning. This is not yet game-plugin arena registration; per-team BedWars, duel, minigame, parkour checkpoint, and FFA spawn integration remains open. See `docs/PASS_33_CHANGELOG.md`.

### Pass 34 update — explicit protected map replacement

- Added opt-in `/nexusmaps import <id|category|all> --replace` for changed/unverified destination worlds. Default imports remain non-destructive and unchanged imports still skip idempotently.
- Replacement refuses a loaded world containing players, creates a timestamped ZIP backup, unloads an empty loaded world, stages the old world folder, then imports the new schematic. A failed import attempts to remove only its own partial world and restore the staged previous folder.
- The new fingerprint ledger is committed only after the new world has been saved. Failed quarantine cleanup after commit is logged for manual cleanup rather than invalidating the new world.
- Added a source-level CI safety gate for replacement guardrails. This is not a substitute for Paper runtime tests.

Pass 34 remains unverified at Java compile/runtime level because Maven and a live Paper/WorldEdit server are unavailable here. Automatic deregistration/re-registration with game plugins is still open, so replacement must be run during maintenance and followed by game-plugin-specific validation.

### Pass 35 update — runtime map registry / FFA discovery

The map importer now publishes `maps/generated/runtime-map-registry.yml` with stable IDs, categories, target worlds, source/import fingerprints, folder readiness, verification and loaded state. FFA consumes verified FFA entries automatically when the registry is present; its explicit config list remains a compatibility fallback. FFA's map allow-list, selection, listing and rotation use the discovered map set. This is a first runtime integration, not yet a complete shared registry consumer across all game plugins. Eight FFA maps still lack metadata, so the registry can confirm their schematic/world import fingerprint but cannot make them gameplay-ready or supply spawn coordinates. See `docs/PASS_35_CHANGELOG.md`.

### Pass 36 update — Practice runtime registry

Practice now consumes verified Practice-world records from the Map Importer runtime registry, loads verified world folders, and filters configured arena spawn pairs against the verified world set. Legacy explicit configuration remains supported if the registry is absent. See `docs/PASS_36_CHANGELOG.md`. This is static-contract validated only; Maven compilation and live Paper tests remain open.

### Pass 39 — isolated backend provisioning
- Added `scripts/provision_match_backend.py` to clone an operator-prepared Paper backend template into a distinct backend directory, excluding mutable world, log, cache, and crash-report state.
- The tool assigns a unique bind/port, registers the backend atomically in `runtime/backends.json`, and supports a non-mutating `--dry-run`.
- It does not start the backend, edit BungeeCord configuration, invent match secrets, or alter `online-mode`; operators must configure secure BungeeCord forwarding and firewall isolation before use.
- This enables multiple isolated BedWars/Minigames backend processes on a host, but does not itself implement an in-process multi-arena manager or player matchmaking.

### Pass 41 — backend fleet operations

Added `scripts/backend_fleet.py` for explicit-prefix batch start/stop/restart/status
operations, all-member preflight, dry-run, and rollback of earlier starts after a
later start failure. Added four unit tests and CI coverage. The existing process
manager remains Linux-oriented; remote panel orchestration and live network tests
remain deployment tasks.


### Forty-second pass — single-server is now the default target

- Changed the root Maven reactor to build the eight Paper plugins by default; the BungeeCord proxy module is opt-in through `-Pmulti-server`.
- Reworked Linux and Windows installers to build and stage only `deploy/single-server/`, containing the eight Paper plugin JARs, map assets, and single-server configs.
- Updated CI to validate and package the single-server bundle rather than staging a proxy plugin.
- Added `scripts/validate_single_server.py` to verify the Paper-only reactor, required plugin/config set, and single-server defaults.
- Updated the primary README and deployment docs so the one-Paper-server topology is the source of truth.

Validation in this pass: single-server validator passed; Phase 0 structural audit passed 26/26; backend registry and fleet unit tests passed 4/4 each; map manifest validation passed (15 unique entries); Python bytecode compilation and Bash syntax checks passed. Maven is unavailable in this environment, so Java compilation and live Paper testing remain unverified.


## Pass 48 update

BedWars and Minigames now contain dependency-free multi-session registry foundations with capacity, world ownership, player ownership and lifecycle guards. These are not yet connected to gameplay handlers; both plugins remain single-match in live behavior until the next integration pass. See `PASS_48_CHANGELOG.md`.


## Pass 53 update
BedWars and Minigames session registries now use normalized session/world indexes and canonical player-session keys. Registry harnesses pass. Gameplay handlers remain single-match and require further refactoring. See `PASS_53_CHANGELOG.md`.

## Pass 54 update
Added pure per-match gameplay state models for BedWars and Minigames and JDK-backed isolation harnesses. They independently track match-local team/player/bed/armor/placed-block state (BedWars) and participant/alive/floor-reset state (Minigames). Both harnesses prove cross-session mutations do not leak. Existing Bukkit gameplay handlers still use plugin-wide state; integration is the next required step and simultaneous playable matches are not yet complete. See `PASS_54_CHANGELOG.md`.

## Fifty-fifth pass — session-owned gameplay state

BedWars and Minigames session registries now own their corresponding typed per-match state objects. A state can be attached once, only before the session starts, and its match ID must match the session ID. Closing a session stops the attached gameplay state before clearing player and world indexes. Registry harnesses compile the state model and registry together and verify independent ownership and cleanup. CI explicitly runs the isolated state-model harness.

This does not yet connect existing Bukkit gameplay handlers, timers, inventories, scoreboards, NPCs or arena reset code to the session objects. The plugins' legacy single-match gameplay paths remain active, so simultaneous live matches are not yet complete.

Validation: state model harnesses (2/2), session registry harnesses (2/2), backend registry (4/4), backend fleet (4/4), FFA mode tests, single-server isolation audit tests (3/3), single-server validation and Phase 0 structural audit (26/26) passed. Maven clean verify and live Paper tests were not run.


## Pass 67 — map importer source correction

Fixed a real Java compile blocker in `NexusMapImporter.loadManifest()`: `game` and `queue` were read from an undefined `ConfigurationSection` even though the manifest loop uses raw map rows. The importer now reads those fields from each row, rejects unsupported categories and invalid BedWars/Minigames mode values, and requires `level.dat` before an import-ledger entry can be considered unchanged. Added a manifest/importer contract regression test. All Python test scripts passed. Maven compilation and live Paper/WorldEdit validation remain outstanding.


## Session-owned event routing and lobby inventory isolation

- BedWars and Minigames now resolve event world/player ownership through their `MatchSessionRegistry` indexes instead of relying solely on a plugin-wide `World` reference.
- Applied registry ownership checks to movement, block interaction, combat, pickup/drop, food, shop, and inventory/gameplay event paths where applicable.
- Fixed a server-wide BedWars inventory bug: while BedWars was waiting, its inventory click handler could cancel inventory interactions for unrelated players. Cancellation is now limited to players registered in the BedWars match; the BedWars shop remains protected.
- These checks harden current single-session handlers and establish the routing boundary required for per-arena controllers. They do **not** make multiple concurrent matches work: each plugin still has shared gameplay collections and one active controller.

Validation performed: session event ownership regression audit, existing live-session wiring and gameplay-state integration tests, full Python test suite, manifest/metadata validation, single-server validation, Phase 0 audit, Python compilation, YAML/XML parsing, and archive integrity. Maven compilation and live Paper event testing were not available and are not claimed.
