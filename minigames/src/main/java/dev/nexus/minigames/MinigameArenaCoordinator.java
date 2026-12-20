package dev.nexus.minigames;

import org.bukkit.Bukkit;
import org.bukkit.World;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Owns independently provisioned Spleef/TNT Run arenas on the single Paper server. */
public final class MinigameArenaCoordinator {
    private final ArenaSessionAllocator allocator;
    private final MatchSessionRegistry sessions;

    public MinigameArenaCoordinator(ArenaSessionAllocator allocator, MatchSessionRegistry sessions) {
        this.allocator = java.util.Objects.requireNonNull(allocator, "allocator");
        this.sessions = java.util.Objects.requireNonNull(sessions, "sessions");
    }

    public MatchSessionRegistry.Session create(String templateWorld, String matchId, int capacity,
                                                MinigameMatchState.Mode mode) throws IOException {
        requireMainThread();
        MatchSessionRegistry.Session session = allocator.allocate(templateWorld, matchId, capacity);
        try {
            sessions.attachMatchState(matchId, new MinigameMatchState(matchId, mode));
            return session;
        } catch (RuntimeException failure) {
            if (!allocator.release(matchId)) failure.addSuppressed(new IllegalStateException("could not roll back arena " + matchId));
            throw failure;
        }
    }

    public boolean join(String matchId, UUID player) {
        requireMainThread();
        MatchSessionRegistry.Session session = sessions.get(matchId).orElse(null);
        if (session == null || !sessions.join(matchId, player)) return false;
        if (session.matchState().orElseThrow().join(player)) return true;
        sessions.leave(player);
        return false;
    }

    public boolean start(String matchId, int minimumPlayers) {
        requireMainThread();
        MatchSessionRegistry.Session session = sessions.get(matchId).orElse(null);
        if (session == null || !sessions.start(matchId, minimumPlayers)) return false;
        try {
            session.matchState().orElseThrow().start();
            if (sessions.markPlaying(matchId)) return true;
        } catch (RuntimeException ignored) { /* Roll the reservation back below. */ }
        session.matchState().ifPresent(MinigameMatchState::stop);
        sessions.cancelStart(matchId);
        return false;
    }

    public boolean eliminate(String matchId, UUID player) {
        requireMainThread();
        return sessions.get(matchId).flatMap(MatchSessionRegistry.Session::matchState)
                .map(state -> state.eliminate(player)).orElse(false);
    }

    public boolean leave(UUID player) {
        requireMainThread();
        MatchSessionRegistry.Session session = sessions.forPlayer(player).orElse(null);
        if (session == null) return false;
        session.matchState().ifPresent(state -> state.leave(player));
        return sessions.leave(player);
    }

    public boolean finish(String matchId) {
        requireMainThread();
        MatchSessionRegistry.Session session = sessions.get(matchId).orElse(null);
        if (session == null || !sessions.beginEnding(matchId)) return false;
        session.matchState().ifPresent(MinigameMatchState::stop);
        return true;
    }

    public boolean release(String matchId) { requireMainThread(); return allocator.release(matchId); }
    public Optional<MatchSessionRegistry.Session> forWorld(World world) {
        return world == null ? Optional.empty() : sessions.forWorld(world.getName());
    }
    public Optional<MatchSessionRegistry.Session> forPlayer(UUID player) { return sessions.forPlayer(player); }
    public List<MatchSessionRegistry.Session> sessions() { return List.copyOf(sessions.sessions()); }

    private static void requireMainThread() {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Minigame arena lifecycle must run on the Paper main thread");
    }
}
