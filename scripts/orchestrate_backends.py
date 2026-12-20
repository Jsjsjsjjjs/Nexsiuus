#!/usr/bin/env python3
"""Coordinate registered NEXUS Paper backends on one Linux host.

This is a thin, auditable batch controller around manage_backend.py. It does
not allocate players or mutate a running proxy configuration.
"""
from __future__ import annotations
import argparse
import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MANAGER = ROOT / 'scripts' / 'manage_backend.py'
DEFAULT_REGISTRY = ROOT / 'runtime' / 'backends.json'


def read_registry(path: Path) -> dict:
    try:
        data = json.loads(path.read_text(encoding='utf-8'))
    except FileNotFoundError:
        raise SystemExit(f'ERROR: registry does not exist: {path}')
    except (OSError, json.JSONDecodeError) as exc:
        raise SystemExit(f'ERROR: cannot read registry {path}: {exc}')
    if not isinstance(data, dict) or not isinstance(data.get('backends'), dict):
        raise SystemExit('ERROR: registry must contain a backends object.')
    for name, item in data['backends'].items():
        if not isinstance(name, str) or not isinstance(item, dict):
            raise SystemExit('ERROR: malformed backend entry in registry.')
    return data


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--registry', type=Path, default=DEFAULT_REGISTRY)
    parser.add_argument('--dry-run', action='store_true', help='Print actions without changing processes.')
    parser.add_argument('--names', help='Comma-separated backend names, e.g. bedwars-1,spleef-1.')
    sub = parser.add_subparsers(dest='action', required=True)
    sub.add_parser('start-all', help='Start selected backends in name order.')
    sub.add_parser('stop-all', help='Stop selected backends in reverse name order.')
    sub.add_parser('status', help='Report process and TCP status for selected backends.')
    args = parser.parse_args()
    registry = args.registry.expanduser().resolve()
    data = read_registry(registry)
    available = data['backends']
    names = sorted([part.strip() for part in args.names.split(',') if part.strip()] if args.names is not None else available)
    unknown = sorted(set(names) - set(available))
    if unknown:
        raise SystemExit('ERROR: unknown backend(s): ' + ', '.join(unknown))
    if not names:
        print('No registered backends selected.')
        return 0
    if args.action == 'stop-all':
        names.reverse()

    failures = 0
    for name in names:
        if args.action == 'status':
            action = 'status'
        else:
            action = 'start' if args.action == 'start-all' else 'stop'
        command = [sys.executable, str(MANAGER), '--registry', str(registry), action, name]
        print(('$ ' + ' '.join(command)) if args.dry_run else f'[{name}] {action}...')
        if args.dry_run:
            continue
        result = subprocess.run(command, cwd=ROOT, check=False)
        if result.returncode:
            failures += 1
            print(f'WARNING: {name} returned exit code {result.returncode}.', file=sys.stderr)
    if failures:
        print(f'Completed with {failures} backend action(s) failing.', file=sys.stderr)
        return 1
    print('Dry run complete.' if args.dry_run else 'Backend batch operation complete.')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
