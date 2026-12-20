#!/usr/bin/env python3
"""Compile the versioned map manifest into a deterministic runtime registry.

The registry is an index, not proof that a map is imported or playable. Missing
metadata is represented explicitly so game plugins cannot mistake unknown spawn
coordinates for valid defaults.
"""
from __future__ import annotations
import argparse
import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from validate_manifest import parse_manifest  # noqa: E402


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", type=Path, default=ROOT / "manifest.yml")
    parser.add_argument("--output", type=Path, default=ROOT / "generated" / "map-registry.json")
    parser.add_argument("--strict-metadata", action="store_true", help="fail if any enabled map lacks metadata")
    parser.add_argument("--check", action="store_true", help="fail if the checked-in registry is stale; do not write it")
    args = parser.parse_args()
    try:
        entries = parse_manifest(args.manifest.read_text(encoding="utf-8"))
    except Exception as exc:
        print(f"ERROR: cannot read manifest: {exc}")
        return 2
    ids: set[str] = set()
    worlds: set[str] = set()
    records = []
    errors = []
    warnings = []
    for entry in entries:
        map_id = str(entry.get("id", ""))
        world = str(entry.get("world", ""))
        if not map_id or map_id in ids:
            errors.append(f"duplicate or empty map id: {map_id!r}")
            continue
        if not world or world in worlds:
            errors.append(f"duplicate or empty world for {map_id}: {world!r}")
            continue
        ids.add(map_id)
        worlds.add(world)
        schematic_rel = str(entry.get("schematic", ""))
        schematic = (ROOT / schematic_rel).resolve()
        if ROOT.resolve() not in schematic.parents or not schematic.is_file():
            errors.append(f"{map_id}: missing or unsafe schematic {schematic_rel}")
            continue
        metadata_rel = str(entry.get("metadata", ""))
        metadata = (ROOT / metadata_rel).resolve() if metadata_rel else None
        metadata_status = "available"
        metadata_hash = None
        if metadata is None:
            metadata_status = "operator_data_required"
            warnings.append(f"{map_id}: metadata absent; spawn/objective registration remains blocked")
        elif ROOT.resolve() not in metadata.parents or not metadata.is_file():
            errors.append(f"{map_id}: missing or unsafe metadata {metadata_rel}")
            continue
        else:
            try:
                json.loads(metadata.read_text(encoding="utf-8"))
                metadata_hash = sha256(metadata)
            except Exception as exc:
                errors.append(f"{map_id}: invalid metadata JSON: {exc}")
                continue
        records.append({
            "id": map_id,
            "displayName": str(entry.get("display-name", map_id)),
            "category": str(entry.get("category", "")),
            "backend": str(entry.get("backend", "")),
            "world": world,
            "schematic": schematic_rel,
            "schematicSha256": sha256(schematic),
            "metadata": metadata_rel or None,
            "metadataStatus": metadata_status,
            "metadataSha256": metadata_hash,
            "queue": entry.get("queue"),
            "game": entry.get("game"),
            "enabled": bool(entry.get("enabled", True)),
        })
    if errors:
        for error in errors:
            print("ERROR:", error)
        return 1
    payload = {
        "schemaVersion": 1,
        "manifestSchemaVersion": 1,
        "sourceManifest": args.manifest.name,
        "sourceManifestSha256": sha256(args.manifest),
        "mapCount": len(records),
        "maps": records,
    }
    rendered = json.dumps(payload, indent=2, sort_keys=True) + "\n"
    if args.check:
        if not args.output.is_file() or args.output.read_text(encoding="utf-8") != rendered:
            print(f"ERROR: generated registry is stale: {args.output}")
            return 1
        print(f"Registry is current: {len(records)} stable map records")
    else:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(rendered, encoding="utf-8")
        print(f"Compiled {len(records)} stable map records -> {args.output}")
    for warning in warnings:
        print("WARN:", warning)
    missing = sum(record["metadataStatus"] != "available" for record in records)
    print(f"Metadata: {len(records) - missing} available, {missing} require operator-supplied data")
    if args.strict_metadata and missing:
        print("ERROR: strict metadata gate failed; no game registration should be enabled for incomplete maps")
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
