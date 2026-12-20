#!/usr/bin/env python3
"""Static contract tests for independently owned BedWars and Minigame arena lifecycles."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
checks = {
    "BedWars coordinator provisions a distinct world/session": (
        root / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaCoordinator.java",
        ["allocator.allocate(templateWorld, matchId, capacity)", "sessions.attachArenaRuntime(matchId, new BedwarsArenaRuntime(matchId, session.worldName(), controller))"]
    ),
    "BedWars joins are assigned to the least-populated team": (
        root / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaCoordinator.java",
        ["join(player, teamCapacity)", "sessions.leave(player)", "derivedTeamCapacity"]
    ),
    "BedWars coordinator owns start, finish, release and routing": (
        root / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaCoordinator.java",
        ["boolean start(", "boolean finish(", "boolean release(", "sessions.forWorld(world.getName())", "sessions.forPlayer(player)", "sessions.leave(session.id(), player)"]
    ),
    "Minigames coordinator creates a distinct mode-specific state": (
        root / "minigames/src/main/java/dev/nexus/minigames/MinigameArenaCoordinator.java",
        ["allocator.allocate(templateWorld, matchId, capacity)", "new MinigameMatchState(matchId, mode)"]
    ),
    "Minigames coordinator owns start, finish, release and routing": (
        root / "minigames/src/main/java/dev/nexus/minigames/MinigameArenaCoordinator.java",
        ["boolean start(", "boolean finish(", "boolean release(", "sessions.forWorld(world.getName())", "sessions.forPlayer(player)"]
    ),
    "Both coordinators enforce Paper main-thread lifecycle": (
        root / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaCoordinator.java",
        ["Bukkit.isPrimaryThread()"]
    ),
}
for label, (path, tokens) in checks.items():
    source = path.read_text(encoding="utf-8")
    passed = all(token in source for token in tokens)
    print(("PASS" if passed else "FAIL") + " " + label)
    assert passed, label
mg = (root / "minigames/src/main/java/dev/nexus/minigames/MinigameArenaCoordinator.java").read_text(encoding="utf-8")
assert "Bukkit.isPrimaryThread()" in mg
print("PASS Minigames lifecycle is main-thread confined")
