#!/usr/bin/env python3
"""Reproducible Phase 0 structural audit; does not claim Java compilation or live tests."""
from pathlib import Path
import re, sys, xml.etree.ElementTree as ET
ROOT=Path(__file__).resolve().parents[1]
NS={'m':'http://maven.apache.org/POM/4.0.0'}
checks=[]
def check(name, ok, detail): checks.append((name,bool(ok),detail))
root=ET.parse(ROOT/'pom.xml').getroot()
modules=[x.text.strip() for x in root.findall('m:modules/m:module',NS)]
check('default single-server reactor modules',len(modules)==8 and 'proxy' not in modules and all((ROOT/m/'pom.xml').is_file() for m in modules),f'{len(modules)} Paper modules; proxy excluded from default reactor')
props=root.find('m:properties',NS)
release=props.find('m:maven.compiler.release',NS).text
check('Java release pin',release=='21',f'maven.compiler.release={release}')
compiler=root.find('.//m:plugin[m:artifactId="maven-compiler-plugin"]',NS)
check('modern compiler plugin explicitly pinned',compiler is not None and compiler.find('m:version',NS) is not None and compiler.find('m:version',NS).text=='3.13.0', 'maven-compiler-plugin 3.13.0 configured for Java 21')
for mod in modules:
    p=ROOT/mod/'pom.xml'
    try: ET.parse(p); ok=True; detail='valid XML'
    except ET.ParseError as e: ok=False; detail=str(e)
    check(f'{mod} POM',ok,detail)
    desc=ROOT/mod/'src/main/resources'/('bungee.yml' if mod=='proxy' else 'plugin.yml')
    if not desc.is_file():
        check(f'{mod} descriptor',False,f'missing {desc.relative_to(ROOT)}'); continue
    body=desc.read_text(encoding='utf-8')
    main=re.search(r'^main:\s*([\w.$]+)\s*$',body,re.M)
    if main:
        cls=ROOT/mod/'src/main/java'/Path(*main.group(1).split('.')).with_suffix('.java')
        check(f'{mod} entrypoint',cls.is_file(),f'{main.group(1)} -> {"present" if cls.is_file() else "MISSING"}')
    else: check(f'{mod} descriptor main',False,'main class declaration not found')
# Keep the old proxy source available only through the explicit optional profile.
proxy=(ROOT/'proxy/pom.xml').read_text(encoding='utf-8')
profiles=root.findall('m:profiles/m:profile',NS)
profile_ids=[x.find('m:id',NS).text for x in profiles if x.find('m:id',NS) is not None]
check('optional legacy proxy profile','multi-server' in profile_ids and 'bungeecord-api' in proxy and 'velocity' not in proxy.lower(),'BungeeCord proxy is opt-in; default build is single-server')
for module in ('practice','bedwars','minigames','ffa','parkour'):
    cfg=(ROOT/module/'src/main/resources/config.yml').read_text(encoding='utf-8')
    check(f'{module} single-server default','single-server-mode: true' in cfg,'single-server mode enabled by default')
# Detect accidentally committed common secret values without echoing them.
secret_hits=[]
for p in [ROOT/'.env.example',ROOT/'website/.env.example',ROOT/'database/schema.sql']:
    if p.exists():
        t=p.read_text(encoding='utf-8',errors='ignore').lower()
        if re.search(r'(password|secret)\s*=\s*[^\s#]{8,}',t) and not re.search(r'(change[-_ ]?this|change-me|must-match|replace-with)',t): secret_hits.append(str(p.relative_to(ROOT)))
check('example/config secret hygiene',not secret_hits, 'possible literal secret in '+', '.join(secret_hits) if secret_hits else 'no obvious literal secret assignment found')
for name,ok,detail in checks: print(f'{"PASS" if ok else "BLOCK"} {name}: {detail}')
print(f'\nPhase 0 structural audit: {sum(x[1] for x in checks)}/{len(checks)} passed.')
print('This audit is not a Maven build, dependency-resolution test, or live server test.')
sys.exit(0 if all(x[1] for x in checks) else 1)
