# NEXUS automation: what is and is not hands-free

## Automated inside the Paper server

- Create missing configured hub worlds on startup.
- Build a basic safe plaza at each hub spawn.
- Spawn configured NPCs once and retain them across restarts.
- Give players the selector compass on join and when entering a hub world.
- Route NPCs to the three sub-lobbies and open the mode/kit GUIs there.
- Re-run hub provisioning with `/nexussetup` after configuration changes.

## Automated by the build pipeline

- GitHub Actions builds all Paper plugin modules with Java 21/Maven.
- It stages the single-server plugins, maps, sample configs and documentation.
- It publishes a downloadable ZIP artifact for manual installation.

## Not automatable on Aternos without provider-supported access

Aternos does not give a server owner unrestricted host-level process control or a general API to install arbitrary plugin JARs and upload/import arbitrary worlds. NEXUS therefore cannot legitimately promise zero-click deployment to Aternos. The owner must use the host's supported software/plugin/world upload controls for the initial deployment, and Aternos may not allow custom NEXUS JARs at all. Do not attempt to bypass those restrictions.

## Still requires authored game assets or game-engine work

The auto-generated plazas are starter hubs, not a complete hand-built lobby map. BedWars and Minigames still require their template worlds; FFA and Practice require their arena worlds/coordinates. A `.schem` file is not a world by itself: it must be pasted by a compatible importer/WorldEdit or converted into a world by a supported build pipeline. Matchmaking is currently one configured BedWars match and one configured Minigames match per Paper instance, not an unlimited multi-arena queue service. Ranked Practice requires a working database.

## Practical deployment path

1. Build the ZIP through GitHub Actions.
2. Confirm the target host permits the NEXUS plugin JARs and required Paper version.
3. Install the plugin JARs/configs once using the provider's supported interface.
4. Start Paper. The Lobby plugin creates the hub worlds, basic plazas and NPCs automatically.
5. Import/provide the game template worlds once. The gameplay plugins can then run their configured modes.

A Pterodactyl deployment with an authorized panel API or a VPS controller can automate more of the host-level provisioning than Aternos. Provider API permissions and resource limits still apply.
