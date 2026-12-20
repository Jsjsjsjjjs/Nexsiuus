#!/usr/bin/env python3
"""Validate NEXUS map manifest, source files and metadata without changing anything."""
import argparse, json, re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ROOT / 'manifest.yml'

# Tiny dependency-free YAML subset parser for this deliberately simple manifest.
def parse_manifest(text):
    maps, current = [], None
    for raw in text.splitlines():
        line = raw.strip()
        if not line or line.startswith('#') or line == 'maps:': continue
        if line.startswith('- id:'):
            if current: maps.append(current)
            current = {'id': line.split(':',1)[1].strip()}
        elif current and ':' in line:
            k,v = line.split(':',1); v=v.strip()
            if v.lower() in ('true','false'): val = v.lower() == 'true'
            else: val = v.strip('"\'')
            current[k.strip()] = val
    if current: maps.append(current)
    return maps

def main():
    ap=argparse.ArgumentParser(); ap.add_argument('--manifest', type=Path, default=MANIFEST); args=ap.parse_args()
    errors=[]; warnings=[]
    try: entries=parse_manifest(args.manifest.read_text(encoding='utf-8'))
    except Exception as e: print(f'ERROR: cannot read manifest: {e}'); return 2
    seen=set(); worlds=set()
    for m in entries:
        mid=m.get('id','')
        if not re.fullmatch(r'[a-z0-9_]+',mid): errors.append(f'{mid}: invalid stable id')
        if mid in seen: errors.append(f'{mid}: duplicate id')
        seen.add(mid)
        world=m.get('world','')
        if world in worlds: errors.append(f'{mid}: duplicate world name {world}')
        worlds.add(world)
        for field in ('display-name','category','schematic','backend','world'):
            if not m.get(field): errors.append(f'{mid}: missing {field}')
        schem=ROOT/m.get('schematic','')
        if not schem.is_file(): errors.append(f'{mid}: missing schematic {schem.relative_to(ROOT)}')
        meta=m.get('metadata')
        if meta:
            path=ROOT/meta
            if not path.is_file(): errors.append(f'{mid}: missing metadata {meta}')
            else:
                try:
                    data=json.loads(path.read_text(encoding='utf-8'))
                    size=data.get('size')
                    if not isinstance(size,list) or len(size)!=3 or not all(isinstance(x,(int,float)) and x>0 for x in size): errors.append(f'{mid}: invalid metadata size')
                    # Validate known coordinate arrays against metadata size; coordinates are schematic-relative.
                    def check_point(pt,label):
                        if not isinstance(pt,list) or len(pt)<3: errors.append(f'{mid}: malformed {label} coordinate'); return
                        for axis,limit,name in zip(pt[:3],size or [0,0,0],('x','y','z')):
                            if not isinstance(axis,(int,float)) or axis < -1 or axis > limit+1: errors.append(f'{mid}: {label} {name}={axis} outside declared bounds 0..{limit}')
                    for key in ('spawns','checkpoints','diamond','emerald'):
                        for i,pt in enumerate(data.get(key,[]) or []): check_point(pt,f'{key}[{i}]')
                    for key in ('start','finish','waiting'):
                        if key in data: check_point(data[key],key)
                    for i,team in enumerate(data.get('teams',[]) or []):
                        for key in ('spawn','bed','gen','shop'):
                            if key in team: check_point(team[key],f'teams[{i}].{key}')
                except Exception as e: errors.append(f'{mid}: invalid metadata JSON: {e}')
        elif m.get('category') != 'ffa': warnings.append(f'{mid}: no metadata; importer must derive/require operator-supplied spawn data')
    # Ensure FFA runtime map rotation references exactly the manifest's FFA world names.
    ffa_config = ROOT.parent / 'ffa' / 'src' / 'main' / 'resources' / 'config.yml'
    if ffa_config.is_file():
        configured = []
        in_maps = False
        for raw in ffa_config.read_text(encoding='utf-8').splitlines():
            if raw.strip() == 'maps:': in_maps = True; continue
            if in_maps and raw.startswith('  - '): configured.append(raw.strip()[2:].strip())
            elif in_maps and raw.strip() and not raw.startswith('  '): in_maps = False
        expected = [m.get('world') for m in entries if m.get('category') == 'ffa']
        if set(configured) != set(expected):
            errors.append(f'FFA config map list differs from manifest (configured={len(configured)}, manifest={len(expected)})')
        if len(configured) != len(set(configured)):
            errors.append('FFA config contains duplicate world names')
    if len(entries)!=15: warnings.append(f'Expected 15 maps from supplied project; found {len(entries)}')
    print(f'Maps: {len(entries)} | unique IDs: {len(seen)} | unique worlds: {len(worlds)}')
    for w in warnings: print('WARN:',w)
    for e in errors: print('ERROR:',e)
    print('RESULT:', 'PASS' if not errors else 'FAIL')
    return 0 if not errors else 1
if __name__=='__main__': sys.exit(main())
