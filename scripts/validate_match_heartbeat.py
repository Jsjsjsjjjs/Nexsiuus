#!/usr/bin/env python3
"""Static safety checks for BedWars and Minigames heartbeat payloads."""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
FILES = {
    "bedwars": ROOT / "bedwars/src/main/java/dev/nexus/bedwars/Bedwars.java",
    "minigames": ROOT / "minigames/src/main/java/dev/nexus/minigames/Minigames.java",
}
errors = []
for name, path in FILES.items():
    source = path.read_text(encoding="utf-8")
    checks = {
        "JSON escaping helper": "private static String jsonEscape(String value)" in source,
        "escaped match ID": 'jsonEscape(matchId)' in source,
        "escaped backend and map": 'jsonEscape(backend)' in source and 'jsonEscape(mapName)' in source,
        "stable match start timestamp": "private Instant matchStartedAt;" in source and "matchStartedAt = Instant.now();" in source,
        "timestamp reset between rounds": "matchStartedAt = null;" in source,
    }
    for label, ok in checks.items():
        print(f"{'PASS' if ok else 'FAIL'} {name}: {label}")
        if not ok:
            errors.append(f"{name}: {label}")
if errors:
    print("Heartbeat validation failed:", "; ".join(errors), file=sys.stderr)
    raise SystemExit(1)
print("Heartbeat validation passed: 10/10")
