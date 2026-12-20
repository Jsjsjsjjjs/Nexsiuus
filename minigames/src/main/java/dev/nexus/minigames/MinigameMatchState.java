package dev.nexus.minigames;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Pure per-match Spleef/TNT Run state; Bukkit block changes remain the arena adapter's responsibility. */
public final class MinigameMatchState {
    public enum Mode { SPLEEF, TNT_RUN }
    private final String matchId;
    private final Mode mode;
    private final Set<UUID> participants = new LinkedHashSet<>();
    private final Set<UUID> alive = new LinkedHashSet<>();
    private final Set<String> pendingFloorBlocks = new LinkedHashSet<>();
    private boolean running;
    public MinigameMatchState(String matchId, Mode mode) {
        if (matchId == null || !matchId.trim().matches("[A-Za-z0-9_-]{1,64}")) throw new IllegalArgumentException("invalid match id");
        this.matchId = matchId.trim(); this.mode = java.util.Objects.requireNonNull(mode, "mode");
    }
    public String matchId() { return matchId; }
    public Mode mode() { return mode; }
    public boolean running() { return running; }
    public void start() { if (running || participants.size() < 2) throw new IllegalStateException("match cannot start"); running = true; }
    public void stop() { running = false; }
    public boolean join(UUID player) { if (player == null || running) return false; boolean added = participants.add(player); if (added) alive.add(player); return added; }
    public boolean eliminate(UUID player) { return running && alive.remove(player); }
    public boolean leave(UUID player) { alive.remove(player); return participants.remove(player); }
    public boolean isAlive(UUID player) { return alive.contains(player); }
    public int aliveCount() { return alive.size(); }
    public Set<UUID> participants() { return Collections.unmodifiableSet(new LinkedHashSet<>(participants)); }
    public Set<UUID> alivePlayers() { return Collections.unmodifiableSet(new LinkedHashSet<>(alive)); }
    public boolean queueFloorBlock(String worldAndPositionKey) { if (worldAndPositionKey == null || worldAndPositionKey.isBlank()) throw new IllegalArgumentException("block key required"); return pendingFloorBlocks.add(worldAndPositionKey); }
    public boolean consumeFloorBlock(String worldAndPositionKey) { return pendingFloorBlocks.remove(worldAndPositionKey); }
    public Set<String> pendingFloorBlocks() { return Collections.unmodifiableSet(new LinkedHashSet<>(pendingFloorBlocks)); }
    /** Clears all round-owned player and block state so a fresh queue can form. */
    public void resetForNextRound() {
        running = false;
        participants.clear();
        alive.clear();
        pendingFloorBlocks.clear();
    }
    /** Backwards-compatible alias retained for callers that only need to reset the alive set. */
    public void clearRoundState() { alive.clear(); alive.addAll(participants); pendingFloorBlocks.clear(); running = false; }
}
