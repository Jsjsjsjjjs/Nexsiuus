#!/usr/bin/env python3
"""Create one isolated NEXUS game-backend instance from a validated world template."""
from __future__ import annotations
import argparse
import json
import os
import re
import shutil
import sys
import tempfile
from pathlib import Path

NAME = re.compile(r"^[A-Za-z0-9_-]{2,48}$")


def fail(message: str) -> None:
    raise SystemExit(f"ERROR: {message}")


def replace_scalar(text: str, key: str, value: str) -> str:
    pattern = re.compile(rf"(?m)^{re.escape(key)}:\s*.*$")
    updated, count = pattern.subn(f'{key}: "{value}"', text, count=1)
    if count != 1:
        fail(f"Could not safely locate top-level config key: {key}")
    return updated


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--game", required=True, choices=("bedwars", "minigames"))
    parser.add_argument("--instance", required=True, help="Unique instance ID, e.g. solo-02")
    parser.add_argument("--backend", required=True, help="Exact proxy backend name")
    parser.add_argument("--template", required=True, type=Path, help="Validated template world directory")
    parser.add_argument("--output", required=True, type=Path, help="New backend server root (must not exist)")
    parser.add_argument("--mode", help="BedWars: solo/doubles/quads; Minigames: spleef/tntrun")
    parser.add_argument("--api-url", default="", help="Website base URL; omit to disable live registry")
    args = parser.parse_args()

    for label, value in (("instance", args.instance), ("backend", args.backend)):
        if not NAME.fullmatch(value):
            fail(f"Invalid {label}; use 2-48 letters, numbers, '_' or '-'.")
    mode = (args.mode or ("solo" if args.game == "bedwars" else "spleef")).lower()
    allowed = {"solo", "doubles", "quads"} if args.game == "bedwars" else {"spleef", "tntrun"}
    if mode not in allowed:
        fail(f"Invalid mode '{mode}' for {args.game}; expected one of {', '.join(sorted(allowed))}.")
    template = args.template.expanduser().resolve()
    if not template.is_dir() or not (template / "level.dat").is_file():
        fail("Template must be a world folder containing level.dat.")
    if any(p.is_symlink() for p in [template, *template.rglob("*")]):
        fail("Template contains symlinks; refusing to copy outside the selected world.")

    repo = Path(__file__).resolve().parents[1]
    config_source = repo / args.game / "src" / "main" / "resources" / "config.yml"
    if not config_source.is_file():
        fail(f"Missing plugin config template: {config_source}")
    output = args.output.expanduser().absolute()
    if output.exists():
        fail(f"Output already exists: {output}. No files were changed.")
    if output == template or template in output.parents or output in template.parents:
        fail("Output and template paths must not overlap.")

    world_name = ("bw-" if args.game == "bedwars" else "mg-") + args.instance
    match_id = f"{args.game}-{mode}-{args.instance}-match"
    if len(match_id) > 64:
        fail("Generated match ID is too long; shorten the instance ID.")
    secret = os.environ.get("NEXUS_MATCH_API_KEY", "")
    stage_parent = output.parent
    stage_parent.mkdir(parents=True, exist_ok=True)
    stage = Path(tempfile.mkdtemp(prefix=f".{output.name}.provision-", dir=stage_parent))
    try:
        world_target = stage / world_name
        shutil.copytree(template, world_target, ignore=shutil.ignore_patterns("uid.dat", "session.lock"), symlinks=False)
        if not (world_target / "level.dat").is_file():
            fail("Copied world failed level.dat verification.")

        config = config_source.read_text(encoding="utf-8")
        config = replace_scalar(config, "game-world", world_name)
        config = replace_scalar(config, "map-name", template.name)
        config = replace_scalar(config, "mode", mode) if re.search(r"(?m)^mode:", config) else config
        if args.game == "minigames":
            config = replace_scalar(config, "game", mode)
        config = config.replace('  url: ""', f'  url: {json.dumps(args.api_url.rstrip("/"))}', 1)
        config = config.replace('  key: ""', f'  key: {json.dumps(secret)}', 1)
        config = config.replace('  backend: ""', f'  backend: {json.dumps(args.backend)}', 1)
        config = config.replace('  match-id: ""', f'  match-id: {json.dumps(match_id)}', 1)
        plugin_dir = stage / "plugins" / ("NexusBedwars" if args.game == "bedwars" else "NexusMinigames")
        plugin_dir.mkdir(parents=True)
        (plugin_dir / "config.yml").write_text(config, encoding="utf-8")
        (stage / "BACKEND-INSTANCE.txt").write_text(
            f"game={args.game}\nmode={mode}\nbackend={args.backend}\nmatch-id={match_id}\nworld={world_name}\n"
            "Install the matching plugin JAR in this server's plugins directory.\n"
            "Register the backend name in both BungeeCord config.yml and proxy/config.yml.\n",
            encoding="utf-8")
        if args.api_url and len(secret) < 24:
            print("WARNING: NEXUS_MATCH_API_KEY is missing/short; live match publishing will remain disabled.", file=sys.stderr)
        stage.rename(output)
    except Exception:
        shutil.rmtree(stage, ignore_errors=True)
        raise

    print(f"Provisioned {args.game} {mode} instance '{args.instance}' at {output}")
    print(f"World: {output / world_name}")
    print(f"Plugin config: {output / 'plugins' / ('NexusBedwars' if args.game == 'bedwars' else 'NexusMinigames') / 'config.yml'}")
    print(f"Proxy backend to register: {args.backend}")
    print("This creates one isolated backend instance; it does not start a server or register it with the proxy automatically.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
