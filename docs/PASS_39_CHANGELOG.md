# Pass 39 — isolated match backend provisioning

## Implemented
- Added a safe, repeatable provisioning command for additional Paper backend processes.
- Validates backend names, template JAR, destination nonexistence, bind/port availability, player limit, and registry conflicts.
- Copies an operator-prepared template while excluding mutable world folders, logs, caches, crash reports, and PID/temp files.
- Assigns `server-ip` and `server-port`, then atomically updates the backend registry.
- Supports `--dry-run`; does not start the server or modify the proxy.

## Usage
```bash
python3 scripts/provision_match_backend.py \\
  --template /srv/nexus/templates/bedwars \\
  --name bedwars-solo-2 \\
  --root /srv/nexus/bedwars-solo-2 \\
  --port 25580 \\
  --registry runtime/backends.json --dry-run
```
Remove `--dry-run` to provision. Review copied plugin configs and secrets, then add the backend to the proxy using the existing proxy registration workflow. Do not expose backend ports publicly. Configure BungeeCord forwarding/security according to the installed Paper/BungeeCord versions before starting.

## Scope and limitations
This provisions another isolated Paper process, allowing a host operator to run multiple matches on distinct backends. It is not automatic player matchmaking, does not edit BungeeCord live, does not create Aternos allocations, and does not guarantee that the supplied template is game-ready. Aternos restrictions may prevent this host-level workflow.
