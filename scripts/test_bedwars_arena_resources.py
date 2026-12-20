from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
resources = (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaResources.java").read_text()
adapter = (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/Bedwars.java").read_text()
checks = {
    "session-owned team catalogue": "final Map<String, Bedwars.BwTeam> teams" in resources and "private final BedwarsArenaResourceOwner resources" in (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaRuntime.java").read_text() and "resources().teams" in adapter,
    "session-owned scoreboard registry": "final Map<UUID, Scoreboard> scoreboards" in resources and "resources().scoreboards" in adapter,
    "shop entity handles tracked and removed": "trackShopEntity(v)" in adapter and "entity.remove()" in resources,
    "countdown cancellation": "void cancelCountdown()" in resources and "resources().cancelCountdown()" in adapter,
    "all scheduled arena tasks cancelled on close": "for (BukkitTask task : Set.copyOf(scheduledTasks)) task.cancel();" in resources,
    "plugin shutdown closes arena resources": "arenaRuntime.close();" in adapter and "bootstrapResources.close();" in adapter,
    "generator task registered with arena": "resources().trackTask(new BukkitRunnable()" in adapter,
}
failed = [name for name, ok in checks.items() if not ok]
if failed:
    raise SystemExit("BedWars arena resource ownership failed: " + ", ".join(failed))
print(f"BedWars arena resource ownership: PASS ({len(checks)}/{len(checks)})")
