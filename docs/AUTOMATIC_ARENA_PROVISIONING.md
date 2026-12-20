# NEXUS automatic arena provisioning

## What this implements

` scripts/provision_arena.py ` provisions **one isolated game backend per arena instance**. It validates a source world, copies it into a new backend root, removes Minecraft's per-world `uid.dat` and `session.lock`, and writes a plugin configuration with unique world, backend, and match identifiers. It supports BedWars Solo/Doubles/Quads and Minigames Spleef/TNT Run.

This is the safe next step toward concurrent matches: run multiple Paper instances (or containers), each with its own server root and one arena. The existing BedWars/Minigames plugin code still models one match per Paper process. This tool does not pretend to add multiple independent matches inside one JVM.

## Requirements

- Python 3.10+
- A stopped/immutable template world containing `level.dat`
- A fresh output path for each backend
- The matching NEXUS plugin JAR copied into each server's `plugins/` directory
- Proxy backend names registered in both BungeeCord's `config.yml` and `proxy/config.yml`

## Examples

From the repository root:

```bash
# BedWars Solo
python3 scripts/provision_arena.py \
  --game bedwars --mode solo --instance solo-02 --backend bedwars-solo-2 \
  --template /srv/templates/bedwars-orbit \
  --output /srv/nexus/bedwars-solo-2 \
  --api-url https://your-site.example

# BedWars Doubles
python3 scripts/provision_arena.py \
  --game bedwars --mode doubles --instance doubles-02 --backend bedwars-doubles-2 \
  --template /srv/templates/bedwars-orbit \
  --output /srv/nexus/bedwars-doubles-2

# TNT Run
python3 scripts/provision_arena.py \
  --game minigames --mode tntrun --instance tntrun-02 --backend tntrun-2 \
  --template /srv/templates/tntrun-map \
  --output /srv/nexus/tntrun-2
```

To enable live registry publishing, set the same website secret in the environment before running the command:

```bash
export NEXUS_MATCH_API_KEY='your-long-random-shared-secret'
```

Do not commit the secret or place it in public logs. If `--api-url` is omitted, the generated config leaves publishing disabled.

## Deployment checklist

1. Ensure the output path does not already exist. The provisioner refuses to overwrite it.
2. Review the generated `plugins/*/config.yml`; check map coordinates and game rules against the chosen template.
3. Copy the matching plugin JAR into the generated backend's `plugins/` directory (the provisioner creates the config folder only).
4. Set a distinct server port and bind address in that backend's Paper `server.properties`.
5. Register the exact `--backend` name in BungeeCord and add it to the appropriate pool in `proxy/config.yml`.
6. Start the backend and verify it appears in `/servers` and `/play <pool>`.
7. Verify `/api/live-matches` reports the unique match ID after the plugin heartbeat begins.

## Safety and current limits

- Source must contain `level.dat`; symlinks are rejected.
- Existing output directories are never overwritten.
- The copy is staged and renamed into place only after the world and config are created.
- Each provisioned backend gets a distinct world folder and match ID.
- No automatic server process/container launch, port assignment, proxy hot-reload, match allocation, or cleanup is performed.
- The generated config is a starting point: coordinates and game-specific settings must match the selected map. For Minigames, ensure `floor-blocks` and all spawn coordinates suit the selected mode/map.
- The plugin currently loads an existing configured game world as-is. For map resets, provision a fresh backend/world from the template or use an external lifecycle manager; do not delete a live world folder.
- True multi-arena-per-Paper-process support remains a separate architectural change requiring match-scoped player, entity, event, scoreboard, and world state throughout both plugins.

## Fifteenth-to-sixteenth pass: local backend orchestration

`scripts/manage_backend.py` adds a deliberately small **single-host** process manager for already-provisioned Paper instances. It stores metadata in `runtime/backends.json` (ignored by Git), assigns/records a unique port, writes `server.properties`, starts Paper with a per-backend console log, checks the TCP listener, and can stop/status/health-check/unregister an instance. Unregistering never deletes server files.

### Register and start a backend

Run from the repository root on the Linux host that owns the Paper directories:

```bash
python3 scripts/manage_backend.py register bedwars-solo-2 \
  --root /srv/nexus/bedwars-solo-2 --port 25580 --jar paper.jar --max-players 40
python3 scripts/manage_backend.py start bedwars-solo-2
python3 scripts/manage_backend.py status bedwars-solo-2
python3 scripts/manage_backend.py stop bedwars-solo-2
```

The manager defaults to `runtime/backends.json`; use `--registry /absolute/path/backends.json` before the subcommand to select another registry. `start` uses `java -Xms512M -Xmx2G -jar <paper.jar> nogui`. Review those memory settings for the host before production use. The server binds to `127.0.0.1` by default; keep game ports inaccessible from the public internet and expose only the proxy. A registered backend must have its Paper JAR already installed.

### Generate proxy registration entries

```bash
python3 scripts/render_proxy_registration.py
```

This creates `runtime/proxy-registration.yml`. **Merge** the generated `servers:` entries into the existing BungeeCord `config.yml`; do not replace the full proxy config. Add each backend name to the correct `pools:` list in `proxy/config.yml`. This is intentionally a reviewed/manual step: the script does not hot-edit or reload a running proxy, and it does not guess which pool a custom backend belongs to.

### Operational boundaries

- This manager is single-host and file-backed; it is not a distributed scheduler or container orchestrator.
- TCP-open means the process is listening, not that Paper has completed every plugin's startup. Inspect `logs/nexus-console.log` and test joining through the proxy.
- It does not automatically create arenas, allocate players, drain active matches, or delete/reset worlds. Never remove a backend while players may still be connected.
- The PID safety check is Linux `/proc` based. Run it on Linux; Windows hosts should use a service manager or a future platform-specific adapter.
- Protect the host and registry file. Backend ports should be firewalled so only the proxy can reach them. Configure BungeeGuard/secure forwarding before disabling backend online-mode.
- Use a service manager such as systemd or a panel for production crash recovery; this script intentionally does not silently restart crashed servers.

### Seventeenth pass: batch backend orchestration

`scripts/orchestrate_backends.py` provides a small operator-facing batch layer
for the local process manager. It reads the same `runtime/backends.json` file
and supports `start-all`, `stop-all`, and `status`. Use `--names` to restrict an
operation to a selected set, and `--dry-run` to review the exact manager
commands before changing processes.

```bash
python3 scripts/orchestrate_backends.py status
python3 scripts/orchestrate_backends.py --dry-run start-all
python3 scripts/orchestrate_backends.py start-all
python3 scripts/orchestrate_backends.py --names bedwars-solo-2,spleef-1 stop-all
```

The controller starts backends in sorted name order and stops them in reverse
order. It continues through the selected list if one operation fails, then
returns a failing exit code so shell automation can detect partial failure.
It does not force-stop unknown processes, delete world data, change BungeeCord
configuration, or restart crashed servers. Stop operations should only be run
when matches have been drained and players have been moved elsewhere. A TCP
listener check is not a full Paper/plugin readiness check.
