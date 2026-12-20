package dev.nexus.bedwars;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Match-owned BedWars runtime state. Each arena gets exactly one controller;
 * no mutable gameplay collection is shared with another arena. Bukkit event
 * handlers remain in the plugin and must resolve the controller by session.
 */
public final class BedwarsMatchController {
    public record BlockPosition(String world, int x, int y, int z) {
        public BlockPosition {
            if (world == null || !world.matches("[A-Za-z0-9_-]{1,64}"))
                throw new IllegalArgumentException("invalid block world");
        }
    }

    private final BedwarsMatchState state;
    private final Set<String> placedBlocks = new LinkedHashSet<>();

    public BedwarsMatchController(String matchId, Iterable<String> teamIds) {
        state = new BedwarsMatchState(matchId);
        if (teamIds == null) throw new IllegalArgumentException("team catalogue is required");
        for (String teamId : teamIds) state.addTeam(teamId);
        if (state.teams().size() < 2) throw new IllegalArgumentException("at least two teams are required");
    }

    public String matchId() { return state.matchId(); }
    public BedwarsMatchState state() { return state; }

    /** Assigns a player to the least-populated team, with deterministic tie-breaking. */
    public boolean join(UUID player) { return join(player, Integer.MAX_VALUE); }

    /** Assigns to the least-populated team without exceeding the configured team capacity. */
    public boolean join(UUID player, int teamCapacity) {
        if (player == null || teamCapacity < 1 || state.teamOf(player) != null || state.running()) return false;
        String team = state.teams().entrySet().stream()
                .filter(e -> e.getValue().members().size() < teamCapacity)
                .min(Comparator.comparingInt((Map.Entry<String, BedwarsMatchState.TeamSnapshot> e) -> e.getValue().members().size())
                        .thenComparing(Map.Entry::getKey))
                .map(Map.Entry::getKey).orElse(null);
        return team != null && state.assign(player, team);
    }

    public boolean start() {
        if (state.running() || state.teams().values().stream().mapToInt(t -> t.members().size()).sum() < 2
                || state.survivingTeamCount() < 2) return false;
        state.start();
        return true;
    }

    public boolean eliminate(UUID player) { return state.eliminate(player); }
    public boolean removePlayer(UUID player) { return state.removePlayer(player); }
    public boolean destroyBed(String teamId) { return state.destroyBed(teamId); }
    public boolean canRespawn(UUID player) { return state.canRespawn(player); }
    public boolean finished() { return state.isFinished(); }

    public boolean trackPlacedBlock(BlockPosition position) {
        if (position == null) throw new IllegalArgumentException("block position is required");
        return trackPlacedBlock(position.world() + ":" + position.x() + ":" + position.y() + ":" + position.z());
    }
    public boolean untrackPlacedBlock(BlockPosition position) {
        if (position == null) return false;
        return untrackPlacedBlock(position.world() + ":" + position.x() + ":" + position.y() + ":" + position.z());
    }
    public boolean trackPlacedBlock(String worldAndPositionKey) {
        if (worldAndPositionKey == null || worldAndPositionKey.isBlank()) throw new IllegalArgumentException("block key is required");
        if (!placedBlocks.add(worldAndPositionKey)) return false;
        state.trackPlacedBlock(worldAndPositionKey);
        return true;
    }
    public boolean untrackPlacedBlock(String worldAndPositionKey) {
        if (!placedBlocks.remove(worldAndPositionKey)) return false;
        state.untrackPlacedBlock(worldAndPositionKey);
        return true;
    }
    public Set<String> placedBlocks() { return Set.copyOf(placedBlocks); }

    /** Clears round-owned transient data while retaining this controller for reuse. */
    public void resetForNextRound() {
        state.resetForNextRound();
        placedBlocks.clear();
    }
}
