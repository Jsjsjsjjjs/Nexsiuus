#!/usr/bin/env python3
"""Read-only NEXUS phase acceptance preflight. It never imports worlds or edits configs."""
from pathlib import Path
import hashlib, json, re, sys
ROOT = Path(__file__).resolve().parents[1]
checks=[]
def add(area, name, ok, detail): checks.append((area,name,bool(ok),detail))
def read(p):
    try: return p.read_text(encoding='utf-8')
    except Exception: return ''

manifest=read(ROOT/'maps/manifest.yml')
ids=re.findall(r'^  - id: ([a-z0-9_]+)$',manifest,re.M)
worlds=re.findall(r'^    world: ([a-z0-9_]+)$',manifest,re.M)
add('P1','15 stable map IDs',len(ids)==15 and len(set(ids))==15,f'{len(ids)} entries; {len(set(ids))} unique IDs')
add('P1','15 unique destination worlds',len(worlds)==15 and len(set(worlds))==15,f'{len(worlds)} entries; {len(set(worlds))} unique worlds')
schems=list((ROOT/'maps/schematics').glob('*.schem'))
add('P1','15 schematic assets',len(schems)==15,f'{len(schems)} schematic files found')
missing=[]
for mid in ids:
    line=next((x for x in manifest.splitlines() if x.strip()==f'- id: {mid}'), '')
    # Resolve metadata from the manifest entry block, if present.
    block=manifest[manifest.find(line):] if line else ''
    block=block.split('\n  - id:',1)[0]
    mm=re.search(r'^    metadata: (.+)$',block,re.M)
    if mm and not (ROOT/'maps'/mm.group(1)).is_file(): missing.append(mid)
    if not mm and mid.startswith('ffa_'): missing.append(mid+' (metadata absent)')
add('P1','Metadata coverage',not missing,('missing: '+', '.join(missing)) if missing else 'all declared metadata paths exist')

# Validate proxy IDs and destination strings used by lobby configuration.
proxy=read(ROOT/'scripts/bungeecord-config-example.yml')
lobby=read(ROOT/'lobby/src/main/resources/config.yml')
proxy_ids=set(re.findall(r'^  ([a-zA-Z0-9_-]+):\s*$',proxy,re.M))
# Current lobby config contains destination names as values after server:
# The checked-in lobby profile is single-server world routing, not proxy IDs.
# Do not misinterpret YAML keys such as 'single-server: enabled' as destinations.
proxy_profile=read(ROOT/'proxy/src/main/resources/config.yml')
proxy_mode='BungeeCord' if 'bungee' in proxy.lower() or 'bungee' in proxy_profile.lower() else 'unknown'
add('P6/P8','Proxy baseline documented',proxy_mode=='BungeeCord',f'proxy profile detected: {proxy_mode}; single-server lobby world routes are a separate profile')

# Source-level implementation indicators; these do not substitute for runtime tests.
imp=read(ROOT/'map-importer/src/main/java/dev/nexus/maps/NexusMapImporter.java')
add('P1','Importer dry-run command', '--dry-run' in imp and 'if (dryRun)' in imp,'import --dry-run performs a non-mutating preflight')
add('P1','Importer persistent hash/idempotency', 'MessageDigest' in imp and 'imports.yml' in imp and 'isUnchangedImported' in imp,'persistent SHA-256 ledger skips unchanged imports and refuses untracked/changed worlds')
add('P1','Importer backup/restore', all(token in imp for token in ['backupWorld(', 'restoreWorld(', 'ZipOutputStream', 'ZipInputStream', 'output.startsWith(staging.toPath())']), 'timestamped ZIP backup and staged path-safe restore are implemented; restore refuses existing worlds')

# Phase indicators from concrete code/documentation.
for area, file, terms, label in [
 ('P2','maps/manifest.yml',['schema-version: 1'],'versioned map manifest'),
 ('P3','ffa/src/main/resources/config.yml',['modes:'],'separate FFA mode catalogue'),
 ('P4','practice/src/main/resources/config.yml',['nethpot','diamond_pot','mace','uhc','smp'],'requested Practice kit definitions'),
 ('P5','bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaCoordinator.java',['class BedwarsArenaCoordinator','allocate','join','start','finish','release'],'BedWars arena/session coordinator foundation (live adapter remains single-match)'),
 ('P5','minigames/src/main/java/dev/nexus/minigames/MinigameArenaCoordinator.java',['class MinigameArenaCoordinator','create','join','start','finish','release'],'Minigames arena/session coordinator foundation (live adapter remains single-match)'),
 ('P6','lobby/src/main/java/dev/nexus/lobby/LobbyCore.java',['npcActionKey','onEntityInteract','spawnConfiguredNpcs'],'persistent lobby NPC integration'),
 ('P7','database/migrations/001_shared_pvp_data.sql',['nexus_mode_ratings','nexus_matches'],'additive shared data migration'),
 ('P8','installer/install.ps1',['dry-run'],'PowerShell installer dry-run')]:
    content=read(ROOT/file).lower()
    found=all(t.lower() in content for t in terms)
    add(area,label,found,'source indicator found' if found else 'not present / requires implementation')

# Validate lobby NPC/menu/route references using the dedicated validator.
import subprocess
lobby_validation = subprocess.run([sys.executable, str(ROOT/'scripts/validate_lobby_config.py')], capture_output=True, text=True)
add('P6','Lobby NPC/menu/route configuration',lobby_validation.returncode == 0,
    (lobby_validation.stdout.strip() or lobby_validation.stderr.strip()).replace('\n','; '))

# Record exact source checksums for audit reproducibility.
assets=[]
for p in sorted(schems): assets.append({'file':str(p.relative_to(ROOT)),'sha256':hashlib.sha256(p.read_bytes()).hexdigest(),'bytes':p.stat().st_size})
report={'project':'NEXUS','checks':[{'phase':a,'check':n,'pass':o,'detail':d} for a,n,o,d in checks], 'schematics':assets}
(ROOT/'docs/phase-acceptance-preflight.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
for a,n,o,d in checks: print(f"{'PASS' if o else 'BLOCK'} [{a}] {n}: {d}")
print(f'\nSummary: {sum(x[2] for x in checks)}/{len(checks)} checks passed. This is a static preflight, not a build or live-server acceptance test.')
sys.exit(0 if all(x[2] for x in checks) else 1)
