#!/usr/bin/env python3
"""Inspect a Bukkit/Paper plugin JAR and detect command collisions with NEXUS modules.

Uses only the Python standard library. This is a metadata compatibility check, not
bytecode verification or a substitute for a live Paper test.
"""
from __future__ import annotations

import argparse
import re
import sys
import zipfile
from pathlib import Path

PLUGIN_YMLS = (
    "lobby/src/main/resources/plugin.yml",
    "practice/src/main/resources/plugin.yml",
    "bedwars/src/main/resources/plugin.yml",
    "minigames/src/main/resources/plugin.yml",
    "aim-trainer/src/main/resources/plugin.yml",
    "ffa/src/main/resources/plugin.yml",
    "parkour/src/main/resources/plugin.yml",
    "map-importer/src/main/resources/plugin.yml",
)


def commands_from_yaml(text: str) -> set[str]:
    """Read command keys from the top-level commands mapping without a YAML dependency."""
    lines = text.splitlines()
    in_commands = False
    commands: set[str] = set()
    for line in lines:
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        if not line.startswith(" "):
            in_commands = line.strip() == "commands:"
            continue
        if in_commands:
            match = re.match(r"^  ([A-Za-z0-9_-]+):(?:\s|$)", line)
            if match:
                commands.add(match.group(1).lower())
            alias_match = re.match(r"^\s+aliases:\s*\[([^]]*)\]", line)
            if alias_match:
                commands.update(item.strip().strip("\"' ").lower()
                                for item in alias_match.group(1).split(",") if item.strip())
    return commands


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path)
    parser.add_argument("--project-root", type=Path, default=Path(__file__).resolve().parents[1])
    args = parser.parse_args()
    if not args.jar.is_file():
        print(f"ERROR: JAR not found: {args.jar}")
        return 2
    try:
        with zipfile.ZipFile(args.jar) as jar:
            bad = jar.testzip()
            if bad:
                print(f"ERROR: corrupt archive member: {bad}")
                return 2
            names = set(jar.namelist())
            descriptor = "plugin.yml" if "plugin.yml" in names else "paper-plugin.yml"
            if descriptor not in names:
                print("ERROR: no plugin.yml or paper-plugin.yml found")
                return 2
            external_text = jar.read(descriptor).decode("utf-8-sig")
            external_commands = commands_from_yaml(external_text)
            main_class = re.search(r"(?m)^main:\s*['\"]?([^\s'\"]+)", external_text)
            plugin_name = re.search(r"(?m)^name:\s*['\"]?([^\s'\"]+)", external_text)
            version = re.search(r"(?m)^version:\s*['\"]?([^\s'\"]+)", external_text)
            class_versions = []
            for name in names:
                if name.endswith(".class") and not name.startswith("META-INF/versions/"):
                    data = jar.read(name)
                    if data[:4] == b"\xca\xfe\xba\xbe" and len(data) >= 8:
                        class_versions.append(int.from_bytes(data[6:8], "big"))
            class_major = max(class_versions, default=None)
    except (OSError, zipfile.BadZipFile, UnicodeDecodeError) as exc:
        print(f"ERROR: cannot inspect JAR: {exc}")
        return 2

    project_commands: dict[str, list[str]] = {}
    for rel in PLUGIN_YMLS:
        path = args.project_root / rel
        if path.is_file():
            for command in commands_from_yaml(path.read_text(encoding="utf-8")):
                project_commands.setdefault(command, []).append(rel)
    collisions = sorted(external_commands & project_commands.keys())

    print(f"Plugin: {(plugin_name.group(1) if plugin_name else 'unknown')} "
          f"{(version.group(1) if version else 'unknown')}")
    print(f"Main class: {main_class.group(1) if main_class else 'not declared'}")
    print(f"Descriptor: {descriptor}; class-file major: {class_major}")
    print("External commands: " + (", ".join(sorted(external_commands)) or "none declared"))
    if collisions:
        print("COMMAND COLLISIONS:")
        for command in collisions:
            print(f"  /{command}: " + ", ".join(project_commands[command]))
    else:
        print("Command collisions: none")
    print("Result: " + ("DO NOT INSTALL BESIDE NEXUS MODULES" if collisions else "metadata check passed"))
    print("Note: dependency/API compatibility and gameplay behavior still require source review and live testing.")
    return 1 if collisions else 0


if __name__ == "__main__":
    raise SystemExit(main())
