# NEXUS Single-Server Edition

The NEXUS default deployment runs all Paper plugins together on **one Paper server**. It does not require Velocity/BungeeCord or the Python backend-orchestration scripts. The old proxy module is retained only as an optional legacy build.

## What this profile changes

- The lobby selector routes players to worlds on this same Paper server instead of sending BungeeCord `Connect` messages.
- BedWars and Minigames no longer enrol every player who joins the server. Players enter deliberately with `/bwjoin` and `/mgjoin`.
- BedWars and Minigames scope their world/game listeners and scoreboards so they do not freeze or overwrite players who are elsewhere on the server.
- When a match ends, its participants return to the configured local lobby world; the plugins do not shut down the entire Paper server.
- Parkour's lobby return action teleports locally.

## Build

Build from the project root with Java 21 and Maven 3.9+:

```bash
mvn clean package
```

Or run `installer/install.sh` on Linux/macOS or `installer/install.ps1` on Windows. The installer stages the combined Paper plugin bundle at `deploy/single-server/plugins/`, maps at `deploy/single-server/maps/`, and sample configs at `deploy/single-server/configs/`.

The proxy plugin is deliberately excluded from the default build and single-server bundle. Install the eight Paper plugins from the staged `plugins/` folder into the one Paper server's `plugins/` folder. Install WorldEdit as well if using `NexusMapImporter`.

## Configure the server

1. Use Paper compatible with the root `pom.xml` and Java 21.
2. Build the release bundle using the GitHub Actions workflow or `installer/install.sh` on a machine with Java 21 and Maven 3.9+.
3. Install the NEXUS plugin JARs and copy the matching sample configs into the generated plugin folders. This is the one-time host installation step; Aternos does not expose a supported general-purpose API for uploading arbitrary custom plugin JARs or world files.
4. On first startup, `NexusLobby` automatically creates any missing hub worlds listed in `single-server.hub-worlds`, builds a simple safe plaza in each, and spawns the configured persistent NPCs. The compass hotbar item is given automatically. No `/nexusnpc create` commands are required. `/nexussetup` reruns provisioning after config changes.
5. Game map templates still need to be imported/provided once. The game plugins cannot invent the actual authored BedWars/practice/FFA map geometry from a filename. Use `/nexusmaps import <id>` where WorldEdit is supported, or upload/import the supplied world files through the host's supported world workflow.
6. Configure game modes and map coordinates in the relevant plugin configs. Some advanced modes (ranked database, multiple simultaneous queues, unlimited arena resets) are not yet fully implemented; see the limitation section below.
7. Restart Paper after plugin/config changes.

## Lobby map and player flow

See [`NEXUS_LOBBY_MAP.svg`](NEXUS_LOBBY_MAP.svg) for the top-down build blueprint and [`NEXUS_LOBBY_MAP.md`](NEXUS_LOBBY_MAP.md) for exact world names and NPC placement commands. The SVG is a conceptual layout, not an importable Minecraft schematic.

- Join at the main lobby (`world`). The compass in hotbar slot 1 opens the main inventory selector.
- Right-click the main-lobby NPCs or use the compass to enter `practice_lobby`, `bedwars_lobby`, or `minigames_lobby`.
- In the Practice lobby, NPCs open Unranked kit selection, Ranked kit selection, and FFA join menus. Unranked and Ranked buttons call the existing Practice queue commands.
- In the BedWars lobby, the queue NPC opens a GUI button that calls `/bwjoin`.
- In the Minigames lobby, the queue NPC opens a GUI button that calls `/mgjoin` for the game configured in `NexusMinigames/config.yml`.
- The compass remains available in all four hub worlds. It returns players to the main network selector; it does not require memorizing commands.
- Create persistent NPCs with `/nexusnpc create <menu-key>` while standing at the desired location. Examples: `main`, `practice`, `practice-kits`, `ranked-kits`, `ffa`, `bedwars`, `minigames`.

## Automatic setup behaviour

On startup, the lobby plugin checks the configured hub-world list, creates missing worlds, builds a configurable basic plaza, creates each configured NPC once (persistent entity tags prevent duplicates), and gives the compass selector on join/world change. Main-lobby NPCs route directly to the three sub-lobbies; sub-lobby NPCs open the relevant inventory menu. `/nexussetup` reruns this provisioning, and `/nexussetup reload` reloads the lobby config first.

This automates in-game hub scaffolding and navigation. It cannot install JARs onto Aternos, bypass a host's upload restrictions, create authored game map schematics, or provision remote hosting resources. Those actions require provider-supported access and a one-time deployment step.

## Important current limitations

- This is a **single-server testing profile**, not a multi-arena matchmaking system. BedWars has one configured match/map and Minigames has one configured game/map at a time. Their match state is shared per plugin instance.
- The current BedWars and Minigames implementations do not yet restore every changed block and reset all match state for an unlimited next-round loop. After a completed match, restart Paper during testing before starting another match. Do not treat the profile as production-ready continuous matchmaking.
- A single Paper server shares CPU, memory, tick rate and player capacity across all modes. Running every plugin and loading all map worlds may exceed a small free host's limits.
- Aternos generally does not provide arbitrary host-level Python execution or multi-server process control. The `.py` tools remain local build/validation helpers; they do not run inside Aternos. Aternos may restrict uploading custom plugin JARs; if its current plugin interface does not permit uploading the NEXUS JARs, use a supported host that permits custom Paper plugins (for example a Pterodactyl server) for actual plugin testing. Do not try to bypass the host's restrictions.
- `NexusMapImporter` requires WorldEdit. If WorldEdit cannot be installed on the chosen host, import worlds using that host's supported world-upload workflow instead.

## Future production migration

The old BungeeCord proxy module and backend tools remain in the repository for reference. They are not part of the default build. An optional legacy build can be requested with `mvn -Pmulti-server clean verify`; this is not the target deployment for this project.

## FFA rulesets
Players can select an FFA ruleset with `/ffa mode <name>`. The initial configured rulesets are `sword`, `uhc`, and `mace`; `/ffa mode` lists the available choices. Players using different rulesets are protected from cross-mode PvP. These rulesets currently share the configured FFA maps and global FFA statistics; separate mode-specific arenas and leaderboards are not yet implemented.
