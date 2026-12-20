#!/usr/bin/env python3
"""Validate metadata spawn coordinates and importer integration without a live Paper server."""
from __future__ import annotations
import json
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
manifest_path = ROOT / 'maps' / 'manifest.yml'
source_path = ROOT / 'map-importer/src/main/java/dev/nexus/maps/NexusMapImporter.java'

try:
    import yaml  # type: ignore
except Exception as exc:
    print(f'BLOCKED: PyYAML unavailable: {exc}')
    sys.exit(2)

manifest = yaml.safe_load(manifest_path.read_text(encoding='utf-8'))
source = source_path.read_text(encoding='utf-8')
checked = 0
missing = []
errors = []
for entry in manifest.get('maps', []):
    rel = entry.get('metadata')
    if not rel:
        missing.append(entry['id'])
        continue
    path = (ROOT / 'maps' / rel).resolve()
    if ROOT.joinpath('maps').resolve() not in path.parents or not path.is_file():
        errors.append(f"{entry['id']}: metadata path missing/unsafe: {rel}")
        continue
    try:
        data = json.loads(path.read_text(encoding='utf-8'))
    except Exception as exc:
        errors.append(f"{entry['id']}: invalid JSON: {exc}")
        continue
    candidate = data.get('waiting', data.get('start'))
    if candidate is None and data.get('spawns'):
        candidate = data['spawns'][0]
    if candidate is not None:
        if not isinstance(candidate, list) or len(candidate) < 3:
            errors.append(f"{entry['id']}: spawn must be [x,y,z,(yaw,pitch)]")
            continue
        if not all(isinstance(v, (int, float)) and not isinstance(v, bool) for v in candidate[:3]):
            errors.append(f"{entry['id']}: spawn coordinates must be numeric")
            continue
        checked += 1
    else:
        print(f"WARN: {entry['id']}: metadata has no supported waiting/start/spawns field")

required = [
    'readMetadataSpawn(entry)',
    'getConfig().getInt("paste-origin.x", 0)',
    'getConfig().getInt("paste-origin.y", 64)',
    'getConfig().getInt("paste-origin.z", 0)',
    'createdWorld.setSpawnLocation(new org.bukkit.Location',
    'Float.isFinite(yaw)',
]
for token in required:
    if token not in source:
        errors.append(f'Importer integration missing expected source marker: {token}')

print(f'PASS: {checked} metadata-backed maps have valid supported spawn coordinates.')
print(f'INFO: {len(missing)} manifest maps have no metadata; coordinates were not invented.')
if errors:
    for error in errors:
        print(f'FAIL: {error}')
    sys.exit(1)
print('PASS: importer metadata parsing, paste-origin translation, and world-spawn integration markers present.')
