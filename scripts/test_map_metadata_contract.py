#!/usr/bin/env python3
"""Validate every manifest-backed map metadata document and importer publication contract."""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
manifest = (ROOT / "maps/manifest.yml").read_text(encoding="utf-8")
assert "schema-version: 1" in manifest

# The source manifest is deliberately simple YAML; parse its entries without requiring PyYAML.
import re
entries = []
for block in re.split(r"\n\s*- id: ", manifest)[1:]:
    first, *rest = block.splitlines()
    row = {"id": first.strip()}
    for line in rest:
        match = re.match(r"\s+([a-zA-Z0-9_-]+):\s*(.*?)\s*$", line)
        if match:
            row[match.group(1)] = match.group(2).strip().strip("'\"")
    entries.append(row)

assert len(entries) == 15, f"expected 15 maps, found {len(entries)}"
for entry in entries:
    schematic = ROOT / "maps" / entry["schematic"]
    assert schematic.is_file(), f"missing schematic for {entry['id']}"
    metadata_path = entry.get("metadata", "")
    if metadata_path:
        metadata_file = ROOT / "maps" / metadata_path
        assert metadata_file.is_file(), f"missing metadata for {entry['id']}"
        metadata = json.loads(metadata_file.read_text(encoding="utf-8"))
        size = metadata.get("size")
        if size is not None:
            assert len(size) >= 3 and all(isinstance(v, (int, float)) and v > 0 for v in size[:3]), entry["id"]
        def check_coord(label, value):
            assert isinstance(value, list) and 3 <= len(value) <= 5, f"{entry['id']} {label} malformed"
            assert all(isinstance(v, (int, float)) for v in value), f"{entry['id']} {label} nonnumeric"
            if size:
                assert all(0 <= value[i] <= size[i] for i in range(3)), f"{entry['id']} {label} outside dimensions"
        for label in ("waiting", "start"):
            if label in metadata:
                check_coord(label, metadata[label])
        for i, spawn in enumerate(metadata.get("spawns", [])):
            check_coord(f"spawns[{i}]", spawn)
        teams = metadata.get("teams", [])
        if teams:
            names = set()
            assert len(teams) >= 2
            for i, team in enumerate(teams):
                name = team.get("name", "").lower()
                assert re.fullmatch(r"[a-z0-9_]{1,48}", name) and name not in names
                names.add(name)
                for required in ("spawn", "bed", "gen"):
                    assert required in team, f"{entry['id']} team {name} missing {required}"
                for key in ("spawn", "bed", "gen", "shop"):
                    if key in team:
                        check_coord(f"teams[{i}].{key}", team[key])

java = (ROOT / "map-importer/src/main/java/dev/nexus/maps/NexusMapImporter.java").read_text(encoding="utf-8")
for token in ("schema-version", "validateMetadataDocument", 'row.put("metadata", metadata)', 'row.put("metadata-valid", true)', 'teams[" + i + "].'):
    assert token in java, f"importer missing metadata contract hook: {token}"
print(f"PASS manifest schema and all {len(entries)} map source assets")
print("PASS metadata dimensions, spawns, BedWars teams, and runtime-registry publication contract")
