from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
resources = (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaResources.java").read_text()
adapter = (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/Bedwars.java").read_text()
checks = {
    "original player scoreboards captured": "previousScoreboards.putIfAbsent(player.getUniqueId(), player.getScoreboard())" in resources,
    "original scoreboards restored on release": "if (player != null && previous != null) player.setScoreboard(previous);" in resources,
    "shutdown restores all remaining scoreboards": "for (UUID id : Set.copyOf(previousScoreboards.keySet())) clearScoreboard(id);" in resources,
    "scoreboard assignment uses resource owner": "resources().assignScoreboard(p, s);" in adapter,
    "respawn callback validates live session membership": "ownsMatchPlayer(p.getUniqueId())" in adapter,
    "end callback validates captured session identity": "!activeSessionId.equals(endingSession)" in adapter,
    "end callback is tracked for shutdown": "resources().trackTask(Bukkit.getScheduler().runTaskLater(this" in adapter,
    "heartbeat and board timers are tracked": adapter.count("resources().trackTask(new BukkitRunnable()") >= 2,
}
failed = [name for name, ok in checks.items() if not ok]
if failed:
    raise SystemExit("BedWars task/scoreboard lifecycle failed: " + ", ".join(failed))
print(f"BedWars task and scoreboard lifecycle: PASS ({len(checks)}/{len(checks)})")
