#!/usr/bin/env python3
"""Validate NEXUS backend registry before proxy rendering or process control."""
from __future__ import annotations
import argparse, ipaddress, json, re, sys
from pathlib import Path

NAME = re.compile(r'^[A-Za-z0-9_-]{1,48}$')

def validate(path: Path) -> list[str]:
    errors: list[str] = []
    try:
        data = json.loads(path.read_text(encoding='utf-8'))
    except (OSError, json.JSONDecodeError) as exc:
        return [f'cannot read registry: {exc}']
    if not isinstance(data, dict) or not isinstance(data.get('backends'), dict):
        return ['registry must contain a backends object']
    ports: dict[tuple[str, int], str] = {}
    for name, item in data['backends'].items():
        if not isinstance(name, str) or not NAME.fullmatch(name):
            errors.append(f'invalid backend name: {name!r}'); continue
        if not isinstance(item, dict):
            errors.append(f'{name}: entry must be an object'); continue
        bind, port = item.get('bind'), item.get('port')
        try:
            ipaddress.ip_address(bind)
        except (ValueError, TypeError):
            errors.append(f'{name}: bind must be an IP address')
        if isinstance(port, bool) or not isinstance(port, int) or not 1024 <= port <= 65535:
            errors.append(f'{name}: port must be an integer from 1024 to 65535')
        else:
            key = (str(bind), port)
            if key in ports: errors.append(f'{name}: duplicate bind/port with {ports[key]}')
            ports[key] = name
        for field in ('root', 'jar', 'java'):
            if not isinstance(item.get(field), str) or not item[field].strip():
                errors.append(f'{name}: missing/invalid {field}')
    return errors

def main() -> int:
    p=argparse.ArgumentParser(description=__doc__); p.add_argument('--registry',type=Path,default=Path('runtime/backends.json')); a=p.parse_args()
    errors=validate(a.registry)
    if errors:
        for error in errors: print('ERROR:',error,file=sys.stderr)
        return 1
    print(f'Backend registry valid: {a.registry}'); return 0
if __name__=='__main__': raise SystemExit(main())
