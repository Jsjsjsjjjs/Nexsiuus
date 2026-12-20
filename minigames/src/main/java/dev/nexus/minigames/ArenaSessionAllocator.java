package dev.nexus.minigames;

import org.bukkit.Bukkit;
import org.bukkit.World;

import java.io.IOException;
import java.util.Optional;

/** Coordinates isolated Paper worlds with the module's session registry. Main-thread only. */
public final class ArenaSessionAllocator {
    private final ArenaWorldManager worlds;
    private final MatchSessionRegistry sessions;

    public ArenaSessionAllocator(ArenaWorldManager worlds, MatchSessionRegistry sessions) {
        if (worlds == null || sessions == null) throw new IllegalArgumentException("world manager and registry are required");
        this.worlds = worlds;
        this.sessions = sessions;
    }

    /** Provisions the world first, then publishes the session; failed publication unloads the world. */
    public MatchSessionRegistry.Session allocate(String templateName, String matchId, int capacity) throws IOException {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("arena allocation must run on the Paper main thread");
        World world = worlds.createInstance(templateName, matchId);
        try {
            return sessions.create(matchId, world.getName(), capacity);
        } catch (RuntimeException ex) {
            if (worlds.unloadInstance(world)) {
                try {
                    if (!worlds.deleteInstance(world.getName()))
                        ex.addSuppressed(new IllegalStateException("could not delete arena after session publication failed: " + world.getName()));
                } catch (IOException cleanup) { ex.addSuppressed(cleanup); }
            } else {
                ex.addSuppressed(new IllegalStateException("could not unload arena after session publication failed: " + world.getName()));
            }
            throw ex;
        }
    }

    /** Closes and unloads an empty session. Occupied worlds remain registered and untouched. */
    public boolean release(String matchId) {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("arena release must run on the Paper main thread");
        Optional<MatchSessionRegistry.Session> found = sessions.get(matchId);
        if (found.isEmpty()) return false;
        MatchSessionRegistry.Session session = found.get();
        // Never recycle a world while the registry still considers it an active
        // match or while UUID participants remain assigned to it. Players may
        // have been teleported out before the registry is cleaned up, so checking
        // only World#getPlayers() is not sufficient.
        if (session.playerCount() != 0 ||
                (session.state() != MatchSessionRegistry.State.WAITING &&
                 session.state() != MatchSessionRegistry.State.ENDING)) return false;
        World world = Bukkit.getWorld(session.worldName());
        if (world != null) {
            if (!world.getPlayers().isEmpty() || !worlds.unloadInstance(world)) return false;
        }
        try {
            if (!worlds.deleteInstance(session.worldName())) return false;
        } catch (IOException ex) {
            pluginLogger("Could not delete released arena " + session.worldName() + ": " + ex.getMessage());
            return false;
        }
        sessions.close(matchId);
        return true;
    }

    private static void pluginLogger(String message) { Bukkit.getLogger().warning(message); }

    public MatchSessionRegistry registry() { return sessions; }
}
