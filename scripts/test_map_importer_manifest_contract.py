#!/usr/bin/env python3
"""Regression checks for the Java map-importer manifest contract."""
from pathlib import Path
import re
import yaml

ROOT = Path(__file__).resolve().parents[1]
SOURCE = (ROOT / 'map-importer/src/main/java/dev/nexus/maps/NexusMapImporter.java').read_text(encoding='utf-8')
MANIFEST = yaml.safe_load((ROOT / 'maps/manifest.yml').read_text(encoding='utf-8'))

maps = MANIFEST.get('maps', [])
assert len(maps) == 15, f'expected 15 manifest entries, got {len(maps)}'
assert 'raw.get("game")' in SOURCE and 'raw.get("queue")' in SOURCE, 'manifest attributes must be read from the raw map row'
assert 'section.getString("game"' not in SOURCE and 'section.getString("queue"' not in SOURCE, 'undefined ConfigurationSection regression'
assert 'Set.of("practice", "bedwars", "parkour", "minigames", "ffa")' in SOURCE
assert 'Set.of("spleef", "tntrun")' in SOURCE
assert 'Set.of("solo", "doubles", "quads")' in SOURCE
assert 'worldFolder.isDirectory() && new File(worldFolder, "level.dat").isFile()' in SOURCE, 'ledger match must require a valid world level.dat'

ids, worlds = set(), set()
for row in maps:
    assert row['id'] not in ids, f'duplicate map id: {row["id"]}'
    assert row['world'] not in worlds, f'duplicate world: {row["world"]}'
    ids.add(row['id']); worlds.add(row['world'])
    schematic = ROOT / 'maps' / row['schematic']
    assert schematic.is_file(), f'missing schematic: {schematic}'
    if row.get('metadata'):
        assert (ROOT / 'maps' / row['metadata']).is_file(), f'missing metadata: {row["metadata"]}'
    if row['category'] == 'bedwars':
        assert row.get('queue') in {'solo', 'doubles', 'quads'}
    if row['category'] == 'minigames':
        assert row.get('game') in {'spleef', 'tntrun'}

print(f'PASS: {len(maps)} manifest rows, unique IDs/worlds, all assets present, importer parser contract valid')
