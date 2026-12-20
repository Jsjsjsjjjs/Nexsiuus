#!/usr/bin/env python3
"""Evidence-based guard for single-process, multi-match implementation claims.

This is a source-shape audit, not a substitute for Paper runtime tests. It
intentionally reports current singleton match state in BedWars/Minigames.
"""
from pathlib import Path
import argparse
import json
import re

ROOT = Path(__file__).resolve().parents[1]
TARGETS = {
    "bedwars": ROOT / "bedwars/src/main/java/dev/nexus/bedwars/Bedwars.java",
    "minigames": ROOT / "minigames/src/main/java/dev/nexus/minigames/Minigames.java",
}


def audit_source(name: str, path: Path) -> dict:
    source = path.read_text(encoding="utf-8")
    patterns = {
        "singleton_state_field": r"private\s+State\s+state\s*=",
        "single_player_membership_set": r"private\s+final\s+Set<UUID>\s+players\s*=",
        "single_world_field": r"private\s+World\s+world\s*;",
        "session_manager_type": r"\b(?:class|record)\s+(?:ArenaSession|MatchSession|SessionManager)\b",
    }
    found = {key: bool(re.search(pattern, source)) for key, pattern in patterns.items()}
    singleton_signals = sum(found[k] for k in ("singleton_state_field", "single_player_membership_set", "single_world_field"))
    return {
        "module": name,
        "source": str(path.relative_to(ROOT)) if path.is_relative_to(ROOT) else path.name,
        "signals": found,
        "multi_match_ready": found["session_manager_type"] and singleton_signals == 0,
        "assessment": "SINGLE_MATCH_STATE_DETECTED" if singleton_signals >= 2 else "REVIEW_REQUIRED",
    }


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--json", type=Path, help="Write machine-readable report")
    args = parser.parse_args()
    results = [audit_source(name, path) for name, path in TARGETS.items()]
    report = {"scope": "static source-shape only", "results": results,
              "all_multi_match_ready": all(row["multi_match_ready"] for row in results)}
    rendered = json.dumps(report, indent=2) + "\n"
    if args.json:
        args.json.parent.mkdir(parents=True, exist_ok=True)
        args.json.write_text(rendered, encoding="utf-8")
    print(rendered, end="")
    # Exit 0 means audit completed; readiness is reported separately.
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
