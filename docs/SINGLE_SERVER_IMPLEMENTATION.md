# NEXUS single-server implementation

The single-server architecture is now the **default and only target of the standard installer**. All eight Paper plugins run in one Paper process and use local world transfers. No proxy, remote backend fleet, or cross-server process orchestration is part of the normal setup.

## Default build/deployment changes

- The root Maven reactor includes the eight Paper plugins and excludes `proxy/`.
- The old BungeeCord proxy source remains available through the explicit `multi-server` Maven profile only (`mvn -Pmulti-server clean verify`).
- Linux and Windows installers build the default Paper-only reactor and stage exactly eight plugin JARs, map assets, configs and setup notes in `deploy/single-server/`.
- The five game plugins that have a `single-server-mode` switch default to `true`; the lobby's local-world navigation and automatic hub provisioning are enabled in the single-server config bundle.
- The backend fleet scripts are retained as legacy developer tools but are not invoked by the installer or needed on the host.

## Player navigation

The main lobby, Practice lobby, BedWars lobby and Minigames lobby are worlds on the same Paper server. Lobby NPCs and the hotbar selector route players by local teleport. Practice, FFA, BedWars, Minigames, Aim Trainer and Parkour are all entered through local commands/menus.

## Known gameplay limitations

- BedWars currently supports one configured match per Paper process.
- Minigames currently supports one configured game per Paper process.
- BedWars and Minigames do not yet guarantee a complete reusable round reset after every match; follow the module docs and do not assume unlimited rounds without a restart.
- This is not yet a multi-arena matchmaking implementation. Multiple game modes can be installed together, but they share one server's tick loop and resources.
- Eight FFA map manifest entries still lack verified spawn metadata. Their locations must be supplied/verified in-game; coordinates are not fabricated.
- Actual map geometry must be imported or uploaded. A `.schem` asset is not itself a loaded Minecraft world.

## Validation boundary

`scripts/validate_single_server.py` checks the default reactor/profile split, required Paper modules, config presence and single-server defaults. Structural and Python checks do not replace Maven dependency resolution, a live Paper startup, or in-game testing.

## Host boundary

The installer stages local files only. It cannot upload arbitrary JARs/worlds to Aternos or bypass provider restrictions. Install the bundle using the host's supported file/plugin workflow. WorldEdit is required for `/nexusmaps import`; otherwise use the provider's supported world-upload process.
