from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
runtime = (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaRuntime.java").read_text()
registry = (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/MatchSessionRegistry.java").read_text()
coordinator = (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaCoordinator.java").read_text()

assert "Map<UUID, String> teamByPlayer" in runtime
assert "Set<String> placedBlockKeys" in runtime
assert "controller.join(player, teamCapacity)" in runtime
assert "teamByPlayer.put(player, team)" in runtime
assert "controller.removePlayer(player)" in runtime
assert "public java.util.Optional<BedwarsArenaRuntime> arenaRuntime()" in registry
assert "attachArenaRuntime(matchId" in coordinator
assert "session.arenaRuntime().orElseThrow().join(player, teamCapacity)" in coordinator
assert "session.arenaRuntime().ifPresent(runtime -> runtime.leave(player))" in coordinator
print("BedWars per-arena runtime ownership contract: PASS")
