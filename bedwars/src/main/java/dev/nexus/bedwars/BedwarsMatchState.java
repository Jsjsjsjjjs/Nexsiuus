package dev.nexus.bedwars;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Pure per-match BedWars state. Bukkit objects/events must be handled by the owning match on the server thread. */
public final class BedwarsMatchState {
    public record TeamSnapshot(String id, boolean bedAlive, Set<UUID> members, Set<UUID> alive) { }
    private static final class Team {
        boolean bedAlive = true;
        final Set<UUID> members = new LinkedHashSet<>();
        final Set<UUID> alive = new LinkedHashSet<>();
    }
    private final String matchId;
    private final Map<String, Team> teams = new LinkedHashMap<>();
    private final Map<UUID, String> playerTeams = new LinkedHashMap<>();
    private final Map<UUID, Integer> armorTiers = new LinkedHashMap<>();
    private final Set<String> placedBlocks = new LinkedHashSet<>();
    private boolean running;

    public BedwarsMatchState(String matchId) {
        if (matchId == null || !matchId.trim().matches("[A-Za-z0-9_-]{1,64}")) throw new IllegalArgumentException("invalid match id");
        this.matchId = matchId.trim();
    }
    public String matchId() { return matchId; }
    public boolean running() { return running; }
    public void start() { if (running) throw new IllegalStateException("match already running"); running = true; }
    public void stop() { running = false; }
    /** Resets transient match data while retaining the configured team catalogue and match ID. */
    public void resetForNextRound() {
        running = false;
        playerTeams.clear();
        armorTiers.clear();
        placedBlocks.clear();
        for (Team team : teams.values()) {
            team.bedAlive = true;
            team.members.clear();
            team.alive.clear();
        }
    }
    public void addTeam(String id) {
        String key = key(id); if (teams.putIfAbsent(key, new Team()) != null) throw new IllegalArgumentException("duplicate team: " + id);
    }
    public boolean assign(UUID player, String teamId) {
        if (player == null || playerTeams.containsKey(player)) return false;
        Team team = team(teamId); team.members.add(player); team.alive.add(player); playerTeams.put(player, key(teamId)); return true;
    }
    /** A player may return after a normal death only while their team's bed remains. */
    public boolean canRespawn(UUID player) {
        String id = playerTeams.get(player);
        if (id == null) return false;
        Team team = teams.get(id);
        // A bed only permits ordinary respawns for players who are still alive
        // in the match. Final elimination removes the player from alive while
        // deliberately retaining their roster entry for spectator/team display.
        return team != null && team.bedAlive && team.members.contains(player) && team.alive.contains(player);
    }
    /** Final elimination removes the player from the team's alive set, not its roster. */
    public boolean eliminate(UUID player) {
        String id = playerTeams.get(player);
        return id != null && teams.get(id).alive.remove(player);
    }
    public boolean teamEliminated(String teamId) { return team(teamId).alive.isEmpty(); }
    /** Returns the sole surviving team ID, or empty when zero/multiple teams remain. */
    public java.util.Optional<String> winnerTeam() {
        String winner = null;
        for (Map.Entry<String, Team> entry : teams.entrySet()) {
            if (entry.getValue().alive.isEmpty()) continue;
            if (winner != null) return java.util.Optional.empty();
            winner = entry.getKey();
        }
        return java.util.Optional.ofNullable(winner);
    }
    /** Number of teams with at least one player still alive in this match. */
    public int survivingTeamCount() {
        int surviving = 0;
        for (Team team : teams.values()) if (!team.alive.isEmpty()) surviving++;
        return surviving;
    }
    /** A match is decided only when exactly one team remains; zero survivors is a draw/abort. */
    public boolean isFinished() {
        return survivingTeamCount() == 1;
    }
    public boolean removePlayer(UUID player) {
        String id = playerTeams.remove(player); armorTiers.remove(player);
        if (id == null) return false; Team team = teams.get(id); team.members.remove(player); team.alive.remove(player); return true;
    }
    public boolean destroyBed(String teamId) {
        Team t = team(teamId);
        if (!t.bedAlive) return false;
        t.bedAlive = false;
        return true;
    }
    public boolean bedAlive(String teamId) { return team(teamId).bedAlive; }
    public int aliveCount(String teamId) { return team(teamId).alive.size(); }
    public String teamOf(UUID player) { return playerTeams.get(player); }
    public void setArmorTier(UUID player, int tier) { if (!playerTeams.containsKey(player) || tier < 0) throw new IllegalArgumentException("unknown player or negative tier"); armorTiers.put(player, tier); }
    public int armorTier(UUID player) { return armorTiers.getOrDefault(player, 0); }
    public boolean trackPlacedBlock(String worldAndPositionKey) { if (worldAndPositionKey == null || worldAndPositionKey.isBlank()) throw new IllegalArgumentException("block key required"); return placedBlocks.add(worldAndPositionKey); }
    public boolean untrackPlacedBlock(String worldAndPositionKey) { return placedBlocks.remove(worldAndPositionKey); }
    public Set<String> placedBlocks() { return Collections.unmodifiableSet(new LinkedHashSet<>(placedBlocks)); }
    public Map<String, TeamSnapshot> teams() {
        Map<String, TeamSnapshot> copy = new LinkedHashMap<>();
        teams.forEach((id,t) -> copy.put(id, new TeamSnapshot(id,t.bedAlive,Set.copyOf(t.members),Set.copyOf(t.alive))));
        return Collections.unmodifiableMap(copy);
    }
    private Team team(String id) { Team t = teams.get(key(id)); if (t == null) throw new IllegalArgumentException("unknown team: " + id); return t; }
    private static String key(String id) { if (id == null || !id.trim().matches("[A-Za-z0-9_-]{1,32}")) throw new IllegalArgumentException("invalid team id"); return id.trim().toLowerCase(java.util.Locale.ROOT); }
}
