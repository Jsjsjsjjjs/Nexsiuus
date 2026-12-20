from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
source = (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaCoordinator.java").read_text(encoding="utf-8")

# Both public join paths must be main-thread confined because the registry is
# intentionally thread-confined and the coordinator owns Bukkit world state.
first_join = source.index("public boolean join(String matchId, UUID player)")
first_join_end = source.index("public boolean join(String matchId, UUID player, int teamCapacity)", first_join)
assert "requireMainThread();" in source[first_join:first_join_end]
second_join_end = source.index("public boolean start(", first_join_end)
join_body = source[first_join_end:second_join_end]
assert "requireMainThread();" in join_body
assert "join(player, teamCapacity)" in join_body
assert "sessions.leave(player);" in join_body
assert "session.arenaRuntime().isEmpty()" in join_body
assert "session.arenaRuntime().orElseThrow().join(player, teamCapacity)" in join_body

# Matchmaking must skip non-waiting/full/unconfigured arenas and delegate
# each candidate through the atomic team-assignment join path.
matchmaking_start = source.index("public Optional<MatchSessionRegistry.Session> joinAvailable(")
matchmaking_end = source.index("public List<MatchSessionRegistry.Session> waitingArenas()", matchmaking_start)
matchmaking = source[matchmaking_start:matchmaking_end]
assert "sessions.forPlayer(player).isPresent()" in matchmaking
assert "candidate.state() != MatchSessionRegistry.State.WAITING" in matchmaking
assert "candidate.isFull()" in matchmaking
assert "candidate.arenaRuntime()" in matchmaking
assert "join(candidate.id(), player, teamCapacity)" in matchmaking
waiting_start = source.index("public List<MatchSessionRegistry.Session> waitingArenas()")
waiting_end = source.index("public boolean start(", waiting_start)
waiting = source[waiting_start:waiting_end]
assert "State.WAITING" in waiting and "!session.isFull()" in waiting

# Starting must only publish PLAYING after the controller accepts the start;
# otherwise both controller and session reservation are rolled back.
start_end = source.index("public boolean eliminate(", source.index("public boolean start("))
start_body = source[source.index("public boolean start("):start_end]
assert "BedwarsMatchController::start" in start_body
assert "sessions.markPlaying(matchId)" in start_body
assert "sessions.cancelStart(matchId)" in start_body
assert "controller.state().stop()" in start_body
print("BedWars arena coordinator atomic join/start contract: PASS")
