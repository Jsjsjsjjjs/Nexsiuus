#!/usr/bin/env python3
"""Validate that the default NEXUS deployment is a one-Paper-server profile."""
from pathlib import Path
import sys
ROOT = Path(__file__).resolve().parents[1]
errors=[]
expected = ['lobby','practice','bedwars','minigames','aim-trainer','ffa','parkour','map-importer']
for module in expected:
    pom=ROOT/module/'pom.xml'
    descriptor=ROOT/module/'src/main/resources/plugin.yml'
    if not pom.is_file(): errors.append(f'missing module POM: {module}')
    if not descriptor.is_file(): errors.append(f'missing Paper plugin descriptor: {module}')
for module in ['practice','bedwars','minigames','ffa','parkour']:
    cfg=ROOT/module/'src/main/resources/config.yml'
    if not cfg.is_file() or 'single-server-mode: true' not in cfg.read_text(encoding='utf-8'):
        errors.append(f'{module} does not default to single-server mode')
config_root=ROOT/'single-server/configs'
for name in ['NexusLobby','NexusPractice','NexusBedwars','NexusMinigames','NexusAim','NexusFFA','NexusParkour','NexusMapImporter']:
    if not (config_root/name/'config.yml').is_file(): errors.append(f'missing staged config: {name}')
pom=(ROOT/'pom.xml').read_text(encoding='utf-8')
if '<module>proxy</module>' in pom.split('<profiles>')[0]: errors.append('proxy is included in the default Maven reactor')
if '<id>multi-server</id>' not in pom: errors.append('optional multi-server profile is missing')
if errors:
    print('Single-server validation: FAIL')
    for e in errors: print(f' - {e}')
    sys.exit(1)
print(f'Single-server validation: PASS ({len(expected)} Paper modules, 8 configs, proxy excluded by default)')
