package dev.nexus.bedwars;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Thread-confined registry. Bukkit world/entity operations remain on Paper's main thread. */
public final class MatchSessionRegistry {
    public enum State { WAITING, STARTING, PLAYING, ENDING, CLOSED }

    public static final class Session {
        private final String id;
        private final String worldName;
        private final int capacity;
        private final Set<UUID> participants = new LinkedHashSet<>();
        private State state = State.WAITING;
        private BedwarsMatchState matchState;
        private BedwarsMatchController matchController;
        private BedwarsArenaRuntime arenaRuntime;

        private Session(String id, String worldName, int capacity) {
            this.id = id; this.worldName = worldName; this.capacity = capacity;
        }
        public String id() { return id; }
        public String worldName() { return worldName; }
        public int capacity() { return capacity; }
        public State state() { return state; }
        public int playerCount() { return participants.size(); }
        /** Returns the gameplay state owned exclusively by this session, if attached. */
        public java.util.Optional<BedwarsMatchState> matchState() {
            return java.util.Optional.ofNullable(matchController == null ? matchState : matchController.state());
        }
        /** Returns the full arena-owned BedWars controller when this is a BedWars session. */
        public java.util.Optional<BedwarsMatchController> matchController() { return java.util.Optional.ofNullable(matchController); }
        /** Returns the isolated mutable runtime owned by this arena session. */
        public java.util.Optional<BedwarsArenaRuntime> arenaRuntime() { return java.util.Optional.ofNullable(arenaRuntime); }
        private void attachMatchState(BedwarsMatchState value) {
            if (state != State.WAITING) throw new IllegalStateException("gameplay state must be attached before start");
            if (value == null || !id.equals(value.matchId())) throw new IllegalArgumentException("match state ID must match session ID");
            if (matchState != null || matchController != null) throw new IllegalStateException("gameplay state already attached");
            matchState = value;
        }
        private void attachMatchController(BedwarsMatchController value) {
            if (state != State.WAITING) throw new IllegalStateException("gameplay controller must be attached before start");
            if (value == null || !id.equals(value.matchId())) throw new IllegalArgumentException("controller ID must match session ID");
            if (matchState != null || matchController != null) throw new IllegalStateException("gameplay state already attached");
            matchController = value;
        }
        private void attachArenaRuntime(BedwarsArenaRuntime value) {
            if (state != State.WAITING) throw new IllegalStateException("arena runtime must be attached before start");
            if (value == null || !id.equalsIgnoreCase(value.sessionId()) || !worldName.equalsIgnoreCase(value.worldName()))
                throw new IllegalArgumentException("runtime must match session ID and world");
            if (matchController != null && matchController != value.controller())
                throw new IllegalStateException("runtime controller does not match session controller");
            if (arenaRuntime != null) throw new IllegalStateException("arena runtime already attached");
            matchController = value.controller();
            arenaRuntime = value;
        }
        public boolean contains(UUID player) { return participants.contains(player); }
        public Set<UUID> participants() { return Collections.unmodifiableSet(new LinkedHashSet<>(participants)); }
        public boolean isFull() { return participants.size() >= capacity; }
        private boolean add(UUID player) {
            if (player == null || state != State.WAITING || isFull()) return false;
            return participants.add(player);
        }
        private boolean remove(UUID player) { return participants.remove(player); }
        public void transition(State next) {
            if (next == null || !allowed(state, next))
                throw new IllegalStateException("Illegal match transition: " + state + " -> " + next);
            state = next;
        }
        private static boolean allowed(State from, State to) {
            return switch (from) {
                case WAITING -> to == State.STARTING || to == State.CLOSED;
                case STARTING -> to == State.WAITING || to == State.PLAYING || to == State.CLOSED;
                case PLAYING -> to == State.ENDING;
                case ENDING -> to == State.CLOSED;
                case CLOSED -> false;
            };
        }
    }

    private final Map<String, Session> sessions = new LinkedHashMap<>();
    private final Map<String, String> worldSessions = new LinkedHashMap<>();
    private final Map<UUID, String> playerSessions = new LinkedHashMap<>();

    public Session create(String id, String worldName, int capacity) {
        requireToken(id, "session id"); requireToken(worldName, "world name");
        id = id.trim();
        worldName = worldName.trim();
        if (capacity < 1) throw new IllegalArgumentException("capacity must be positive");
        String idKey = normalize(id);
        String worldKey = normalize(worldName);
        if (sessions.containsKey(idKey)) throw new IllegalArgumentException("duplicate session id: " + id);
        if (worldSessions.containsKey(worldKey))
            throw new IllegalArgumentException("world already assigned to a session: " + worldName);
        Session session = new Session(id, worldName, capacity);
        sessions.put(idKey, session);
        worldSessions.put(worldKey, idKey);
        return session;
    }

    /** Binds one isolated gameplay state object to its owning arena session. */
    public void attachMatchState(String sessionId, BedwarsMatchState matchState) {
        requireSession(sessionId).attachMatchState(matchState);
    }

    /** Binds the full per-arena BedWars controller to its session. */
    public void attachMatchController(String sessionId, BedwarsMatchController controller) {
        requireSession(sessionId).attachMatchController(controller);
    }

    /** Attaches the complete isolated BedWars runtime to its owning session. */
    public void attachArenaRuntime(String sessionId, BedwarsArenaRuntime runtime) {
        requireSession(sessionId).attachArenaRuntime(runtime);
    }

    /** Joins the first waiting session with capacity, preserving insertion order. */
    public Optional<Session> joinAvailable(UUID player) {
        if (player == null || playerSessions.containsKey(player)) return Optional.empty();
        for (Session session : sessions.values()) {
            if (session.add(player)) {
                playerSessions.put(player, session.id());
                return Optional.of(session);
            }
        }
        return Optional.empty();
    }

