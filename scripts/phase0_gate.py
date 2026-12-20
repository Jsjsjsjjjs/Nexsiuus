#!/usr/bin/env python3
"""Phase 0 reproducible gate: environment, structural audit, and Maven verification.

This script never treats a missing Maven executable as a successful build.
It writes a machine-readable report and returns non-zero while required gates are open.
"""
from __future__ import annotations
import json, os, platform, shutil, subprocess, sys
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
REPORT = ROOT / 'docs' / 'phase0-gate-report.json'
checks = []
def add(name: str, status: str, detail: str):
    checks.append({'name': name, 'status': status, 'detail': detail})

def run(cmd: list[str], timeout: int = 900):
    try:
        p = subprocess.run(cmd, cwd=ROOT, text=True, stdout=subprocess.PIPE,
                           stderr=subprocess.STDOUT, timeout=timeout)
        return p.returncode, p.stdout[-16000:]
    except subprocess.TimeoutExpired as e:
        out = e.stdout or ''
        if isinstance(out, bytes): out = out.decode(errors='replace')
        return 124, out[-16000:] + '\nTIMEOUT'

java = shutil.which('java')
mvn = shutil.which('mvn') or shutil.which('mvn.cmd')
add('Java executable', 'PASS' if java else 'BLOCK', java or 'Java not found')
if java:
    rc, out = run([java, '-version'], 20)
    add('Java runtime', 'PASS' if rc == 0 and '21.' in out else 'BLOCK', out.strip() or f'exit={rc}')
add('Maven executable', 'PASS' if mvn else 'BLOCK', mvn or 'Maven 3.9+ is required; no mvn executable found')
if mvn:
    rc, out = run([mvn, '-version'], 30)
    add('Maven version', 'PASS' if rc == 0 and ('3.9.' in out or '3.9' in out or '4.' in out) else 'BLOCK', out.strip())
    rc, out = run([mvn, '-B', '-ntp', 'clean', 'verify'], 1200)
    add('Maven reactor clean verify', 'PASS' if rc == 0 else 'BLOCK', f'exit={rc}\n{out}')
else:
    add('Maven reactor clean verify', 'BLOCK', 'Not run: Maven executable unavailable; no build success is inferred')

# Validate reactor model and parent coordinates without resolving external artifacts.
try:
    import xml.etree.ElementTree as ET
    ns = {'m':'http://maven.apache.org/POM/4.0.0'}
    root = ET.parse(ROOT/'pom.xml').getroot()
    coords = tuple((root.findtext(f'm:{k}', namespaces=ns) or '').strip() for k in ('groupId','artifactId','version'))
    modules = [x.text.strip() for x in root.findall('m:modules/m:module', ns)]
    add('Reactor module inventory', 'PASS' if len(modules)==9 and len(set(modules))==9 else 'BLOCK', ', '.join(modules))
    parent_errors=[]
    for mod in modules:
        p=ET.parse(ROOT/mod/'pom.xml').getroot()
        par=p.find('m:parent',ns)
        got=tuple((par.findtext(f'm:{k}',namespaces=ns) or '').strip() for k in ('groupId','artifactId','version')) if par is not None else ()
        if got != coords: parent_errors.append(f'{mod}: parent={got}, expected={coords}')
    add('All modules inherit root parent', 'PASS' if not parent_errors else 'BLOCK', '; '.join(parent_errors) or 'All nine modules reference dev.nexus:nexus-network:2.0.0')
except Exception as e:
    add('Reactor model inspection', 'BLOCK', repr(e))

# Execute the existing deterministic structural audit and retain its actual output.
rc, out = run([sys.executable, str(ROOT/'scripts'/'validate_phase0.py')], 60)
add('Phase 0 structural audit', 'PASS' if rc == 0 else 'BLOCK', out.strip())

required = all(c['status']=='PASS' for c in checks)
report = {
    'schema_version': 1,
    'generated_at_utc': datetime.now(timezone.utc).isoformat(),
    'project': 'NEXUS', 'phase': 0,
    'host': {'platform': platform.platform(), 'python': platform.python_version()},
    'checks': checks,
    'summary': {'passed': sum(c['status']=='PASS' for c in checks),
                'blocked': sum(c['status']=='BLOCK' for c in checks),
                'phase0_exit_gate': 'PASS' if required else 'PARTIAL'},
    'limitations': [
        'A structural audit is not live Paper/BungeeCord regression testing.',
        'External dependency resolution must succeed on a network-enabled build host.',
        'A passing Maven build does not replace in-game map import and proxy transfer tests.'
    ]
}
REPORT.write_text(json.dumps(report, indent=2)+'\n', encoding='utf-8')
print(json.dumps(report['summary'], indent=2))
print(f'Report: {REPORT.relative_to(ROOT)}')
sys.exit(0 if required else 2)
