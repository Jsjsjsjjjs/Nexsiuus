#!/usr/bin/env bash
set -Eeuo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
python3 "$ROOT/maps/tools/validate_manifest.py"
python3 "$ROOT/maps/tools/verify_maps.py" || { echo "Map asset verifier reported an issue." >&2; exit 1; }