    public boolean join(String sessionId, UUID player) {
        Session session = requireSession(sessionId);
        if (player == null || playerSessions.containsKey(player) || !session.add(player)) return false;
        playerSessions.put(player, session.id()); return true;
    }

    /** Starts a waiting session only when the requested minimum is satisfied. */
    public boolean start(String sessionId, int minimumPlayers) {
        if (minimumPlayers < 1) throw new IllegalArgumentException("minimumPlayers must be positive");
        Session session = requireSession(sessionId);
        if (session.state() != State.WAITING || session.playerCount() < minimumPlayers) return false;
        session.transition(State.STARTING);
        return true;
    }

    /** Cancels a countdown/start reservation and returns the session to the joinable queue. */
    public boolean cancelStart(String sessionId) {
        Session session = requireSession(sessionId);
        if (session.state() != State.STARTING) return false;
        session.transition(State.WAITING);
        return true;
    }

    public boolean markPlaying(String sessionId) {
        Session session = requireSession(sessionId);
        if (session.state() != State.STARTING) return false;
        session.transition(State.PLAYING);
        return true;
    }

    public boolean beginEnding(String sessionId) {
        Session session = requireSession(sessionId);
        if (session.state() != State.PLAYING) return false;
        session.transition(State.ENDING);
        return true;
    }
    /** Removes a participant from the exact owning session without risking index drift. */
    public boolean leave(UUID player) {
        if (player == null) return false;
        String id = playerSessions.get(player);
        if (id == null) return false;
        Session session = sessions.get(normalize(id));
        if (session == null || !session.contains(player))
            throw new IllegalStateException("player/session index is inconsistent for " + player);
        if (!session.remove(player)) return false;
        playerSessions.remove(player);
        return true;
    }

    /** Session-scoped leave used by arena runtimes to reject stale cross-arena requests. */
    public boolean leave(String sessionId, UUID player) {
        if (sessionId == null || player == null) return false;
        Session session = sessions.get(normalize(sessionId));
        if (session == null || !session.contains(player)) return false;
        String indexedSession = playerSessions.get(player);
        if (indexedSession == null || !normalize(sessionId).equals(normalize(indexedSession)))
            throw new IllegalStateException("player/session index is inconsistent for " + player);
        if (!session.remove(player)) return false;
        playerSessions.remove(player);
        return true;
    }
    public Optional<Session> forPlayer(UUID player) {
        String id = playerSessions.get(player);
        return Optional.ofNullable(id == null ? null : sessions.get(normalize(id)));
    }
    public Optional<Session> get(String id) {
        if (id == null) return Optional.empty();
        return Optional.ofNullable(sessions.get(normalize(id)));
    }
    /** Resolves an arena session from its unique world name for event routing. */
    public Optional<Session> forWorld(String worldName) {
        if (worldName == null || worldName.isBlank()) return Optional.empty();
        String id = worldSessions.get(normalize(worldName));
        return Optional.ofNullable(id == null ? null : sessions.get(id));
    }
    /** Returns a stable snapshot of sessions in creation order. */
    public List<Session> sessions() { return List.copyOf(sessions.values()); }

    /** Closes every session safely; useful during plugin disable/reload. */
    public void closeAll() {
        for (String id : List.copyOf(sessions.keySet())) close(id);
        assertConsistent();
    }

    /** Throws if any session, world, or player index has drifted out of sync. */
    public void assertConsistent() {
        if (sessions.size() != worldSessions.size())
            throw new IllegalStateException("session/world index size mismatch");
        for (Map.Entry<String, Session> entry : sessions.entrySet()) {
            Session session = entry.getValue();
            if (!entry.getKey().equals(normalize(session.id())) ||
                    !entry.getKey().equals(worldSessions.get(normalize(session.worldName()))))
                throw new IllegalStateException("session/world index mismatch: " + session.id());
            for (UUID player : session.participants())
                if (!session.id().equals(playerSessions.get(player)))
                    throw new IllegalStateException("session/player index mismatch: " + player);
        }
        for (Map.Entry<UUID, String> entry : playerSessions.entrySet()) {
            Session session = sessions.get(normalize(entry.getValue()));
            if (session == null || !session.contains(entry.getKey()))
                throw new IllegalStateException("orphan player index: " + entry.getKey());
        }
    }
    /**
     * Closes a session from any live lifecycle state and atomically removes its
     * player index entries. A running match is first moved through ENDING so
     * lifecycle observers never see PLAYING -> CLOSED as a skipped transition.
     */
    public void close(String id) {
        Session session = requireSession(id);
        if (session.state == State.PLAYING) session.transition(State.ENDING);
        if (session.state != State.CLOSED) session.transition(State.CLOSED);
        session.matchState().ifPresent(BedwarsMatchState::stop);
        for (UUID player : session.participants) playerSessions.remove(player);
        session.participants.clear();
        sessions.remove(normalize(id));
        worldSessions.remove(normalize(session.worldName));
    }
    private Session requireSession(String id) {
        if (id == null) throw new IllegalArgumentException("session id is required");
        Session session = sessions.get(normalize(id));
        if (session == null) throw new IllegalArgumentException("unknown session: " + id);
        return session;
    }
    private static String normalize(String value) {
        return value.trim().toLowerCase(java.util.Locale.ROOT);
    }
    private static void requireToken(String value, String label) {
        if (value == null || !value.trim().matches("[A-Za-z0-9_-]{1,64}"))
            throw new IllegalArgumentException("invalid " + label);
    }
}
