package dev.nexus.bedwars;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Mutable, arena-owned BedWars runtime data. One instance is attached to one
 * MatchSession; it deliberately contains no plugin-global Bukkit state.
 * Bukkit entities/tasks can be added by the Paper adapter without sharing
 * player/team bookkeeping between simultaneous arenas.
 */
public final class BedwarsArenaRuntime {
    private final String sessionId;
    private final String worldName;
    private final BedwarsMatchController controller;
    private final Map<UUID, String> teamByPlayer = new LinkedHashMap<>();
    private final Set<String> placedBlockKeys = new LinkedHashSet<>();
    private final Map<UUID, String> armorTiers = new LinkedHashMap<>();
    private final Map<UUID, CombatHit> lastHits = new LinkedHashMap<>();
    private BedwarsArenaResources resources;

    public record CombatHit(UUID attacker, long timestampMillis) {}

    public BedwarsArenaRuntime(String sessionId, String worldName, BedwarsMatchController controller) {
        if (sessionId == null || !sessionId.equalsIgnoreCase(controller == null ? null : controller.matchId()))
            throw new IllegalArgumentException("runtime and controller session IDs must match");
        if (worldName == null || !worldName.matches("[A-Za-z0-9_-]{1,64}"))
            throw new IllegalArgumentException("invalid arena world name");
        this.sessionId = sessionId;
        this.worldName = worldName;
        this.controller = java.util.Objects.requireNonNull(controller, "controller");
    }

    public String sessionId() { return sessionId; }
    public String worldName() { return worldName; }
    public BedwarsMatchController controller() { return controller; }
    public BedwarsArenaResources resources() { return resources; }
    public void attachResources(BedwarsArenaResources resources) {
        if (resources == null || !sessionId.equalsIgnoreCase(resources.sessionId()) || !worldName.equalsIgnoreCase(resources.worldName()))
            throw new IllegalArgumentException("arena resources must belong to this session and world");
        if (this.resources != null && this.resources != resources) throw new IllegalStateException("arena resources already attached");
        this.resources = resources;
    }
    public Map<UUID, String> teamAssignments() { return Map.copyOf(teamByPlayer); }
    public Set<UUID> players() { return Set.copyOf(teamByPlayer.keySet()); }
    public Set<String> placedBlockKeys() { return Set.copyOf(placedBlockKeys); }
    public String teamOf(UUID player) { return teamByPlayer.get(player); }
    public boolean contains(UUID player) { return player != null && teamByPlayer.containsKey(player); }
    public void setArmorTier(UUID player, String tier) {
        if (!contains(player)) throw new IllegalArgumentException("player is not in this arena");
        if (tier == null || tier.isBlank()) armorTiers.remove(player); else armorTiers.put(player, tier);
    }
    public String armorTier(UUID player) { return armorTiers.get(player); }
    public void recordHit(UUID victim, UUID attacker, long timestampMillis) {
        if (contains(victim) && contains(attacker) && !victim.equals(attacker))
            lastHits.put(victim, new CombatHit(attacker, timestampMillis));
    }
    public CombatHit consumeHit(UUID victim) { return lastHits.remove(victim); }
    public void clearCombat(UUID player) { lastHits.remove(player); armorTiers.remove(player); }

    public boolean join(UUID player, int teamCapacity) {
        if (player == null || teamByPlayer.containsKey(player)) return false;
        if (!controller.join(player, teamCapacity)) return false;
        String team = controller.state().teamOf(player);
        if (team == null) {
            controller.removePlayer(player);
            return false;
        }
        teamByPlayer.put(player, team);
        return true;
    }

    public boolean leave(UUID player) {
        if (player == null || !teamByPlayer.containsKey(player)) return false;
        if (!controller.removePlayer(player)) return false;
        teamByPlayer.remove(player);
        clearCombat(player);
        return true;
    }

    public boolean eliminate(UUID player) { return teamByPlayer.containsKey(player) && controller.eliminate(player); }
    public boolean canRespawn(UUID player) { return teamByPlayer.containsKey(player) && controller.canRespawn(player); }

    public boolean trackPlacedBlock(String key) {
        if (key == null || key.isBlank() || !placedBlockKeys.add(key)) return false;
        controller.trackPlacedBlock(key);
        return true;
    }

    public boolean untrackPlacedBlock(String key) {
        if (!placedBlockKeys.remove(key)) return false;
        controller.untrackPlacedBlock(key);
        return true;
    }

    /** Reset round data only after the owning match has finished. */
    public void resetForNextRound() {
        if (controller.state().running()) throw new IllegalStateException("cannot reset a running arena");
        if (resources != null) resources.close();
        resources = null;
        teamByPlayer.clear();
        armorTiers.clear();
        lastHits.clear();
        placedBlockKeys.clear();
        controller.resetForNextRound();
    }
}
