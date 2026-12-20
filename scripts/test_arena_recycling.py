#!/usr/bin/env python3
"""Source-level safety checks for isolated arena release and match-ID recycling."""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
for module, package in (("bedwars", "bedwars"), ("minigames", "minigames")):
    base = ROOT / module / "src/main/java/dev/nexus" / package
    manager = (base / "ArenaWorldManager.java").read_text()
    allocator = (base / "ArenaSessionAllocator.java").read_text()
    assert "public boolean deleteInstance(String worldName)" in manager
    assert "Bukkit.getWorld(worldName) != null" in manager
    assert "Files.isSymbolicLink(folder)" in manager
    assert "Files.isRegularFile(folder.resolve(\"level.dat\"))" in manager
    assert "Files.walkFileTree(folder" in manager
    assert "Files.isSymbolicLink(file)" in manager
    assert "worlds.deleteInstance(session.worldName())" in allocator
    assert "!world.getPlayers().isEmpty()" in allocator
    assert allocator.index("worlds.deleteInstance") < allocator.index("sessions.close(matchId)")
print("Arena recycling safety checks: PASS (BedWars + Minigames)")
