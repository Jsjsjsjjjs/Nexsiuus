package dev.nexus.bedwars;

import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Paper resources whose lifetime is bounded by one BedWars match session. */
public final class BedwarsArenaResources implements AutoCloseable {
    private final String sessionId;
    private final String worldName;
    private final World world;
    private final Map<UUID, Scoreboard> scoreboards = new HashMap<>();
    private final Map<UUID, Entity> shopEntities = new HashMap<>();
    private final List<BukkitTask> tasks = new ArrayList<>();
    private boolean closed;

    public BedwarsArenaResources(String sessionId, World world) {
        if (sessionId == null || sessionId.isBlank() || world == null)
            throw new IllegalArgumentException("session ID and world are required");
        this.sessionId = sessionId;
        this.world = world;
        this.worldName = world.getName();
    }

    public String sessionId() { return sessionId; }
    public String worldName() { return worldName; }
    public World world() { ensureOpen(); return world; }
    public boolean owns(World world) { return !closed && world != null && worldName.equals(world.getName()); }
    public Scoreboard scoreboard(UUID player) { return scoreboards.get(player); }
    public Scoreboard putScoreboard(UUID player, Scoreboard board) {
        ensureOpen();
        if (player == null || board == null) throw new IllegalArgumentException("player and scoreboard required");
        return scoreboards.put(player, board);
    }
    public void removePlayer(UUID player) { scoreboards.remove(player); }
    public boolean registerShopEntity(Entity entity) {
        ensureOpen();
        if (entity == null || !worldName.equals(entity.getWorld().getName())) return false;
        return shopEntities.putIfAbsent(entity.getUniqueId(), entity) == null;
    }
    public boolean isShopEntity(UUID entityId) { return !closed && entityId != null && shopEntities.containsKey(entityId); }
    public void trackTask(BukkitTask task) {
        ensureOpen();
        if (task == null) throw new IllegalArgumentException("task required");
        tasks.add(task);
    }
    public void cancelTasks() { for (BukkitTask task : List.copyOf(tasks)) task.cancel(); tasks.clear(); }
    public void clearRoundEntities() {
        for (Entity entity : List.copyOf(shopEntities.values())) if (entity.isValid()) entity.remove();
        shopEntities.clear();
    }
    private void ensureOpen() { if (closed) throw new IllegalStateException("arena resources are closed"); }
    @Override public void close() {
        if (closed) return;
        closed = true;
        cancelTasks();
        scoreboards.clear();
        clearRoundEntities();
    }
}
