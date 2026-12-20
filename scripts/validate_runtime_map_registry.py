#!/usr/bin/env python3
"""Static contract checks for importer -> shared runtime registry -> backend consumers."""
from pathlib import Path
import yaml

root = Path(__file__).resolve().parents[1]
manifest = yaml.safe_load((root / "maps/manifest.yml").read_text(encoding="utf-8"))
maps = manifest.get("maps", [])
ids = [m.get("id") for m in maps]
worlds = [m.get("world") for m in maps]
assert len(ids) == len(set(ids)), "duplicate map IDs"
assert len(worlds) == len(set(worlds)), "two maps target the same world"
assert len(maps) == 15, f"expected 15 manifest maps, found {len(maps)}"

importer = (root / "map-importer/src/main/java/dev/nexus/maps/NexusMapImporter.java").read_text(encoding="utf-8")
ffa = (root / "ffa/src/main/java/dev/nexus/ffa/Ffa.java").read_text(encoding="utf-8")
config = yaml.safe_load((root / "ffa/src/main/resources/config.yml").read_text(encoding="utf-8"))
practice = (root / "practice/src/main/java/dev/nexus/practice/Practice.java").read_text(encoding="utf-8")
practice_config = yaml.safe_load((root / "practice/src/main/resources/config.yml").read_text(encoding="utf-8"))

checks = {
    "importer publishes generated runtime registry": "runtime-map-registry.yml" in importer and "publishRuntimeRegistry()" in importer,
    "registry records verified fingerprint state": 'row.put("verified", verified)' in importer and 'row.put("source-fingerprint", current' in importer,
    "registry records world folder and loaded state": 'row.put("world-folder-ready", folderReady)' in importer and 'row.put("loaded", Bukkit.getWorld' in importer,
    "FFA consumes verified registry records": "runtimeFfaWorlds()" in ffa and "Boolean.TRUE.equals(verified)" in ffa,
    "FFA retains config fallback": "if (configured.isEmpty()) configured = getConfig().getStringList(\"maps\")" in ffa,
    "FFA gameplay uses discovered map set": "activeMapWorlds.contains(world.getName())" in ffa and "List<String> maps = activeMapWorlds" in ffa,
    "runtime registry enabled by default": config.get("use-runtime-registry") is True,
    "Practice consumes verified registry records": "refreshRuntimePracticeArenas()" in practice and '"practice".equalsIgnoreCase(category.toString())' in practice,
    "Practice loads verified world folders": "new File(folder, \"level.dat\")" in practice and "Bukkit.createWorld(new WorldCreator(worldName))" in practice,
    "Practice excludes stale or cross-world arenas": "verifiedWorlds.contains(worldOne)" in practice and "worldOne.equals(worldTwo)" in practice,
    "Practice preserves unavailable arena configuration": "Configuration was preserved" in practice and "runtimeEligibleArenas.add(arenaName)" in practice,
    "Practice matchmaking filters unavailable arenas": "runtimeArenaFilterActive && !runtimeEligibleArenas.contains(k)" in practice,
    "Practice retains legacy fallback when registry absent": "retaining explicitly configured Practice arenas" in practice,
    "Practice registry enabled by default": practice_config.get("use-runtime-registry") is True,
}
for label, passed in checks.items():
    print(("PASS" if passed else "FAIL") + " " + label)
assert all(checks.values()), "runtime registry integration contract failed"
print(f"PASS manifest uniqueness: {len(maps)} maps, {len(set(worlds))} distinct world names")
