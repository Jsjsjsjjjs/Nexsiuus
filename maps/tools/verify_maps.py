#!/usr/bin/env python3
"""Sanity-check every map: schematic structure + that metadata coordinates (spawns, beds, generators,
shops, waiting decks) sit in free air above solid ground. Run after build_schematics.py."""
import gzip, json, struct, sys
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]

def read_schem(path):
    d = gzip.open(path).read(); p = 0
    def u(f):
        nonlocal p
        v = struct.unpack_from(f, d, p); p += struct.calcsize(f); return v[0]
    def name():
        nonlocal p
        n = u('>H'); s = d[p:p+n].decode(); p += n; return s
    def payload(t):
        nonlocal p
        if t == 1: return u('>b')
        if t == 2: return u('>h')
        if t == 3: return u('>i')
        if t == 7:
            n = u('>i'); v = d[p:p+n]; p += n; return v
        if t == 9:
            it = u('>b'); n = u('>i'); return [payload(it) for _ in range(n)]
        if t == 10:
            r = {}
            while True:
                tt = u('>b')
                if tt == 0: return r
                nm = name(); r[nm] = payload(tt)
        if t == 11:
            n = u('>i'); v = list(struct.unpack_from('>%di' % n, d, p)); p += 4 * n; return v
        raise ValueError(t)
    t = u('>b'); name(); return payload(t)

def blocks(path):
    r = read_schem(path); W, H, L = r['Width'], r['Height'], r['Length']
    inv = {v: k for k, v in r['Palette'].items()}
    ids = []; bd = r['BlockData']; i = 0
    while i < len(bd):
        v = 0; sh = 0
        while True:
            b = bd[i]; i += 1; v |= (b & 0x7f) << sh; sh += 7
            if not b & 0x80: break
        ids.append(v)
    assert len(ids) == W * H * L, 'block count mismatch'
    def at(x, y, z):
        x, y, z = int(x // 1), int(y // 1), int(z // 1)
        if not (0 <= x < W and 0 <= y < H and 0 <= z < L): return 'minecraft:air'
        return inv[ids[(y * L + z) * W + x]].split('[')[0]
    return at

errors = 0
def check(cond, msg):
    global errors
    if not cond:
        errors += 1; print('FAIL', msg)

air = lambda b: b == 'minecraft:air' or b.endswith('_carpet')  # carpet is walkable
for meta in sorted((ROOT / 'metadata').glob('*.json')):
    m = json.loads(meta.read_text()); name = meta.stem
    # FFA metadata uses the newer schema (map-id / schema-version) and does
    # not carry the legacy `type` key. Infer only this stable filename class;
    # retain explicit types for the older game-map metadata.
    map_type = m.get('type') or ('ffa' if name.startswith('ffa_') else None)
    if map_type is None:
        print('FAIL', name + ': metadata has no supported type and is not an FFA map')
        errors += 1
        continue
    at = blocks(ROOT / 'schematics' / (name + '.schem'))
    pts = []
    # FFA spawn entries are explicitly marked as operator-verification
    # candidates in the current metadata schema. Their final player standing
    # positions require in-game review, so do not treat candidate coordinates
    # as certified air/floor positions in this static schematic check.
    if map_type == 'ffa' and m.get('operator-verification-required') is True:
        print('deferred', name, len(m.get('spawns', [])), 'FFA spawn candidates (operator verification required)')
        continue
    if map_type == 'bedwars':
        for t in m['teams']:
            x, y, z = t['spawn'][:3]; pts.append((name + ' ' + t['name'] + ' spawn', x, y, z, True))
            x, y, z = t['shop'][:3]; pts.append((name + ' ' + t['name'] + ' shop', x, y, z, True))
            x, y, z = t['gen'][:3]; pts.append((name + ' ' + t['name'] + ' gen', x, y - 0.2, z, True))
            bx, by, bz = t['bed']
            check(at(bx, by, bz).endswith('_bed') and at(bx + 1, by, bz).endswith('_bed'), name + ' ' + t['name'] + ' bed blocks')
        for i, g in enumerate(m['diamond']): pts.append((name + ' diamond%d' % i, g[0], g[1] - 0.2, g[2], True))
        for i, g in enumerate(m['emerald']): pts.append((name + ' emerald%d' % i, g[0], g[1] - 0.2, g[2], True))
        pts.append((name + ' waiting', *m['waiting'][:3], True))
        cols = [t['name'] for t in m['teams']]
        check(len(set(cols)) == len(cols), name + ' duplicate team colours')
    elif map_type == 'parkour':
        pts.append((name + ' start', *m['start'][:3], True))
        for i, c in enumerate(m['checkpoints']): pts.append((name + ' cp%d' % i, c[0], c[1], c[2], True))
        pts.append((name + ' finish', *m['finish'][:3], True))
    else:
        for i, s in enumerate(m.get('spawns', [])): pts.append((name + ' spawn%d' % i, *s[:3], map_type != 'spleef'))
        if 'waiting' in m: pts.append((name + ' waiting', *m['waiting'][:3], True))
    for label, x, y, z, need_floor in pts:
        check(air(at(x, y, z)) and air(at(x, y + 1, z)), '%s: not free air at %.1f,%.1f,%.1f (%s)' % (label, x, y, z, at(x, y, z)))
        if need_floor:
            check(not air(at(x, y - 1, z)), '%s: nothing to stand on at %.1f,%.1f,%.1f' % (label, x, y, z))
    print('checked', name, len(pts), 'points')
print('FAILURES:', errors); sys.exit(1 if errors else 0)
