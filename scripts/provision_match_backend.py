#!/usr/bin/env python3
"""Provision an isolated NEXUS Paper backend from an operator-prepared template.

Copies server/plugin configuration and jars, excludes mutable world/player/log/cache
state, assigns a unique port, and registers the new backend. It never starts it.
"""
from __future__ import annotations
import argparse, json, os, shutil, socket, subprocess, sys, tempfile
from pathlib import Path

EXCLUDED = {'world', 'world_nether', 'world_the_end', 'logs', 'cache', 'crash-reports'}

def safe_name(value: str) -> bool:
    return bool(value) and len(value) <= 48 and all(c.isalnum() or c in '-_' for c in value)

def port_available(host: str, port: int) -> bool:
    try:
        with socket.socket() as s:
            s.bind((host, port))
        return True
    except OSError:
        return False

def main() -> int:
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--template', type=Path, required=True)
    p.add_argument('--name', required=True)
    p.add_argument('--root', type=Path, required=True)
    p.add_argument('--port', type=int, required=True)
    p.add_argument('--registry', type=Path, default=Path('runtime/backends.json'))
    p.add_argument('--bind', default='127.0.0.1')
    p.add_argument('--max-players', type=int, default=40)
    p.add_argument('--java', default='java')
    p.add_argument('--dry-run', action='store_true')
    a = p.parse_args()
    template = a.template.expanduser().resolve(); dest = a.root.expanduser().resolve(); registry = a.registry.expanduser().resolve()
    if not safe_name(a.name): p.error('backend name must use only letters, digits, _ or - (max 48).')
    if not template.is_dir() or not (template / 'paper.jar').is_file(): p.error('template must contain paper.jar.')
    if dest.exists(): p.error(f'destination already exists: {dest}')
    if not 1024 <= a.port <= 65535 or not port_available(a.bind, a.port): p.error('port is invalid or already occupied.')
    if not 1 <= a.max_players <= 500: p.error('max-players must be 1..500.')
    data = {'backends': {}}
    if registry.exists():
        try: data = json.loads(registry.read_text(encoding='utf-8'))
        except (OSError, json.JSONDecodeError) as e: p.error(f'invalid backend registry: {e}')
    if not isinstance(data, dict) or not isinstance(data.get('backends'), dict): p.error('registry must contain a backends object.')
    if a.name in data['backends']: p.error('backend name already registered.')
    if any(v.get('port') == a.port for v in data['backends'].values() if isinstance(v, dict)): p.error('port already assigned in registry.')
    print(f'Provision {a.name}: {template} -> {dest}, {a.bind}:{a.port}')
    if a.dry_run: print('DRY RUN: no files or registry entries changed.'); return 0
    dest.parent.mkdir(parents=True, exist_ok=True)
    try:
        shutil.copytree(template, dest, ignore=shutil.ignore_patterns(*EXCLUDED, '*.pid', '*.tmp'))
        props = dest / 'server.properties'
        values = {}
        if props.exists():
            for line in props.read_text(encoding='utf-8', errors='replace').splitlines():
                if line.strip() and not line.lstrip().startswith('#') and '=' in line:
                    k, v = line.split('=', 1); values[k.strip()] = v.strip()
        values.update({'server-port': str(a.port), 'server-ip': a.bind})
        props.write_text('\n'.join(f'{k}={v}' for k, v in values.items()) + '\n', encoding='utf-8')
        jar = dest / 'paper.jar'
        data['backends'][a.name] = {'root': str(dest), 'jar': str(jar), 'java': a.java, 'port': a.port,
                                    'bind': a.bind, 'max_players': a.max_players, 'pid': None, 'state': 'STOPPED'}
        registry.parent.mkdir(parents=True, exist_ok=True)
        tmp = registry.with_suffix(registry.suffix + '.tmp')
        tmp.write_text(json.dumps(data, indent=2, sort_keys=True) + '\n', encoding='utf-8')
        os.replace(tmp, registry)
    except Exception:
        shutil.rmtree(dest, ignore_errors=True)
        raise
    print(f'Provisioned {a.name}. Review proxy registration and secrets before starting it.')
    return 0

if __name__ == '__main__': raise SystemExit(main())
