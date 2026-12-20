from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def require(path: str, snippets: list[str]) -> None:
    source = (ROOT / path).read_text(encoding="utf-8")
    missing = [snippet for snippet in snippets if snippet not in source]
    if missing:
        raise AssertionError(f"{path} missing integration points: {missing}")


require("bedwars/src/main/java/dev/nexus/bedwars/Bedwars.java", [
    "private BedwarsMatchState gameplayState;",
    "private BedwarsMatchController matchController;",
    "matchController = new BedwarsMatchController(configuredMatchId, teams.keySet());",
    "matchSessionRegistry.attachArenaRuntime(activeSessionId, arenaRuntime);",
    "private BedwarsArenaRuntime arenaRuntime;",
    "arenaRuntime.join(p.getUniqueId(), teamSize)",
    "matchController.start()",
    "matchController.eliminate(p.getUniqueId());",
    "matchController.destroyBed(owner.name);",
    "private boolean trackPlacedBlock(Block block)",
    "private boolean untrackPlacedBlock(Block block)",
    "return arenaRuntime.trackPlacedBlock(key);",
    "return arenaRuntime.untrackPlacedBlock(key);",
    "matchController.canRespawn(p.getUniqueId())",
    "arenaRuntime.resetForNextRound();",
    "arenaRuntime.setArmorTier(p.getUniqueId(), s.armor());",
    "arenaRuntime.recordHit(p.getUniqueId(), a.getUniqueId(), System.currentTimeMillis());",
    "arenaRuntime.consumeHit(p.getUniqueId());",
    "private Set<UUID> players()",
])
require("bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaRuntime.java", [
    "public boolean join(UUID player, int teamCapacity)",
    "public boolean leave(UUID player)",
    "public boolean eliminate(UUID player)",
    "public boolean canRespawn(UUID player)",
    "public boolean trackPlacedBlock(String key)",
    "public void resetForNextRound()",
    "public void setArmorTier(UUID player, String tier)",
    "public CombatHit consumeHit(UUID victim)",
    "public void recordHit(UUID victim, UUID attacker, long timestampMillis)",
])
require("minigames/src/main/java/dev/nexus/minigames/Minigames.java", [
    "private MinigameMatchState gameplayState;",
    "gameplayState.join(p.getUniqueId());",
    "gameplayState.start();",
    "gameplayState.eliminate(p.getUniqueId());",
    "gameplayState.queueFloorBlock(blockKey(b))",
    "gameplayState.consumeFloorBlock(blockKey(b));",
])
print("Gameplay state integration audit: PASS (BedWars and Minigames handlers wired)")

# A disconnect during an active minigame must preserve participant history and
# eliminate the player from the alive set, not remove them before elimination.
minigames_source = (ROOT / "minigames/src/main/java/dev/nexus/minigames/Minigames.java").read_text(encoding="utf-8")
quit_handler = minigames_source.split("public void onQuit(PlayerQuitEvent e)", 1)[1].split("private void startCountdown()", 1)[0]
if quit_handler.index("gameplayState.leave(id)") > quit_handler.index("state == State.PLAYING"):
    raise AssertionError("waiting-state leave must be handled before active-game disconnect")
if "state == State.PLAYING && alive.remove(id)" not in quit_handler or "gameplayState.eliminate(id)" not in quit_handler:
    raise AssertionError("active minigame disconnect must eliminate without removing participant history")
print("Disconnect lifecycle audit: PASS (active minigame participants remain in match history)")

# End-of-round cleanup must reset the state model before accepting another round.
require("bedwars/src/main/java/dev/nexus/bedwars/Bedwars.java", [
    "arenaRuntime.resetForNextRound();",
    "private boolean teamBedAlive(BwTeam team)",
    "private Set<UUID> teamAlive(BwTeam team)",
    "matchController.state().teams().get(team.name.toLowerCase",
])
require("bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaRuntime.java", [
    "public boolean join(UUID player, int teamCapacity)",
    "public boolean leave(UUID player)",
    "public boolean eliminate(UUID player)",
    "public boolean canRespawn(UUID player)",
    "public boolean trackPlacedBlock(String key)",
    "public void resetForNextRound()",
])
require("minigames/src/main/java/dev/nexus/minigames/Minigames.java", [
    "gameplayState.resetForNextRound();",
])
print("Round reuse audit: PASS (both game modes clear transient state after a round)")

# Bukkit block events must not maintain a second plugin-global Block set.
bedwars_source = (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/Bedwars.java").read_text(encoding="utf-8")
if "Set<Block> placed" in bedwars_source or "placed.contains(b)" in bedwars_source:
    raise AssertionError("BedWars placed-block ownership must live in the arena runtime")
if "e.blockList().removeIf(b -> !untrackPlacedBlock(b));" not in bedwars_source:
    raise AssertionError("explosions must consult and update the owning arena runtime")
print("BedWars terrain ownership audit: PASS (runtime is the source of truth)")
