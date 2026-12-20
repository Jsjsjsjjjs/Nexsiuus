#!/usr/bin/env python3
"""Regression checks for generated FFA schematic-relative spawn metadata."""
import json
import math
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
EXPECTED = {
    "ffa_colosseum", "ffa_ashen_kingdom", "ffa_voidlands", "ffa_neon_district",
    "ffa_desert_outpost", "ffa_frostfall", "ffa_netherforge", "ffa_sakura_garden",
}
manifest = (ROOT / "maps/manifest.yml").read_text(encoding="utf-8")
blocks = re.split(r"(?m)^  - id: ", manifest)[1:]
entries = {}
for block in blocks:
    map_id = block.splitlines()[0].strip()
    meta = re.search(r"(?m)^    metadata: (.+)$", block)
    if meta:
        entries[map_id] = meta.group(1).strip()
assert EXPECTED.issubset(entries), f"missing FFA metadata paths: {sorted(EXPECTED - entries.keys())}"
for map_id in sorted(EXPECTED):
    path = ROOT / "maps" / entries[map_id]
    data = json.loads(path.read_text(encoding="utf-8"))
    assert data["schema-version"] == 1, map_id
    assert data["map-id"] == map_id, map_id
    assert data["coordinate-space"] == "schematic-relative", map_id
    assert data["operator-verification-required"] is True, map_id
    assert data["spawn-source"] == "maps/tools/build_ffa_maps.py authored geometry", map_id
    size = data["size"]
    assert len(size) == 3 and all(isinstance(v, (int, float)) and v > 0 for v in size), map_id
    spawns = data["spawns"]
    assert len(spawns) >= 4, map_id
    assert len({tuple(p) for p in spawns}) == len(spawns), map_id
    for spawn in spawns:
        assert len(spawn) == 3 and all(math.isfinite(float(v)) for v in spawn), (map_id, spawn)
        assert 0 <= spawn[0] <= size[0] and 0 <= spawn[1] <= size[1] and 0 <= spawn[2] <= size[2], (map_id, spawn)
    print(f"PASS {map_id}: {len(spawns)} schematic-relative candidate spawns")
print(f"PASS: {len(EXPECTED)} FFA metadata documents validated")
