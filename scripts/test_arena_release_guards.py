#!/usr/bin/env python3
"""Source-level regression checks for safe arena release eligibility."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
for module in ("bedwars", "minigames"):
    base = ROOT / module / "src/main/java/dev/nexus" / module
    allocator = (base / "ArenaSessionAllocator.java").read_text()
    release = allocator[allocator.index("public boolean release("):]
    checks = {
        "release checks registry participant count": "session.playerCount() != 0" in release,
        "release refuses STARTING sessions": "session.state() != MatchSessionRegistry.State.WAITING" in release,
        "release refuses PLAYING sessions": "session.state() != MatchSessionRegistry.State.ENDING" in release,
        "eligibility guard runs before world lookup": release.index("session.playerCount() != 0") < release.index("Bukkit.getWorld(session.worldName())"),
        "occupied Paper worlds remain protected": "!world.getPlayers().isEmpty()" in release,
        "registry closes only after folder deletion": release.index("worlds.deleteInstance(session.worldName())") < release.index("sessions.close(matchId)"),
    }
    failed = [name for name, ok in checks.items() if not ok]
    if failed:
        raise SystemExit(f"{module}: FAIL: {', '.join(failed)}")
    print(f"{module}: PASS ({len(checks)}/{len(checks)})")
print("Arena release guard audit: PASS")
