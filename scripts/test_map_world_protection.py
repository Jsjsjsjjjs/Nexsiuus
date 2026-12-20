from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
importer = (ROOT / "map-importer/src/main/java/dev/nexus/maps/NexusMapImporter.java").read_text()
config = (ROOT / "map-importer/src/main/resources/config.yml").read_text()
bedwars = (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/Bedwars.java").read_text()
minigames = (ROOT / "minigames/src/main/java/dev/nexus/minigames/Minigames.java").read_text()

assert "implements CommandExecutor, TabCompleter, Listener" in importer
assert "registerEvents(this, this)" in importer
assert "applyPolicyWhenWorldLoads(WorldLoadEvent event)" in importer
assert "isManagedMapWorld(event.getBlock().getWorld())" in importer
assert "map-world.protect-blocks" in importer
assert "protectMapFromEntityExplosions(EntityExplodeEvent event)" in importer
assert "protectMapFromBlockExplosions(BlockExplodeEvent event)" in importer
assert "event.blockList().clear()" in importer
assert "applyMapWorldPolicy(createdWorld)" in importer
assert "for (World world : getServer().getWorlds()) applyMapWorldPolicy(world)" in importer
for rule in ("DO_DAYLIGHT_CYCLE", "DO_WEATHER_CYCLE", "DO_MOB_SPAWNING", "MOB_GRIEFING", "DO_FIRE_TICK", "TNT_EXPLODES"):
    assert rule in importer
assert "protect-blocks: true" in config
# Gameplay plugins explicitly opt valid mechanics back in after the global LOWEST-priority guard.
assert "e.setCancelled(false);" in bedwars and "matchController.destroyBed(owner.name);" in bedwars and "teamBedAlive(BwTeam team)" in bedwars
# Normal BedWars block placement must explicitly override the map importer's LOWEST guard
# after participant/state/build-height validation; TNT remains custom-handled and cancelled.
place_start = bedwars.index("public void onPlace(BlockPlaceEvent e)")
place_end = bedwars.index("public void onExplode(EntityExplodeEvent e)", place_start)
place_handler = bedwars[place_start:place_end]
assert place_handler.index("if (state != State.PLAYING") < place_handler.index("e.setCancelled(false);")
assert place_handler.index("if (b.getType() == Material.TNT)") < place_handler.index("e.setCancelled(false);")
assert "trackPlacedBlock(b)" in place_handler and "arenaRuntime.trackPlacedBlock(key)" in bedwars
assert "placed.add(b);" not in place_handler
assert "e.setCancelled(false); e.setDropItems(false);" in minigames
print("map world protection and gamerule contract: PASS")
