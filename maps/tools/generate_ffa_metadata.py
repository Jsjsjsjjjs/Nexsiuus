#!/usr/bin/env python3
"""Generate schematic-relative FFA spawn metadata from build_ffa_maps.py geometry.

The spawn rings are chosen from the authored floor/platform dimensions in that
builder. They are initial placement candidates, not a substitute for in-game
spawn-safety and balance review.
"""
from __future__ import annotations
import json
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CENTER = 60.0
RADIUS = 22.0
# y is the player's feet coordinate. The values follow the authored top surface:
# base() floor is y=9; Colosseum's inner floor and Voidlands' central floor are y=10.
MAPS = {
    "ffa_colosseum": {"size": [121, 52, 121], "angles": list(range(0, 360, 45)), "y": [11] * 8,
                      "reason": "inside the authored radius-25 sandstone platform at y=10"},
    "ffa_ashen_kingdom": {"size": [121, 52, 121], "angles": list(range(0, 360, 45)), "y": [10] * 8,
                          "reason": "on the base floor outside the central keep footprint"},
    "ffa_voidlands": {"size": [121, 58, 121], "angles": list(range(0, 360, 45)), "y": [10] * 8,
                       "reason": "inside the authored radius-27 central island floor at y=9"},
    "ffa_neon_district": {"size": [121, 52, 121], "angles": list(range(0, 360, 45)), "y": [11, 10, 11, 10, 11, 10, 11, 10],
                           "reason": "on the base floor or raised crosswalk surface, avoiding building footprints"},
    "ffa_desert_outpost": {"size": [121, 52, 121], "angles": list(range(0, 360, 45)), "y": [10] * 8,
                           "reason": "on the base floor between the central courtyard and outer oasis structures"},
    "ffa_frostfall": {"size": [121, 52, 121], "angles": list(range(0, 360, 45)), "y": [10] * 8,
                      "reason": "on the base floor just outside the central radius-20 snow platform"},
    "ffa_netherforge": {"size": [121, 52, 121], "angles": [22.5 + 45 * i for i in range(8)], "y": [10] * 8,
                        "reason": "on the base floor between the radius-18/34 rings and offset from the eight radial bridges"},
    "ffa_sakura_garden": {"size": [121, 52, 121], "angles": [45 + 90 * i for i in range(4)] + [22.5 + 90 * i for i in range(4)], "y": [10] * 8,
                          "reason": "on the base floor, offset from cardinal paths and garden structures"},
}


def build_spawns(angles: list[float], heights: list[int]) -> list[list[float]]:
    result = []
    for angle, y in zip(angles, heights, strict=True):
        radians = math.radians(angle)
        x = round(CENTER + RADIUS * math.cos(radians), 1) + 0.5
        z = round(CENTER + RADIUS * math.sin(radians), 1) + 0.5
        result.append([x, float(y), z])
    return result


def main() -> None:
    for map_id, spec in MAPS.items():
        document = {
            "schema-version": 1,
            "map-id": map_id,
            "size": spec["size"],
            "spawns": build_spawns(spec["angles"], spec["y"]),
            "coordinate-space": "schematic-relative",
            "spawn-source": "maps/tools/build_ffa_maps.py authored geometry",
            "operator-verification-required": True,
            "spawn-placement-note": spec["reason"],
        }
        output = ROOT / "metadata" / f"{map_id}.json"
        output.write_text(json.dumps(document, indent=2) + "\n", encoding="utf-8")
        print(f"Wrote {output.relative_to(ROOT.parent)} ({len(document['spawns'])} candidate spawns)")


if __name__ == "__main__":
    main()
