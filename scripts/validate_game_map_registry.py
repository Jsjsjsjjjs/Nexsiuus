#!/usr/bin/env python3
"""Static contract checks for BedWars/Minigames imported-map template selection."""
from pathlib import Path
import yaml

ROOT = Path(__file__).resolve().parents[1]
manifest = yaml.safe_load((ROOT / "maps/manifest.yml").read_text(encoding="utf-8"))
entries = {row["id"]: row for row in manifest["maps"]}

importer = (ROOT / "map-importer/src/main/java/dev/nexus/maps/NexusMapImporter.java").read_text(encoding="utf-8")
assert 'row.put("game", entry.game())' in importer, "runtime registry must publish minigame type"
checks = {"importer publishes optional game and queue metadata": 'row.put("game", entry.game())' in importer and 'row.put("queue", entry.queue())' in importer}
for module, category, default_template in (
    ("bedwars", "bedwars", "bedwars-template"),
    ("minigames", "minigames", "minigame-template"),
):
    source = (ROOT / module / "src/main/java/dev/nexus" / module / ("Bedwars.java" if module == "bedwars" else "Minigames.java")).read_text(encoding="utf-8")
    config = yaml.safe_load((ROOT / module / "src/main/resources/config.yml").read_text(encoding="utf-8"))
    checks[f"{module}: optional map-id defaults to legacy mode"] = config.get("map-id") == ""
    checks[f"{module}: registry path is configurable"] = config.get("runtime-registry") == "maps/generated/runtime-map-registry.yml"
    checks[f"{module}: validates registry category"] = f'"{category}".equalsIgnoreCase' in source
    if module == "minigames":
        checks["minigames: validates configured game against registry metadata"] = "gameCompatible(row.get(\"game\"))" in source and "registered.equals(configured)" in source
    checks[f"{module}: requires enabled and verified registry entry"] = 'Boolean.TRUE.equals(row.get("enabled"))' in source and 'Boolean.TRUE.equals(row.get("verified"))' in source
    checks[f"{module}: requires world-folder-ready"] = 'Boolean.TRUE.equals(row.get("world-folder-ready"))' in source
    checks[f"{module}: validates level.dat before using imported world"] = 'new File(source, "level.dat").isFile()' in source
    checks[f"{module}: imported map becomes reset template"] = 'templateWorldName = importedWorld;' in source
    checks[f"{module}: missing map fails closed"] = 'was not found in the runtime registry' in source

assert entries["bedwars_astral_divide_solo"]["category"] == "bedwars"
assert entries["minigames_frostbite"]["category"] == "minigames"
assert entries["minigames_frostbite"]["game"] == "spleef"
assert entries["minigames_fusefall"]["category"] == "minigames"
assert entries["minigames_fusefall"]["game"] == "tntrun"
for label, passed in checks.items():
    print(("PASS" if passed else "FAIL") + " " + label)
assert all(checks.values()), "game map registry contract failed"
print(f"PASS registry consumer contracts: {len(checks)}")
