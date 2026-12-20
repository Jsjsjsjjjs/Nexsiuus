from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

checks = {
    "bedwars/src/main/java/dev/nexus/bedwars/Bedwars.java": [
        "matchSessionRegistry.create(activeSessionId, world.getName(), maxPlayers());",
        "matchSessionRegistry.join(activeSessionId, p.getUniqueId())",
        "matchSessionRegistry.leave(id);",
        "matchSessionRegistry.start(activeSessionId, getConfig().getInt(\"min-players\", 2))",
        "matchSessionRegistry.markPlaying(activeSessionId)",
        "matchSessionRegistry.beginEnding(activeSessionId);",
        "matchSessionRegistry.close(activeSessionId);",
        "matchSessionRegistry.closeAll();",
        "matchSessionRegistry.attachArenaRuntime(activeSessionId, arenaRuntime);",
    ],
    "minigames/src/main/java/dev/nexus/minigames/Minigames.java": [
        "matchSessionRegistry.create(activeSessionId, world.getName(), getConfig().getInt(\"max-players\", 16));",
        "matchSessionRegistry.join(activeSessionId, p.getUniqueId())",
        "matchSessionRegistry.leave(id);",
        "matchSessionRegistry.start(activeSessionId, getConfig().getInt(\"min-players\", 2))",
        "matchSessionRegistry.markPlaying(activeSessionId)",
        "matchSessionRegistry.beginEnding(activeSessionId);",
        "matchSessionRegistry.close(activeSessionId);",
        "matchSessionRegistry.closeAll();",
        "matchSessionRegistry.attachMatchState(activeSessionId, gameplayState);",
    ],
}

for relative, snippets in checks.items():
    source = (ROOT / relative).read_text(encoding="utf-8")
    missing = [snippet for snippet in snippets if snippet not in source]
    if missing:
        raise AssertionError(f"{relative} missing live session lifecycle hooks: {missing}")
    if "private String activeSessionId;" not in source:
        raise AssertionError(f"{relative} has no active session identity")

print("Live session wiring audit: PASS (BedWars and Minigames join/start/end/reuse/shutdown hooks)")
