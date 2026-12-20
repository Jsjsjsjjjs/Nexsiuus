#!/usr/bin/env python3
"""Contract tests for FFA map metadata and runtime spawn consumption."""
import json
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
manifest = (ROOT / 'maps/manifest.yml').read_text(encoding='utf-8')
source = (ROOT / 'ffa/src/main/java/dev/nexus/ffa/Ffa.java').read_text(encoding='utf-8')
expected = {
    'colosseum': 9, 'ashen_kingdom': 9, 'voidlands': 7, 'neon_district': 9,
    'desert_outpost': 9, 'frostfall': 9, 'netherforge': 9, 'sakura_garden': 9,
}
errors = []
for name, count in expected.items():
    rel = f'metadata/ffa_{name}.json'
    if f'metadata: {rel}' not in manifest:
        errors.append(f'{name}: manifest does not reference metadata')
        continue
    path = ROOT / 'maps' / rel
    try:
        data = json.loads(path.read_text(encoding='utf-8'))
        if data.get('type') != 'ffa' or data.get('size') != [121, 52, 121]:
            errors.append(f'{name}: invalid FFA type or dimensions')
        points = data.get('spawns')
        if not isinstance(points, list) or len(points) != count:
            errors.append(f'{name}: expected {count} spawn points')
            continue
        for index, point in enumerate(points):
            if not isinstance(point, list) or len(point) != 5 or not all(isinstance(v, (int, float)) for v in point):
                errors.append(f'{name}: malformed spawn {index}')
                continue
            if not (0 <= point[0] <= 121 and 0 <= point[1] <= 52 and 0 <= point[2] <= 121):
                errors.append(f'{name}: spawn {index} outside schematic bounds')
        if data.get('operator-review-required') is not True:
            errors.append(f'{name}: provisional coordinate warning missing')
    except Exception as exc:
        errors.append(f'{name}: {exc}')
for token in ('metadataSpawns(selected)', 'runtime-registry', 'paste-origin', 'point[0] + dx', 'schematic-relative'):
    if token not in source:
        errors.append(f'FFA runtime metadata integration marker missing: {token}')
if errors:
    print('\n'.join('FAIL: ' + item for item in errors))
    sys.exit(1)
print(f'PASS: {sum(expected.values())} FFA metadata spawn points across {len(expected)} maps; runtime registry fallback is wired.')
