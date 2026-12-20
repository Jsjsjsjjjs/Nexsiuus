#!/usr/bin/env python3
"""Small, local process manager for provisioned NEXUS Paper backends.

This is intentionally single-host and file-backed. It does not modify a live
BungeeCord configuration or claim distributed orchestration.
"""
from __future__ import annotations
import argparse
import json
import os
import signal
import socket
import subprocess
import sys
import time
from pathlib import Path

DEFAULT_REGISTRY = Path('runtime/backends.json')


def load(path: Path) -> dict:
    if not path.exists():
        return {'backends': {}}
    try:
        data = json.loads(path.read_text(encoding='utf-8'))
        if not isinstance(data, dict) or not isinstance(data.get('backends'), dict):
            raise ValueError('expected object with backends mapping')
        return data
    except (OSError, json.JSONDecodeError, ValueError) as exc:
        raise SystemExit(f'ERROR: cannot read registry {path}: {exc}')


def save(path: Path, data: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(path.suffix + '.tmp')
    tmp.write_text(json.dumps(data, indent=2, sort_keys=True) + '\n', encoding='utf-8')
    os.replace(tmp, path)


def backend(data: dict, name: str) -> dict:
    item = data['backends'].get(name)
    if item is None:
        raise SystemExit(f'ERROR: unknown backend {name!r}; register it first.')
    return item


def port_open(host: str, port: int, timeout: float = 0.5) -> bool:
    try:
        with socket.create_connection((host, port), timeout=timeout):
            return True
    except OSError:
        return False


def write_server_properties(root: Path, port: int, bind: str) -> None:
    path = root / 'server.properties'
    values = {}
    if path.exists():
        for line in path.read_text(encoding='utf-8', errors='replace').splitlines():
            if line.strip() and not line.lstrip().startswith('#') and '=' in line:
                k, v = line.split('=', 1); values[k.strip()] = v.strip()
    values['server-port'] = str(port)
    values['server-ip'] = bind
    path.write_text('\n'.join(f'{k}={v}' for k, v in values.items()) + '\n', encoding='utf-8')


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--registry', type=Path, default=DEFAULT_REGISTRY)
    sub = p.add_subparsers(dest='action', required=True)
    r = sub.add_parser('register'); r.add_argument('name'); r.add_argument('--root', type=Path, required=True); r.add_argument('--port', type=int, required=True); r.add_argument('--jar', default='paper.jar'); r.add_argument('--java', default='java'); r.add_argument('--max-players', type=int, default=40); r.add_argument('--bind', default='127.0.0.1')
    for action in ('start', 'stop', 'restart', 'status', 'health', 'unregister'):
        q = sub.add_parser(action); q.add_argument('name')
    p.add_argument('--startup-timeout', type=int, default=90)
    args = p.parse_args(); registry = args.registry.expanduser().resolve(); data = load(registry)

    if args.action == 'register':
        if not args.name.replace('-', '').replace('_', '').isalnum() or len(args.name) > 48: raise SystemExit('ERROR: invalid backend name.')
        if not 1024 <= args.port <= 65535 or not 1 <= args.max_players <= 500: raise SystemExit('ERROR: invalid port or max-player value.')
        root = args.root.expanduser().resolve()
        jar = (root / args.jar).resolve()
        if not root.is_dir() or root not in jar.parents or not jar.is_file(): raise SystemExit('ERROR: root must exist and contain the selected Paper JAR.')
        if any(v.get('port') == args.port and k != args.name for k, v in data['backends'].items()): raise SystemExit('ERROR: port already assigned in registry.')
        if args.name in data['backends']: raise SystemExit('ERROR: backend already registered.')
        data['backends'][args.name] = {'root': str(root), 'jar': str(jar), 'java': args.java, 'port': args.port, 'bind': args.bind, 'max_players': args.max_players, 'pid': None, 'state': 'STOPPED'}
        write_server_properties(root, args.port, args.bind); save(registry, data)
        print(f'Registered {args.name} at {args.bind}:{args.port}.'); return 0

    item = backend(data, args.name); root = Path(item['root']); pidfile = root / '.nexus-backend.pid'; logdir = root / 'logs'; logdir.mkdir(exist_ok=True)
    if args.action == 'unregister':
        if item.get('pid') and Path(f"/proc/{item['pid']}").exists(): raise SystemExit('ERROR: stop backend before unregistering.')
        del data['backends'][args.name]; save(registry, data); print('Unregistered; server files were retained.'); return 0
    if args.action in ('status', 'health'):
        pid = item.get('pid'); alive = bool(pid and Path(f'/proc/{pid}').exists())
        tcp = port_open(item['bind'], item['port'])
        print(f"{args.name}: process={'RUNNING' if alive else 'STOPPED'}, tcp={'OPEN' if tcp else 'CLOSED'}, port={item['port']}")
        return 0 if alive and tcp else 1
    if args.action in ('stop', 'restart'):
        pid = item.get('pid')
        if pid and Path(f'/proc/{pid}').exists():
            # Verify the PID still belongs to the registered Paper command before signalling.
            try: cmdline = Path(f'/proc/{pid}/cmdline').read_bytes().replace(b'\0', b' ').decode(errors='ignore')
            except OSError: cmdline = ''
            if str(item['jar']) not in cmdline: raise SystemExit('ERROR: recorded PID no longer matches this backend; refusing to signal it.')
            os.kill(pid, signal.SIGTERM)
            deadline = time.time() + 30
            while time.time() < deadline and Path(f'/proc/{pid}').exists(): time.sleep(1)
            if Path(f'/proc/{pid}').exists(): os.kill(pid, signal.SIGKILL)
        item['pid'] = None; item['state'] = 'STOPPED'; pidfile.unlink(missing_ok=True); save(registry, data)
        if args.action == 'stop': print(f'Stopped {args.name}.'); return 0
    if args.action in ('start', 'restart'):
        if port_open(item['bind'], item['port']): raise SystemExit(f"ERROR: {item['bind']}:{item['port']} is already accepting connections; refusing duplicate start.")
        log = (logdir / 'nexus-console.log').open('ab', buffering=0)
        proc = subprocess.Popen([item['java'], '-Xms512M', '-Xmx2G', '-jar', item['jar'], 'nogui'], cwd=root, stdin=subprocess.PIPE, stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
        item['pid'] = proc.pid; item['state'] = 'STARTING'; save(registry, data); pidfile.write_text(str(proc.pid), encoding='ascii')
        deadline = time.time() + max(10, args.startup_timeout)
        while time.time() < deadline:
            if proc.poll() is not None: item['pid'] = None; item['state'] = 'STOPPED'; save(registry, data); raise SystemExit(f'ERROR: Paper exited during startup; inspect {logdir / "nexus-console.log"}.')
            if port_open(item['bind'], item['port']): item['state'] = 'RUNNING'; save(registry, data); print(f"{args.name} is accepting TCP connections on {item['bind']}:{item['port']}."); return 0
            time.sleep(2)
        item['state'] = 'STARTING'; save(registry, data)
        print(f'WARNING: process started but port did not become ready in time. Check {logdir / "nexus-console.log"}.', file=sys.stderr); return 2
    return 0

if __name__ == '__main__': raise SystemExit(main())
