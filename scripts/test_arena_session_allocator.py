#!/usr/bin/env python3
"""Source-level checks for world+session allocation transaction boundaries."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
for module in ("bedwars", "minigames"):
    base = ROOT / module / "src/main/java/dev/nexus" / module
    allocator = (base / "ArenaSessionAllocator.java").read_text()
    plugin_name = "Bedwars" if module == "bedwars" else "Minigames"
    plugin = (base / f"{plugin_name}.java").read_text()
    checks = {
        "allocator provisions a fresh world": "worlds.createInstance(templateName, matchId)" in allocator,
        "session is published against actual world name": "sessions.create(matchId, world.getName(), capacity)" in allocator,
        "failed publication attempts world rollback": "worlds.unloadInstance(world)" in allocator and "catch (RuntimeException ex)" in allocator,
        "allocation enforces main thread": "Bukkit.isPrimaryThread()" in allocator,
        "release refuses occupied worlds": "!world.getPlayers().isEmpty()" in allocator,
        "release unloads before removing registry entry": allocator.index("worlds.unloadInstance(world)") < allocator.index("sessions.close(matchId)"),
        "plugin constructs allocator": "new ArenaSessionAllocator(arenaWorldManager, matchSessionRegistry)" in plugin,
        "plugin owns registry and allocator": "private ArenaSessionAllocator arenaSessionAllocator;" in plugin and "private MatchSessionRegistry matchSessionRegistry;" in plugin,
    }
    failed = [name for name, ok in checks.items() if not ok]
    if failed:
        raise SystemExit(f"{module}: FAIL: {', '.join(failed)}")
    print(f"{module}: PASS ({len(checks)}/{len(checks)})")
print("Arena session allocator audit: PASS")
