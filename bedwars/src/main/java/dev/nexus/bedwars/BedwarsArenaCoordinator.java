package dev.nexus.bedwars;

import org.bukkit.Bukkit;
import org.bukkit.World;

import java.io.IOException;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Owns the complete lifecycle of independently provisioned BedWars arenas.
 * All methods that touch Bukkit worlds must be called on Paper's main thread.
 */
public final class BedwarsArenaCoordinator {
    private final ArenaSessionAllocator allocator;
    private final MatchSessionRegistry sessions;

    public BedwarsArenaCoordinator(ArenaSessionAllocator allocator, MatchSessionRegistry sessions) {
        this.allocator = java.util.Objects.requireNonNull(allocator, "allocator");
        this.sessions = java.util.Objects.requireNonNull(sessions, "sessions");
    }

    public MatchSessionRegistry.Session create(String templateWorld, String matchId, int capacity,
                                                Collection<String> teamIds) throws IOException {
        requireMainThread();
        if (teamIds == null || teamIds.size() < 2) throw new IllegalArgumentException("at least two teams are required");
        MatchSessionRegistry.Session session = allocator.allocate(templateWorld, matchId, capacity);
        try {
            BedwarsMatchController controller = new BedwarsMatchController(matchId, teamIds);
            sessions.attachArenaRuntime(matchId, new BedwarsArenaRuntime(matchId, session.worldName(), controller));
            return session;
        } catch (RuntimeException failure) {
            if (!allocator.release(matchId)) failure.addSuppressed(new IllegalStateException("could not roll back arena " + matchId));
            throw failure;
        }
    }

    /** Adds a player to the least-populated team, with stable team-order tie breaking. */
    public boolean join(String matchId, UUID player) {
        requireMainThread();
        MatchSessionRegistry.Session session = sessions.get(matchId).orElse(null);
        if (session == null) return false;
        BedwarsMatchController controller = session.matchController().orElse(null);
        if (controller == null) return false;
        int teamCount = controller.state().teams().size();
        int derivedTeamCapacity = Math.max(1, (session.capacity() + teamCount - 1) / teamCount);
        return join(matchId, player, derivedTeamCapacity);
    }

    /** Joins a session and assigns a team atomically, rolling back the session index on failure. */
    public boolean join(String matchId, UUID player, int teamCapacity) {
        requireMainThread();
        if (player == null || teamCapacity < 1) return false;
        MatchSessionRegistry.Session session = sessions.get(matchId).orElse(null);
        if (session == null || session.arenaRuntime().isEmpty() || !sessions.join(matchId, player)) return false;
        try {
            if (!session.arenaRuntime().orElseThrow().join(player, teamCapacity)) {
                sessions.leave(player);
                return false;
            }
            return true;
        } catch (RuntimeException failure) {
            sessions.leave(player);
            throw failure;
        }
    }

    /**
     * Assigns a player to the first waiting arena that can accept them. Failed
     * team-capacity assignments are rolled back before trying the next arena.
     */
    public Optional<MatchSessionRegistry.Session> joinAvailable(UUID player) {
        requireMainThread();
        if (player == null || sessions.forPlayer(player).isPresent()) return Optional.empty();
        for (MatchSessionRegistry.Session candidate : sessions.sessions()) {
            if (candidate.state() != MatchSessionRegistry.State.WAITING || candidate.isFull()) continue;
            int teamCount = candidate.arenaRuntime().map(r -> r.controller().state().teams().size()).orElse(0);
            if (teamCount < 2) continue;
            int teamCapacity = Math.max(1, (candidate.capacity() + teamCount - 1) / teamCount);
            if (join(candidate.id(), player, teamCapacity)) return Optional.of(candidate);
        }
        return Optional.empty();
    }

    /** Stable snapshot of arenas currently accepting players. */
    public List<MatchSessionRegistry.Session> waitingArenas() {
        return sessions.sessions().stream()
                .filter(session -> session.state() == MatchSessionRegistry.State.WAITING && !session.isFull())
                .toList();
    }

    public boolean start(String matchId, int minimumPlayers) {
        requireMainThread();
        MatchSessionRegistry.Session session = sessions.get(matchId).orElse(null);
        if (session == null || !sessions.start(matchId, minimumPlayers)) return false;
        boolean controllerStarted;
        try {
            controllerStarted = session.matchController().map(BedwarsMatchController::start).orElse(false);
        } catch (RuntimeException failure) {
            sessions.cancelStart(matchId);
            throw failure;
        }
        if (controllerStarted && sessions.markPlaying(matchId)) return true;
        session.matchController().ifPresent(controller -> controller.state().stop());
        sessions.cancelStart(matchId);
        return false;
    }

    public boolean eliminate(String matchId, UUID player) {
        requireMainThread();
        return sessions.get(matchId).flatMap(MatchSessionRegistry.Session::matchController)
                .map(controller -> controller.eliminate(player)).orElse(false);
    }

    public boolean leave(UUID player) {
        requireMainThread();
        MatchSessionRegistry.Session session = sessions.forPlayer(player).orElse(null);
        if (session == null) return false;
        if (!session.contains(player)) return false;
        // Keep the registry authoritative: only mutate controller membership after
        // confirming this UUID belongs to this exact arena session.
        if (!sessions.leave(session.id(), player)) return false;
        session.arenaRuntime().ifPresent(runtime -> runtime.leave(player));
        return true;
    }

    public boolean finish(String matchId) {
        requireMainThread();
        MatchSessionRegistry.Session session = sessions.get(matchId).orElse(null);
        if (session == null || !sessions.beginEnding(matchId)) return false;
        session.matchController().ifPresent(controller -> controller.state().stop());
        return true;
    }

    /**
     * Releases only an empty, non-running arena. The allocator performs the
     * final world-player and filesystem checks before unregistering the session.
     */
    public boolean release(String matchId) {
        requireMainThread();
        MatchSessionRegistry.Session session = sessions.get(matchId).orElse(null);
        if (session == null || session.playerCount() != 0) return false;
        if (session.state() != MatchSessionRegistry.State.WAITING &&
                session.state() != MatchSessionRegistry.State.ENDING) return false;
        return allocator.release(matchId);
    }
    public Optional<MatchSessionRegistry.Session> forWorld(World world) {
        return world == null ? Optional.empty() : sessions.forWorld(world.getName());
    }
    public Optional<MatchSessionRegistry.Session> forPlayer(UUID player) { return sessions.forPlayer(player); }
    public List<MatchSessionRegistry.Session> sessions() { return List.copyOf(sessions.sessions()); }

    private static void requireMainThread() {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("BedWars arena lifecycle must run on the Paper main thread");
    }
}
