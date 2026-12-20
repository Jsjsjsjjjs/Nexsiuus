package dev.nexus.minigames;

import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Spleef and TNT Run. One game per server instance, chosen with "game:" in config.yml. */
public final class Minigames extends JavaPlugin implements Listener, CommandExecutor {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private String gameWorldName;
    private String templateWorldName;

    private enum State { WAITING, STARTING, PLAYING, ENDING }

    private State state = State.WAITING;
    private MinigameMatchState gameplayState;
    private Instant matchStartedAt;
    private World world;
    private MinigameArenaRuntime arenaRuntime;
    private ArenaWorldManager arenaWorldManager;
    private ArenaSessionAllocator arenaSessionAllocator;
    private MatchSessionRegistry matchSessionRegistry;
    private String activeSessionId;
    private String game;
    private List<Location> spawns;
    private Set<Material> floor;
    private Set<UUID> players;
    private Set<UUID> alive;
    private Set<Block> pending;
    private Map<UUID, Scoreboard> boards;
    private BukkitRunnable countdownTask;
    private int countdownLeft;

    private Location waiting() { return arenaRuntime == null ? null : arenaRuntime.waiting(); }

    @Override
    public void onDisable() {
        if (countdownTask != null) countdownTask.cancel();
        if (arenaRuntime != null) arenaRuntime.cleanup();
        if (matchSessionRegistry != null) matchSessionRegistry.closeAll();
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        gameWorldName = getConfig().getString("game-world", "mg-game").trim();
        if (!gameWorldName.matches("[A-Za-z0-9_-]{1,64}")) {
            getLogger().severe("Invalid game-world name. Use 1-64 letters, numbers, '_' or '-'.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        templateWorldName = getConfig().getString("template-world", "minigame-template").trim();
        if (!resolveTemplateFromRuntimeRegistry()) return;
        if (!templateWorldName.matches("[A-Za-z0-9_-]{1,64}") || templateWorldName.equals(gameWorldName)) {
            getLogger().severe("Invalid template-world name, or it matches game-world. Use distinct simple folder names.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (!getConfig().getBoolean("single-server-mode", false)) getServer().getMessenger().registerOutgoingPluginChannel(this, "BungeeCord");
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("mgstart").setExecutor(this);
        getCommand("mgjoin").setExecutor(this);
        game = getConfig().getString("game", "spleef").toLowerCase(java.util.Locale.ROOT);
        if (!game.equals("spleef") && !game.equals("tntrun")) {
            getLogger().severe("Invalid game '" + game + "'. Expected 'spleef' or 'tntrun'.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        setupWorld();
        if (!isEnabled() || world == null) return;
        arenaRuntime = new MinigameArenaRuntime(getConfig().getString("match-api.match-id", "minigames-default").trim().isEmpty() ? "minigames-default" : getConfig().getString("match-api.match-id", "minigames-default").trim());
        arenaRuntime.world(world);
        spawns = arenaRuntime.spawns(); floor = arenaRuntime.floor(); players = arenaRuntime.players();
        alive = arenaRuntime.alive(); pending = arenaRuntime.pending(); boards = arenaRuntime.boards();
        Location waiting = loc(getConfig().getString("waiting-spawn"));
        if (waiting == null) waiting = world.getSpawnLocation();
        arenaRuntime.waiting(waiting);
        for (String s : getConfig().getStringList("spawns")) {
            Location l = loc(s);
            if (l != null) spawns.add(l);
        }
        if (spawns.isEmpty()) spawns.add(waiting);
        if (getConfig().getInt("min-players", 2) < 2 || getConfig().getInt("max-players", 16) < getConfig().getInt("min-players", 2)) {
            getLogger().severe("Invalid player limits: require min-players >= 2 and max-players >= min-players.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        for (String s : getConfig().getStringList("floor-blocks")) {
            Material m = Material.matchMaterial(s);
            if (m != null) floor.add(m);
        }
        String configuredMatchId = getConfig().getString("match-api.match-id", "").trim().isEmpty() ? "minigames-default" : getConfig().getString("match-api.match-id", "minigames-default").trim();
        try {
            MinigameMatchState.Mode mode = game.equals("spleef") ? MinigameMatchState.Mode.SPLEEF : MinigameMatchState.Mode.TNT_RUN;
            gameplayState = new MinigameMatchState(configuredMatchId, mode);
        } catch (IllegalArgumentException ex) {
            getLogger().severe("Invalid Minigames match state configuration: " + ex.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        try {
            activeSessionId = configuredMatchId;
            matchSessionRegistry.create(activeSessionId, world.getName(), getConfig().getInt("max-players", 16));
            matchSessionRegistry.attachMatchState(activeSessionId, gameplayState);
        } catch (RuntimeException ex) {
            getLogger().severe("Could not register active minigame session: " + ex.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (floor.isEmpty()) {
            getLogger().severe("No valid floor-blocks configured. Add valid block materials for this minigame.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        startMatchHeartbeat();
        arenaRuntime.track(new BukkitRunnable() {
            @Override public void run() { refreshBoards(); }
        }.runTaskTimer(this, 20L, 20L));
    }

    // Publishes this single-match backend to the NEXUS website registry.
    // Network I/O runs asynchronously; Bukkit state is snapshotted on the server thread.
    private static String jsonEscape(String value) {
        StringBuilder out = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '"' -> out.append("\\\"");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> { if (c < 0x20) out.append(String.format("\\u%04x", (int)c)); else out.append(c); }
            }
        }
        return out.toString();
    }

    private void startMatchHeartbeat() {
        String endpoint = getConfig().getString("match-api.url", "").trim();
        String secret = getConfig().getString("match-api.key", "").trim();
        if (endpoint.isEmpty() || secret.length() < 24) {
            getLogger().info("Live match publishing disabled: configure match-api.url and a 24+ character match-api.key.");
            return;
        }
        String backend = getConfig().getString("match-api.backend", "").trim();
        String matchId = getConfig().getString("match-api.match-id", "").trim();
        String mapName = getConfig().getString("map-name", "unassigned").trim();
        String mode = String.valueOf(game).toLowerCase(java.util.Locale.ROOT);
        if (!backend.matches("[A-Za-z0-9_-]{2,64}") || !matchId.matches("[A-Za-z0-9_-]{3,64}")
                || !mode.matches("[a-z0-9_-]{2,32}") || mapName.length() > 64) {
            getLogger().warning("Live match publishing disabled: invalid backend, match-id, mode, or map-name.");
            return;
        }
        final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
        final URI uri;
        try { uri = URI.create(endpoint.replaceAll("/+$", "") + "/api/internal/matches/heartbeat"); }
        catch (IllegalArgumentException ex) { getLogger().warning("Invalid match-api.url: " + ex.getMessage()); return; }
        arenaRuntime.track(new BukkitRunnable() {
            @Override public void run() {
                String lifecycle = state.name();
                if (lifecycle.equals("ENDING")) lifecycle = "ENDING";
                String body = "{\"matchId\":\"" + jsonEscape(matchId) + "\",\"game\":\"minigames\""
                        + ",\"mode\":\"" + jsonEscape(mode) + "\",\"backend\":\"" + jsonEscape(backend)
                        + "\",\"mapName\":\"" + jsonEscape(mapName) + "\",\"state\":\"" + lifecycle
                        + "\",\"players\":" + players.size() + ",\"maxPlayers\":" + getConfig().getInt("max-players", 16)
                        + ",\"startedAt\":" + (matchStartedAt == null ? "null" : "\"" + matchStartedAt.toString() + "\"") + "}";
                HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(6))
                        .header("Authorization", "Bearer " + secret).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build();
                client.sendAsync(request, HttpResponse.BodyHandlers.discarding()).thenAccept(response -> {
                    if (response.statusCode() >= 400) getLogger().warning("Match heartbeat rejected with HTTP " + response.statusCode());
                }).exceptionally(error -> { getLogger().warning("Match heartbeat failed: " + error.getMessage()); return null; });
            }
        }.runTaskTimer(this, 20L, 600L));
        getLogger().info("Live match heartbeat enabled for " + matchId + " (" + backend + ").");
    }

    /**
     * If map-id is configured, use the imported, fingerprint-verified map world as
     * the immutable template for this backend's resettable game-world copy.
     * Blank map-id deliberately preserves the legacy template-world workflow.
     */
    private boolean resolveTemplateFromRuntimeRegistry() {
        String mapId = getConfig().getString("map-id", "").trim();
        if (mapId.isEmpty()) return true;
        if (!mapId.matches("[a-z0-9_-]{2,64}")) {
            getLogger().severe("Invalid map-id; expected a stable NEXUS map ID.");
            getServer().getPluginManager().disablePlugin(this);
            return false;
        }
        File registryFile = new File(Bukkit.getWorldContainer(),
                getConfig().getString("runtime-registry", "maps/generated/runtime-map-registry.yml"));
        if (!registryFile.isFile()) {
            getLogger().severe("map-id is configured but the NEXUS runtime registry is missing: " + registryFile);
            getServer().getPluginManager().disablePlugin(this);
            return false;
        }
        org.bukkit.configuration.file.YamlConfiguration registry =
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(registryFile);
        for (Map<?, ?> row : registry.getMapList("maps")) {
            if (!mapId.equals(String.valueOf(row.get("id")))) continue;
            if (!"minigames".equalsIgnoreCase(String.valueOf(row.get("category")))
                    || !gameCompatible(row.get("game"))
                    || !Boolean.TRUE.equals(row.get("enabled"))
                    || !Boolean.TRUE.equals(row.get("verified"))
                    || !Boolean.TRUE.equals(row.get("world-folder-ready"))) {
                getLogger().severe("Map '" + mapId + "' is disabled, unverified, unavailable, or belongs to another category.");
                getServer().getPluginManager().disablePlugin(this);
                return false;
            }
            String importedWorld = String.valueOf(row.get("world"));
            if (!importedWorld.matches("[A-Za-z0-9_-]{1,64}")) {
                getLogger().severe("Registry contains an invalid world name for map '" + mapId + "'.");
                getServer().getPluginManager().disablePlugin(this);
                return false;
            }
            File source = new File(Bukkit.getWorldContainer(), importedWorld);
            if (!source.isDirectory() || !new File(source, "level.dat").isFile()) {
                getLogger().severe("Verified map folder is missing level.dat: " + importedWorld);
                getServer().getPluginManager().disablePlugin(this);
                return false;
            }
            templateWorldName = importedWorld;
            getLogger().info("Using verified imported map '" + mapId + "' as reset template: " + importedWorld);
            return true;
        }
        getLogger().severe("Map ID '" + mapId + "' was not found in the runtime registry.");
        getServer().getPluginManager().disablePlugin(this);
        return false;
    }

    private boolean gameCompatible(Object registryGame) {
        String configured = getConfig().getString("game", "spleef").trim().toLowerCase(java.util.Locale.ROOT);
        String registered = registryGame == null ? "" : registryGame.toString().trim().toLowerCase(java.util.Locale.ROOT);
        return registered.isEmpty() || registered.equals(configured);
    }

    private void setupWorld() {
        try {
            arenaWorldManager = new ArenaWorldManager(this, "mg");
            matchSessionRegistry = new MatchSessionRegistry();
            arenaSessionAllocator = new ArenaSessionAllocator(arenaWorldManager, matchSessionRegistry);
            world = arenaWorldManager.loadOrCreate(templateWorldName, gameWorldName);
        } catch (IOException | IllegalArgumentException ex) {
            getLogger().severe("Arena world setup failed safely: " + ex.getMessage());
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    private Location loc(String s) {
        if (s == null || s.isBlank() || world == null) return null;
        try {
            String[] a = s.split(",");
            if (a.length < 3 || a.length > 5) return null;
            return new Location(world, Double.parseDouble(a[0].trim()), Double.parseDouble(a[1].trim()), Double.parseDouble(a[2].trim()),
                    a.length > 3 ? Float.parseFloat(a[3].trim()) : 0f, a.length > 4 ? Float.parseFloat(a[4].trim()) : 0f);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** True only for a player assigned to this minigame session. */
    private boolean ownsMatchPlayer(UUID playerId) {
        if (matchSessionRegistry == null || activeSessionId == null || playerId == null) return false;
        return matchSessionRegistry.forPlayer(playerId)
                .map(session -> session.id().equalsIgnoreCase(activeSessionId) && session.contains(playerId))
                .orElse(false);
    }

    /** Resolves the arena through the session index, not a plugin-wide world comparison. */
    private boolean ownsMatchWorld(World candidate) {
        if (candidate == null || matchSessionRegistry == null || activeSessionId == null) return false;
        return matchSessionRegistry.forWorld(candidate.getName())
                .map(session -> session.id().equalsIgnoreCase(activeSessionId))
                .orElse(false);
    }

    private void broadcast(String s) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!getConfig().getBoolean("single-server-mode", false) || players.contains(p.getUniqueId()))
                p.sendMessage(MM.deserialize(s));
        }
    }

    private void connect(Player p, String server) {
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF("Connect");
        out.writeUTF(server);
        p.sendPluginMessage(this, "BungeeCord", out.toByteArray());
    }

    private String gameName() { return game.equals("tntrun") ? "TNT RUN" : "SPLEEF"; }

    // ---------- lobby / countdown ----------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!getConfig().getBoolean("single-server-mode", false)) e.joinMessage(null);
        if (getConfig().getBoolean("single-server-mode", false)) return;
        p.getInventory().clear();
        p.setHealth(20);
        p.setFoodLevel(20);
        if ((state == State.WAITING || state == State.STARTING) && players.size() < getConfig().getInt("max-players", 16)) joinGame(p);
        else spectate(p);
    }

    private void joinGame(Player p) {
        if (players.contains(p.getUniqueId())) { p.sendMessage(MM.deserialize("<yellow>You are already in this minigame.")); return; }
        if (state != State.WAITING && state != State.STARTING) { p.sendMessage(MM.deserialize("<red>This minigame has already started.")); return; }
        if (players.size() >= getConfig().getInt("max-players", 16)) { p.sendMessage(MM.deserialize("<red>This minigame is full.")); return; }
        if (matchSessionRegistry == null || !matchSessionRegistry.join(activeSessionId, p.getUniqueId())) {
            p.sendMessage(MM.deserialize("<red>This minigame session is unavailable or full."));
            return;
        }
        players.add(p.getUniqueId());
        gameplayState.join(p.getUniqueId());
        p.setGameMode(GameMode.ADVENTURE);
        p.teleport(waiting());
        broadcast("<gray>" + p.getName() + " <yellow>joined <gray>(" + players.size() + "/" + getConfig().getInt("max-players", 16) + ")");
        if (state == State.WAITING && players.size() >= getConfig().getInt("min-players", 2)) startCountdown();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        if (!getConfig().getBoolean("single-server-mode", false)) e.quitMessage(null);
        if (arenaRuntime != null) arenaRuntime.releaseBoard(e.getPlayer());
        if (matchSessionRegistry != null) matchSessionRegistry.leave(id);
        if (state == State.WAITING || state == State.STARTING) {
            if (gameplayState != null) gameplayState.leave(id);
            players.remove(id);
            if (state == State.STARTING && players.size() < getConfig().getInt("min-players", 2)) {
                if (countdownTask != null) countdownTask.cancel();
                if (matchSessionRegistry != null) matchSessionRegistry.cancelStart(activeSessionId);
                state = State.WAITING; matchStartedAt = null;
                broadcast("<red>Not enough players. Countdown cancelled.");
            }
        } else if (state == State.PLAYING && alive.remove(id)) {
            // Keep the UUID in the match's participant history; only remove it from the alive set.
            if (gameplayState != null) gameplayState.eliminate(id);
            broadcast("<gray>" + e.getPlayer().getName() + " <red>left the game. <gray>" + alive.size() + " left.");
            checkWin();
        }
    }

    private void startCountdown() {
        if (matchSessionRegistry == null || !matchSessionRegistry.start(activeSessionId, getConfig().getInt("min-players", 2))) return;
        state = State.STARTING;
        countdownLeft = getConfig().getInt("countdown", 15);
        countdownTask = new BukkitRunnable() {
            @Override public void run() {
                if (arenaRuntime == null || !arenaRuntime.sessionId().equals(activeSessionId) || state != State.STARTING) { cancel(); return; }
                if (countdownLeft <= 0) { cancel(); startGame(); return; }
                if (countdownLeft <= 5 || countdownLeft % 10 == 0) {
                    for (UUID id : players) {
                        Player p = Bukkit.getPlayer(id);
                        if (p == null) continue;
                        p.sendMessage(MM.deserialize("<yellow>Starting in <red>" + countdownLeft + "<yellow>s"));
                        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1f);
                    }
                }
                countdownLeft--;
            }
        };
        arenaRuntime.track(countdownTask.runTaskTimer(this, 0L, 20L));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("mgjoin")) {
            if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
            player.getInventory().clear();
            player.setHealth(20); player.setFoodLevel(20);
            joinGame(player);
            return true;
        }
        if ((state == State.WAITING || state == State.STARTING) && !players.isEmpty()) {
            if (countdownTask != null) countdownTask.cancel();
            startGame();
            sender.sendMessage("Game started.");
        }
        return true;
    }

    // ---------- game ----------

    private void startGame() {
        long connected = players.stream().filter(id -> Bukkit.getPlayer(id) != null).count();
        if (connected < getConfig().getInt("min-players", 2)) {
            if (matchSessionRegistry != null) matchSessionRegistry.cancelStart(activeSessionId);
            state = State.WAITING; matchStartedAt = null;
            broadcast("<red>Cannot start: not enough connected players.");
            return;
        }
        if (matchSessionRegistry != null) {
            MatchSessionRegistry.Session registered = matchSessionRegistry.get(activeSessionId).orElse(null);
            if (registered != null && registered.state() == MatchSessionRegistry.State.WAITING)
                matchSessionRegistry.start(activeSessionId, getConfig().getInt("min-players", 2));
        }
        if (matchSessionRegistry == null || !matchSessionRegistry.markPlaying(activeSessionId)) {
            getLogger().severe("Minigame session could not transition to PLAYING; refusing to start gameplay.");
            return;
        }
        state = State.PLAYING;
        gameplayState.start();
        matchStartedAt = Instant.now();
        int i = 0;
        for (UUID id : players) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            alive.add(id);
            p.getInventory().clear();
            p.setGameMode(GameMode.SURVIVAL);
            p.teleport(spawns.get(i++ % spawns.size()));
            if (game.equals("spleef")) {
                ItemStack shovel = new ItemStack(Material.DIAMOND_SHOVEL);
                ItemMeta meta = shovel.getItemMeta();
                meta.setUnbreakable(true);
                shovel.setItemMeta(meta);
                p.getInventory().addItem(shovel);
            }
            p.showTitle(Title.title(MM.deserialize("<gold><bold>" + gameName()), MM.deserialize("<gray>Be the last one standing"),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(500))));
        }
    }

    private void spectate(Player p) {
        p.setGameMode(GameMode.SPECTATOR);
        p.teleport(spawns.get(0).clone().add(0, 10, 0));
    }

    private void eliminate(Player p) {
        if (!alive.remove(p.getUniqueId())) return;
        gameplayState.eliminate(p.getUniqueId());
        broadcast("<gray>" + p.getName() + " <red>was eliminated. <gray>" + alive.size() + " left.");
        p.showTitle(Title.title(MM.deserialize("<red><bold>ELIMINATED"), MM.deserialize(""),
                Title.Times.times(Duration.ZERO, Duration.ofSeconds(2), Duration.ofMillis(500))));
        spectate(p);
        checkWin();
    }

    private void checkWin() {
        if (state != State.PLAYING || alive.size() > 1) return;
        state = State.ENDING;
        if (matchSessionRegistry != null) matchSessionRegistry.beginEnding(activeSessionId);
        Player w = alive.isEmpty() ? null : Bukkit.getPlayer(alive.iterator().next());
        String t = w == null ? "<gray><bold>GAME OVER" : "<gold><bold>" + w.getName() + " WINS";
        for (UUID id : new HashSet<>(players)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            p.showTitle(Title.title(MM.deserialize(t), MM.deserialize("<gray>Returning to lobby..."),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(6), Duration.ofSeconds(1))));
        }
        final String endingSession = activeSessionId;
        final MinigameArenaRuntime endingRuntime = arenaRuntime;
        final BukkitTask[] endTaskHolder = new BukkitTask[1];
        BukkitTask endTask = Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
            if (endingRuntime == null || endingRuntime.isClosed() || !endingRuntime.sessionId().equals(endingSession) || !endingSession.equals(activeSessionId) || state != State.ENDING) return;
            for (UUID id : new HashSet<>(players)) {
                Player p = Bukkit.getPlayer(id);
                if (p == null) continue;
                if (getConfig().getBoolean("single-server-mode", false)) {
                    World lobbyWorld = Bukkit.getWorld(getConfig().getString("local-lobby-world", "world"));
                    if (lobbyWorld != null) p.teleport(lobbyWorld.getSpawnLocation());
                } else connect(p, getConfig().getString("lobby-server", "lobby"));
            }
            players.clear();
            alive.clear();
            pending.clear();
            if (gameplayState != null) gameplayState.resetForNextRound();
            if (matchSessionRegistry != null) {
                matchSessionRegistry.close(activeSessionId);
                matchSessionRegistry.create(activeSessionId, world.getName(), getConfig().getInt("max-players", 16));
                matchSessionRegistry.attachMatchState(activeSessionId, gameplayState);
            }
            // A closed match must never reuse its old Bukkit resources or task set.
            endingRuntime.cleanup();
            arenaRuntime = new MinigameArenaRuntime(endingSession);
            arenaRuntime.world(world);
            Location configuredWaiting = loc(getConfig().getString("waiting-spawn"));
            arenaRuntime.waiting(configuredWaiting == null ? world.getSpawnLocation() : configuredWaiting);
            // Restore immutable arena configuration into the fresh session runtime.
            for (String configuredSpawn : getConfig().getStringList("spawns")) {
                Location spawn = loc(configuredSpawn);
                if (spawn != null) arenaRuntime.spawns().add(spawn);
            }
            if (arenaRuntime.spawns().isEmpty()) arenaRuntime.spawns().add(arenaRuntime.waiting());
            for (String configuredFloor : getConfig().getStringList("floor-blocks")) {
                Material material = Material.matchMaterial(configuredFloor);
                if (material != null) arenaRuntime.floor().add(material);
            }
            spawns = arenaRuntime.spawns(); floor = arenaRuntime.floor(); players = arenaRuntime.players();
            alive = arenaRuntime.alive(); pending = arenaRuntime.pending(); boards = arenaRuntime.boards();
            arenaRuntime.track(new BukkitRunnable() {
                @Override public void run() { refreshBoards(); }
            }.runTaskTimer(this, 20L, 20L));
            startMatchHeartbeat();
            state = State.WAITING;
            matchStartedAt = null;
            } finally { endingRuntime.completed(endTaskHolder[0]); }
        }, 200L);
        endTaskHolder[0] = endTask;
        arenaRuntime.track(endTask);
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!ownsMatchWorld(p.getWorld()) || !ownsMatchPlayer(p.getUniqueId())) return;
        if (e.getTo().getY() < getConfig().getDouble("void-y", 40)) {
            if (state == State.PLAYING && alive.contains(p.getUniqueId())) eliminate(p);
            else if (p.getGameMode() != GameMode.SPECTATOR) p.teleport(waiting());
            return;
        }
        if (state == State.PLAYING && game.equals("tntrun") && alive.contains(p.getUniqueId())) crumble(p);
    }

    private void crumble(Player p) {
        Location l = p.getLocation();
        for (double dx : new double[] {-0.3, 0.3}) {
            for (double dz : new double[] {-0.3, 0.3}) {
                Block b = l.clone().add(dx, -0.5, dz).getBlock();
                if (floor.contains(b.getType()) && pending.add(b) && gameplayState.queueFloorBlock(blockKey(b))) {
                    final MinigameArenaRuntime scheduledRuntime = arenaRuntime;
                    final org.bukkit.scheduler.BukkitTask[] handle = new org.bukkit.scheduler.BukkitTask[1];
                    handle[0] = Bukkit.getScheduler().runTaskLater(this, () -> {
                        try {
                            if (scheduledRuntime == null || scheduledRuntime.isClosed() || arenaRuntime != scheduledRuntime
                                    || !scheduledRuntime.sessionId().equals(activeSessionId) || state != State.PLAYING) return;
                            b.setType(Material.AIR);
                            Block under = b.getRelative(0, -1, 0);
                            if (under.getType() == Material.TNT) under.setType(Material.AIR);
                            pending.remove(b);
                            gameplayState.consumeFloorBlock(blockKey(b));
                        } finally { scheduledRuntime.completed(handle[0]); }
                    }, 8L);
                    scheduledRuntime.track(handle[0]);
                }
            }
        }
    }

    private static String blockKey(Block b) {
        return b.getWorld().getName() + ":" + b.getX() + ":" + b.getY() + ":" + b.getZ();
    }

    private boolean canSpleef(Player p, Block b) {
        return state == State.PLAYING && ownsMatchWorld(p.getWorld()) && ownsMatchPlayer(p.getUniqueId())
                && game.equals("spleef") && alive.contains(p.getUniqueId()) && floor.contains(b.getType());
    }

    @EventHandler
    public void onDamageBlock(BlockDamageEvent e) {
        if (canSpleef(e.getPlayer(), e.getBlock())) e.setInstaBreak(true);
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (!ownsMatchWorld(e.getBlock().getWorld())) return;
        if (canSpleef(e.getPlayer(), e.getBlock())) { e.setCancelled(false); e.setDropItems(false); }
        else e.setCancelled(true);
    }

    @EventHandler public void onPlace(BlockPlaceEvent e) { if (ownsMatchWorld(e.getBlock().getWorld()) && ownsMatchPlayer(e.getPlayer().getUniqueId())) e.setCancelled(true); }
    @EventHandler public void onDamage(EntityDamageEvent e) { if (e.getEntity() instanceof Player p && ownsMatchWorld(p.getWorld()) && ownsMatchPlayer(p.getUniqueId())) e.setCancelled(true); }
    @EventHandler public void onFood(FoodLevelChangeEvent e) { if (e.getEntity() instanceof Player p && ownsMatchWorld(p.getWorld()) && ownsMatchPlayer(p.getUniqueId())) e.setCancelled(true); }
    @EventHandler public void onDrop(PlayerDropItemEvent e) { if (ownsMatchWorld(e.getPlayer().getWorld()) && ownsMatchPlayer(e.getPlayer().getUniqueId())) e.setCancelled(true); }
    @EventHandler public void onClick(InventoryClickEvent e) { if (e.getWhoClicked() instanceof Player p && ownsMatchWorld(p.getWorld()) && ownsMatchPlayer(p.getUniqueId())) e.setCancelled(true); }

    // ---------- scoreboard ----------

    private void refreshBoards() {
        List<String> lines = new ArrayList<>();
        lines.add("");
        if (state == State.PLAYING || state == State.ENDING) {
            lines.add("<white>Alive: <green>" + alive.size());
        } else {
            lines.add("<white>Players: <green>" + players.size() + "/" + getConfig().getInt("max-players", 16));
            lines.add(state == State.STARTING ? "<white>Starting in <green>" + countdownLeft + "s" : "<gray>Waiting for players...");
        }
        lines.add("");
        lines.add("<yellow>" + getConfig().getString("ip", "play.example.net"));
        for (UUID id : new HashSet<>(players)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            Scoreboard sb = boards.computeIfAbsent(p.getUniqueId(), id -> {
                arenaRuntime.captureOriginalBoard(p);
                Scoreboard s = Bukkit.getScoreboardManager().getNewScoreboard();
                Objective o = s.registerNewObjective("mg", Criteria.DUMMY, MM.deserialize("<gold><bold>" + gameName()));
                o.setDisplaySlot(DisplaySlot.SIDEBAR);
                p.setScoreboard(s);
                return s;
            });
            Objective o = sb.getObjective("mg");
            if (o == null) continue;
            for (int i = 0; i < 15; i++) {
                String entry = "\u00a7" + Integer.toHexString(i) + "\u00a7r";
                if (i >= lines.size()) { sb.resetScores(entry); continue; }
                org.bukkit.scoreboard.Team t = sb.getTeam("l" + i);
                if (t == null) { t = sb.registerNewTeam("l" + i); t.addEntry(entry); }
                t.prefix(MM.deserialize(lines.get(i)));
                o.getScore(entry).setScore(lines.size() - i);
            }
        }
    }
}
