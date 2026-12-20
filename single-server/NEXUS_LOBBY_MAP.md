# NEXUS lobby and navigation blueprint

This is the intended player journey for the single-Paper/Aternos test deployment. The accompanying SVG is a **conceptual top-down build plan**, not a ready-to-import `.schem` or world save.

## World structure

| World folder | Role | Player access |
|---|---|---|
| `world` | Main lobby and spawn | Join spawn, hotbar compass, Practice/BedWars/Minigames NPCs |
| `practice_lobby` | Practice sub-lobby | Unranked, Ranked and FFA NPCs; kit selector menus |
| `bedwars_lobby` | BedWars sub-lobby | BedWars queue NPC |
| `minigames_lobby` | Minigames sub-lobby | Spleef/TNT Run queue NPCs |
| `nexus_practice_aether_ring` | Practice duel arena | Entered by the Practice plugin when a duel is allocated |
| `nexus_ffa_colosseum` | FFA arena | Entered through `/ffa join` from the FFA NPC/menu |
| `bw-game` | BedWars game world | Entered through `/bwjoin` |
| `mg-game` | Minigame world | Entered through `/mgjoin` |

The four lobby worlds must be present and loaded before the menu routes can teleport players to them. Import/create the lobby worlds with the exact folder names above. Game worlds are managed by their respective plugins and must also be correctly configured.

## Suggested physical build layout

### Main lobby (`world`)
- Build a central spawn plaza around the configured spawn point.
- Place three clearly separated NPC stations: Practice, BedWars and Minigames.
- Place the NPCs where players can approach without crowding the spawn point.
- Give the player a compass in hotbar slot 1. Right-clicking it opens the main network selector from every configured hub world.
- The NPCs and compass open the same menus; no player needs to remember commands.

### Practice lobby (`practice_lobby`)
- Build a compact warm-up plaza.
- Place an Unranked Queue NPC, Ranked Queue NPC and FFA NPC.
- Unranked and Ranked open kit-selection inventory menus.
- FFA immediately invokes the FFA plugin's join command.
- Practice's own `/pvp setlobby` should be used to set its return lobby inside this world.

### BedWars lobby (`bedwars_lobby`)
- Build a staging area with a BedWars Queue NPC.
- The queue GUI button invokes `/bwjoin`.
- The current BedWars mode/team size is configured in `NexusBedwars/config.yml`; the GUI does not dynamically switch team size yet.

### Minigames lobby (`minigames_lobby`)
- Build a staging plaza with Spleef and TNT Run NPC stations.
- The currently configured minigame is selected in `NexusMinigames/config.yml`; `/mgjoin` joins that configured match. The menu labels must match the active configuration. A dynamic multi-mode queue is not implemented yet.

## Creating NPCs in-game

After installing `NexusLobby`, stand at the exact desired NPC position and run these as an operator:

```text
/nexusnpc create main
```

Place this in `world` for the main network selector NPC (or use `practice`, `bedwars`, and `minigames` for direct sub-lobby menu NPCs).

```text
/nexusnpc create practice
```

Run that in `practice_lobby`. It opens the Practice lobby menu. For separate NPC stands that jump straight to the kit selectors, also place:

```text
/nexusnpc create practice-kits
/nexusnpc create ranked-kits
/nexusnpc create ffa
```

These three NPCs open Unranked kit selection, Ranked kit selection and the FFA join menu respectively.

```text
/nexusnpc create bedwars
```

Run that in `bedwars_lobby`.

```text
/nexusnpc create minigames
```

Run that in `minigames_lobby`. This opens the configured minigame queue. The current plugin config runs either Spleef or TNT Run per Paper instance; separate simultaneous Spleef and TNT Run queues are not implemented yet.

NPCs are persistent villagers with their menu action stored in entity persistent data. To remove NEXUS NPCs, stand within four blocks and run `/nexusnpc remove`.

## Aternos / single-server notes

- Install the custom NEXUS plugin JARs only if the hosting software and provider allow custom plugins. Aternos may restrict arbitrary custom plugin uploads; if the required JARs cannot be installed, use a Paper host that permits them.
- No Python controller or Velocity proxy is required for this profile.
- All destination worlds share one Paper process and its RAM/CPU. This is a hub-and-world design, not independent backend servers.
- The current BedWars and Minigames implementations each run one configured match per Paper process. They are not yet independent multi-arena queue managers.
- Ranked Practice requires its database settings to be configured; otherwise the plugin reports ranked as unavailable.
- Keep the NEXUS Lobby plugin's `single-server.enabled: true` and ensure the world names in `single-server.hub-worlds` and `destinations` match the actual world folder names.
