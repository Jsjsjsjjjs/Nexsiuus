# Pass 41 — Backend fleet operations

## Implemented

- Added `scripts/backend_fleet.py` to operate a deliberately selected group of
  provisioned Paper backends by an explicit name prefix.
- Added fleet `start`, `stop`, `restart`, and `status` actions delegated to the
  existing single-backend process manager.
- Added a full preflight of every selected backend's root and Paper JAR before
  any process operation begins.
- Fleet start rolls back earlier starts if a later backend fails. Fleet stop
  uses reverse sorted order. Dry-run reports the exact selection without
  changing processes.
- Added four unit tests and CI integration.

## Usage

```bash
python scripts/backend_fleet.py --registry runtime/backends.json --prefix bedwars- --dry-run start
python scripts/backend_fleet.py --registry runtime/backends.json --prefix bedwars- start
python scripts/backend_fleet.py --registry runtime/backends.json --prefix bedwars- status
python scripts/backend_fleet.py --registry runtime/backends.json --prefix bedwars- stop
```

Use an explicit prefix; the tool intentionally does not operate every backend
implicitly. It delegates process lifecycle to `manage_backend.py`, whose
current PID/health implementation is Linux-oriented. It does not configure a
remote Pterodactyl panel or start processes on another host.

## Validation

- Fleet unit tests: 4/4 passed.
- Python bytecode compilation: passed.
- Full Maven build and live Paper/BungeeCord tests: not performed in this environment.
