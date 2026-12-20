#!/usr/bin/env python3
"""Source-contract regression checks for BedWars session-owned Paper resources."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaRuntime.java").read_text()
RESOURCES = (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaResources.java").read_text()
ADAPTER = (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/Bedwars.java").read_text()

checks = {
    "runtime attaches only matching session/world resources": "sessionId.equalsIgnoreCase(resources.sessionId())" in RUNTIME and "worldName.equalsIgnoreCase(resources.worldName())" in RUNTIME,
    "runtime exposes resources through session owner": "public BedwarsArenaResources resources()" in RUNTIME,
    "runtime closes resources during round reset": "if (resources != null) resources.close();" in RUNTIME,
    "resources bind to one world": "private final String worldName;" in RESOURCES and "public boolean owns(World world)" in RESOURCES,
    "scoreboards are session-owned": "Map<UUID, Scoreboard> scoreboards" in RESOURCES and "resources.putScoreboard" in ADAPTER,
    "shop NPC ownership is session-owned": "Map<UUID, Entity> shopEntities" in RESOURCES and "arenaRuntime.resources().registerShopEntity(v)" in ADAPTER,
    "shop interaction checks owning resource": "resources().isShopEntity" in ADAPTER,
    "scheduled tasks are tracked by resource": "List<BukkitTask> tasks" in RESOURCES and "resources().trackTask(task)" in ADAPTER and "resources().trackTask(generatorHandle)" in ADAPTER,
    "resource close cancels tasks and removes owned NPCs": "public void close()" in RESOURCES and "cancelTasks();" in RESOURCES and "clearRoundEntities();" in RESOURCES,
    "plugin disable closes active resources": "arenaRuntime.resources().close()" in ADAPTER,
}

failed = [name for name, ok in checks.items() if not ok]
for name, ok in checks.items():
    print(f"{'PASS' if ok else 'FAIL'}: {name}")
print(f"{len(checks) - len(failed)}/{len(checks)} BedWars session resource checks passed")
if failed:
    raise SystemExit(1)
