package dev.nexus.minigames;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.HashMap;

/** Owns the mutable Bukkit resources for one minigame arena session. Main-thread confined. */
public final class MinigameArenaRuntime {
    private final String sessionId;
    private World world;
    private Location waiting;
    private final List<Location> spawns = new ArrayList<>();
    private final Set<Material> floor = EnumSet.noneOf(Material.class);
    private final Set<UUID> players = new LinkedHashSet<>();
    private final Set<UUID> alive = new HashSet<>();
    private final Set<Block> pending = new HashSet<>();
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private final Map<UUID, Scoreboard> originalBoards = new HashMap<>();
    private final Set<BukkitTask> tasks = new HashSet<>();
    private final Set<Entity> entities = new HashSet<>();
    private boolean closed;

    public MinigameArenaRuntime(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) throw new IllegalArgumentException("sessionId is required");
        this.sessionId = sessionId;
    }
    public String sessionId() { return sessionId; }
    public boolean isClosed() { return closed; }
    public World world() { return world; }
    public void world(World value) { world = value; }
    public Location waiting() { return waiting == null ? null : waiting.clone(); }
    public void waiting(Location value) { waiting = value == null ? null : value.clone(); }
    public List<Location> spawns() { return spawns; }
    public Set<Material> floor() { return floor; }
    public Set<UUID> players() { return players; }
    public Set<UUID> alive() { return alive; }
    public Set<Block> pending() { return pending; }
    public Map<UUID, Scoreboard> boards() { return boards; }
    public void captureOriginalBoard(Player player) {
        if (closed) throw new IllegalStateException("arena runtime is closed");
        if (player != null) originalBoards.putIfAbsent(player.getUniqueId(), player.getScoreboard());
    }
    public void releaseBoard(Player player) {
        if (player == null) return;
        Scoreboard original = originalBoards.remove(player.getUniqueId());
        Scoreboard owned = boards.remove(player.getUniqueId());
        if (original != null && owned != null && player.getScoreboard() == owned) player.setScoreboard(original);
    }
    public void track(BukkitTask task) {
        if (task == null) return;
        if (closed) { task.cancel(); return; }
        tasks.add(task);
    }
    public void completed(BukkitTask task) { tasks.remove(task); }
    public void track(Entity entity) {
        if (entity == null) return;
        if (closed) { if (entity.isValid()) entity.remove(); return; }
        entities.add(entity);
    }
    public void cleanup() {
        if (closed) return;
        closed = true;
        for (BukkitTask task : Set.copyOf(tasks)) task.cancel();
        tasks.clear();
        for (Entity entity : Set.copyOf(entities)) if (entity.isValid()) entity.remove();
        entities.clear();
        for (Map.Entry<UUID, Scoreboard> entry : new HashMap<>(boards).entrySet()) {
            Player player = org.bukkit.Bukkit.getPlayer(entry.getKey());
            Scoreboard original = originalBoards.get(entry.getKey());
            if (player != null && original != null && player.getScoreboard() == entry.getValue()) player.setScoreboard(original);
            Scoreboard board = entry.getValue();
            for (org.bukkit.scoreboard.Team team : board.getTeams()) team.unregister();
            for (org.bukkit.scoreboard.Objective objective : board.getObjectives()) objective.unregister();
        }
        boards.clear(); originalBoards.clear(); pending.clear(); alive.clear(); players.clear();
    }
}
