package dev.nexus.bedwars;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Bukkit-facing resources owned by exactly one BedWars arena session. */
final class BedwarsArenaResources implements BedwarsArenaResourceOwner {
    final Map<String, Bedwars.BwTeam> teams = new LinkedHashMap<>();
    final Set<UUID> shopNpcIds = new HashSet<>();
    final Map<UUID, Scoreboard> scoreboards = new HashMap<>();
    final Map<UUID, Scoreboard> previousScoreboards = new HashMap<>();
    final Map<UUID, Entity> shopEntities = new HashMap<>();
    Location waitingSpawn;
    int teamSize = 1;
    BukkitTask countdownTask;
    private final Set<BukkitTask> scheduledTasks = new HashSet<>();

    void trackShopEntity(Entity entity) {
        if (entity == null) return;
        shopNpcIds.add(entity.getUniqueId());
        shopEntities.put(entity.getUniqueId(), entity);
    }

    void removeShopEntity(UUID id) {
        shopNpcIds.remove(id);
        Entity entity = shopEntities.remove(id);
        if (entity != null && entity.isValid()) entity.remove();
    }

    void cancelCountdown() {
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
    }

    Scoreboard scoreboard(UUID id) { return scoreboards.get(id); }

    void assignScoreboard(Player player, Scoreboard scoreboard) {
        if (player == null || scoreboard == null) return;
        previousScoreboards.putIfAbsent(player.getUniqueId(), player.getScoreboard());
        player.setScoreboard(scoreboard);
    }

    void clearScoreboard(UUID id) {
        scoreboards.remove(id);
        Scoreboard previous = previousScoreboards.remove(id);
        Player player = Bukkit.getPlayer(id);
        if (player != null && previous != null) player.setScoreboard(previous);
    }

    void trackTask(BukkitTask task) {
        if (task != null) scheduledTasks.add(task);
    }

    @Override
    public void close() {
        cancelCountdown();
        for (BukkitTask task : Set.copyOf(scheduledTasks)) task.cancel();
        scheduledTasks.clear();
        for (UUID id : Set.copyOf(shopEntities.keySet())) removeShopEntity(id);
        for (UUID id : Set.copyOf(previousScoreboards.keySet())) clearScoreboard(id);
        scoreboards.clear();
        previousScoreboards.clear();
        teams.clear();
    }
}
