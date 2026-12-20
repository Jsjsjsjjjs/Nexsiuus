#!/usr/bin/env python3
"""Safely operate a named fleet of NEXUS backends through manage_backend.py.

Selection is explicit by name prefix. Start preflights every selected backend
before changing anything and rolls back newly-started members on a later error.
"""
from __future__ import annotations
import argparse, json, subprocess, sys
from pathlib import Path


def read_registry(path: Path) -> dict:
    try:
        data = json.loads(path.read_text(encoding='utf-8'))
    except (OSError, json.JSONDecodeError) as exc:
        raise ValueError(f'cannot read backend registry: {exc}')
    if not isinstance(data, dict) or not isinstance(data.get('backends'), dict):
        raise ValueError('registry must contain a backends object')
    return data


def select(data: dict, prefix: str) -> list[str]:
    return sorted(name for name in data['backends'] if name.startswith(prefix))


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--registry', type=Path, default=Path('runtime/backends.json'))
    p.add_argument('--manager', type=Path, default=Path(__file__).with_name('manage_backend.py'))
    p.add_argument('--prefix', required=True, help='Explicit backend-name prefix, e.g. bedwars-')
    p.add_argument('--dry-run', action='store_true')
    p.add_argument('action', choices=('start', 'stop', 'restart', 'status'))
    a = p.parse_args()
    if not a.prefix or any(c not in 'abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_-' for c in a.prefix):
        p.error('prefix may contain only letters, digits, underscore and hyphen')
    try: data = read_registry(a.registry)
    except ValueError as exc: print(f'ERROR: {exc}', file=sys.stderr); return 2
    names = select(data, a.prefix)
    if not names:
        print(f'No backends match prefix {a.prefix!r}.', file=sys.stderr); return 2
    for name in names:
        item = data['backends'][name]
        if not isinstance(item, dict) or not Path(str(item.get('root', ''))).is_dir() or not Path(str(item.get('jar', ''))).is_file():
            print(f'ERROR: {name} has missing root or Paper JAR; no fleet action taken.', file=sys.stderr); return 2
    print(f'{a.action}: {", ".join(names)}')
    if a.dry_run:
        print('DRY RUN: no backend processes changed.'); return 0
    done: list[str] = []
    sequence = list(reversed(names)) if a.action == 'stop' else names
    for name in sequence:
        result = subprocess.run([sys.executable, str(a.manager), '--registry', str(a.registry), a.action, name], check=False)
        if result.returncode:
            print(f'ERROR: {a.action} failed for {name} (exit {result.returncode}).', file=sys.stderr)
            if a.action == 'start':
                for started in reversed(done):
                    subprocess.run([sys.executable, str(a.manager), '--registry', str(a.registry), 'stop', started], check=False)
                print('Previously started fleet members were asked to stop.', file=sys.stderr)
            return result.returncode
        done.append(name)
    return 0

if __name__ == '__main__': raise SystemExit(main())
