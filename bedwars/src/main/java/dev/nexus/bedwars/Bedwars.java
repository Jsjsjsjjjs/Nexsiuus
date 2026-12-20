package dev.nexus.bedwars;

import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.util.Vector;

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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class Bedwars extends JavaPlugin implements Listener, CommandExecutor {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private String gameWorldName;
    private String templateWorldName;

    enum State { WAITING, STARTING, PLAYING, ENDING }

    static final class BwTeam {
        final String name;
        final DyeColor dye;
        Location spawn, bed, gen;
        boolean bedAlive = true;
        boolean active;
        final Set<UUID> alive = new HashSet<>();
        BwTeam(String name, DyeColor dye) { this.name = name; this.dye = dye; }
        String tag() { return String.format("<#%06x>", dye.getColor().asRGB()); }
        String label() { return tag() + name.charAt(0) + name.substring(1).toLowerCase().replace('_', ' '); }
    }

    record ShopItem(Material give, boolean wool, String armor, int amount, Material cost, int price, String name) {}

    static final class ShopHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    private State state = State.WAITING;
    private BedwarsMatchState gameplayState;
    private BedwarsMatchController matchController;
    private BedwarsArenaRuntime arenaRuntime;
    private Instant matchStartedAt;
    private World world;
    private ArenaWorldManager arenaWorldManager;
    private ArenaSessionAllocator arenaSessionAllocator;
    private MatchSessionRegistry matchSessionRegistry;
    private String activeSessionId;
    /** Bootstrap resources are transferred to the arena runtime after configuration. */
    private BedwarsArenaResources bootstrapResources = new BedwarsArenaResources();
    private final List<ShopItem> shop = new ArrayList<>();
    private int countdownLeft;

    @Override
    public void onDisable() {
        if (arenaRuntime != null) arenaRuntime.close();
        else if (bootstrapResources != null) bootstrapResources.close();
        if (matchSessionRegistry != null) matchSessionRegistry.closeAll();
    }

    private BedwarsArenaResources resources() {
        return arenaRuntime != null ? (BedwarsArenaResources) arenaRuntime.resources() : bootstrapResources;
    }

    // ---------- setup ----------

    @Override
    public void onEnable() {
        saveDefaultConfig();
        gameWorldName = getConfig().getString("game-world", "bw-game").trim();
        if (!gameWorldName.matches("[A-Za-z0-9_-]{1,64}")) {
            getLogger().severe("Invalid game-world name. Use 1-64 letters, numbers, '_' or '-'.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        templateWorldName = getConfig().getString("template-world", "bedwars-template").trim();
        if (!resolveTemplateFromRuntimeRegistry()) return;
        if (!templateWorldName.matches("[A-Za-z0-9_-]{1,64}") || templateWorldName.equals(gameWorldName)) {
            getLogger().severe("Invalid template-world name, or it matches game-world. Use distinct simple folder names.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (!getConfig().getBoolean("single-server-mode", false)) getServer().getMessenger().registerOutgoingPluginChannel(this, "BungeeCord");
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("bwstart").setExecutor(this);
        getCommand("bwjoin").setExecutor(this);
        resources().teamSize = Math.max(1, getConfig().getInt("team-size", 1));
        if (getConfig().getInt("min-players", 2) < 2) {
            getLogger().severe("min-players must be at least 2.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        setupWorld();
        if (!isEnabled() || world == null) return;
        loadTeams();
        String configuredMatchId = getConfig().getString("match-api.match-id", "").trim().isEmpty() ? "bedwars-default" : getConfig().getString("match-api.match-id", "bedwars-default").trim();
        try {
            matchController = new BedwarsMatchController(configuredMatchId, resources().teams.keySet());
            gameplayState = matchController.state();
        } catch (IllegalArgumentException ex) {
            getLogger().severe("Invalid BedWars match state configuration: " + ex.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (resources().teams.size() < 2) {
            getLogger().severe("BedWars requires at least two valid teams. Check teams.*.spawn and teams.*.bed in config.yml.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (maxPlayers() < getConfig().getInt("min-players", 2)) {
            getLogger().severe("Configured min-players exceeds team capacity (" + maxPlayers() + ").");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        try {
            activeSessionId = configuredMatchId;
            matchSessionRegistry.create(activeSessionId, world.getName(), maxPlayers());
            arenaRuntime = new BedwarsArenaRuntime(activeSessionId, world.getName(), matchController, bootstrapResources);
            bootstrapResources = null; // runtime is now the sole owner of Bukkit arena resources
            matchSessionRegistry.attachArenaRuntime(activeSessionId, arenaRuntime);
        } catch (RuntimeException ex) {
            getLogger().severe("Could not register active BedWars session: " + ex.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        loadShop();
        startMatchHeartbeat();
        resources().trackTask(new BukkitRunnable() {
            @Override public void run() {
                if (arenaRuntime == null || matchSessionRegistry == null) { cancel(); return; }
                refreshBoards();
            }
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
        String mode = String.valueOf(getConfig().getString("mode", "solo")).toLowerCase(java.util.Locale.ROOT);
        if (!backend.matches("[A-Za-z0-9_-]{2,64}") || !matchId.matches("[A-Za-z0-9_-]{3,64}")
                || !mode.matches("[a-z0-9_-]{2,32}") || mapName.length() > 64) {
            getLogger().warning("Live match publishing disabled: invalid backend, match-id, mode, or map-name.");
            return;
        }
        final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
        final URI uri;
        try { uri = URI.create(endpoint.replaceAll("/+$", "") + "/api/internal/matches/heartbeat"); }
        catch (IllegalArgumentException ex) { getLogger().warning("Invalid match-api.url: " + ex.getMessage()); return; }
        resources().trackTask(new BukkitRunnable() {
            @Override public void run() {
                if (matchSessionRegistry == null || activeSessionId == null) { cancel(); return; }
                String lifecycle = state.name();
                if (lifecycle.equals("ENDING")) lifecycle = "ENDING";
                String body = "{\"matchId\":\"" + jsonEscape(matchId) + "\",\"game\":\"bedwars\""
                        + ",\"mode\":\"" + jsonEscape(mode) + "\",\"backend\":\"" + jsonEscape(backend)
                        + "\",\"mapName\":\"" + jsonEscape(mapName) + "\",\"state\":\"" + lifecycle
                        + "\",\"players\":" + players().size() + ",\"maxPlayers\":" + maxPlayers()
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
            if (!"bedwars".equalsIgnoreCase(String.valueOf(row.get("category")))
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

    private void setupWorld() {
        try {
            arenaWorldManager = new ArenaWorldManager(this, "bw");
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

    private List<Location> locs(String path) {
        List<Location> out = new ArrayList<>();
        for (String s : getConfig().getStringList(path)) {
            Location l = loc(s);
            if (l != null) out.add(l);
        }
        return out;
    }

    private void loadTeams() {
        resources().waitingSpawn = loc(getConfig().getString("waiting-spawn"));
        if (resources().waitingSpawn == null) resources().waitingSpawn = world.getSpawnLocation();
        ConfigurationSection s = getConfig().getConfigurationSection("teams");
        if (s == null) return;
        for (String k : s.getKeys(false)) {
            DyeColor d;
            try { d = DyeColor.valueOf(k.toUpperCase()); }
            catch (IllegalArgumentException ex) { getLogger().warning("Team name must be a dye color: " + k); continue; }
            BwTeam t = new BwTeam(k.toUpperCase(), d);
            t.spawn = loc(s.getString(k + ".spawn"));
            t.bed = loc(s.getString(k + ".bed"));
            t.gen = loc(s.getString(k + ".gen"));
            if (t.spawn == null || t.bed == null) {
                getLogger().warning("Team " + k + " needs spawn and bed coordinates; skipped.");
                continue;
            }
            resources().teams.put(t.name, t);
        }
    }

    private BwTeam teamById(String id) {
        if (id == null) return null;
        for (BwTeam team : resources().teams.values()) if (team.name.equalsIgnoreCase(id)) return team;
        return null;
    }

    private void loadShop() {
        for (String line : getConfig().getStringList("shop")) {
            try {
                String[] p = line.split("\\|");
                String[] r = p[0].split(":");
                String[] c = p[1].split(":");
                String token = r[0].trim().toUpperCase();
                boolean wool = token.equals("WOOL");
                String armor = token.startsWith("ARMOR_") ? token.substring(6) : null;
                Material give = wool ? Material.WHITE_WOOL : armor != null ? Material.valueOf(armor + "_BOOTS") : Material.valueOf(token);
                int amount = r.length > 1 ? Integer.parseInt(r[1].trim()) : 1;
                Material cost = Material.valueOf(c[0].trim().toUpperCase());
                int price = Integer.parseInt(c[1].trim());
                shop.add(new ShopItem(give, wool, armor, amount, cost, price, p.length > 2 ? p[2].trim() : pretty(give)));
            } catch (RuntimeException ex) {
                getLogger().warning("Bad shop line: " + line);
            }
        }
    }

    private String pretty(Material m) { return m.name().toLowerCase().replace('_', ' '); }

    // ---------- messaging ----------

    /** True only for players currently indexed to this plugin's live match session. */
    private boolean ownsMatchPlayer(UUID playerId) {
        if (matchSessionRegistry == null || activeSessionId == null || playerId == null) return false;
        return matchSessionRegistry.forPlayer(playerId)
                .map(session -> session.id().equalsIgnoreCase(activeSessionId) && session.contains(playerId))
                .orElse(false);
    }

    /** Resolves event ownership through the session registry rather than a global world assumption. */
    private boolean ownsMatchWorld(World candidate) {
        if (candidate == null || matchSessionRegistry == null || activeSessionId == null) return false;
        return matchSessionRegistry.forWorld(candidate.getName())
                .map(session -> session.id().equalsIgnoreCase(activeSessionId))
                .orElse(false);
    }

    private void broadcast(String s) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!getConfig().getBoolean("single-server-mode", false) || players().contains(p.getUniqueId()))
                p.sendMessage(MM.deserialize(s));
        }
    }

    private void connect(Player p, String server) {
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF("Connect");
        out.writeUTF(server);
        p.sendPluginMessage(this, "BungeeCord", out.toByteArray());
    }

    // ---------- lobby / countdown ----------

    private Set<UUID> players() { return arenaRuntime == null ? Set.of() : arenaRuntime.players(); }
    private BwTeam teamOf(UUID player) {
        return arenaRuntime == null ? null : teamById(arenaRuntime.teamOf(player));
    }
    private int maxPlayers() { return Math.max(1, resources().teams.size() * resources().teamSize); }

    private void resetPlayer(Player p) {
        p.getInventory().clear();
        p.setHealth(20);
        p.setFoodLevel(20);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!getConfig().getBoolean("single-server-mode", false)) e.joinMessage(null);
        if (getConfig().getBoolean("single-server-mode", false)) return;
        resetPlayer(p);
        if ((state == State.WAITING || state == State.STARTING) && players().size() < maxPlayers()) joinGame(p);
        else spectate(p);
    }

    private void joinGame(Player p) {
        if (players().contains(p.getUniqueId())) { p.sendMessage(MM.deserialize("<yellow>You are already in this BedWars match.")); return; }
        if (state != State.WAITING && state != State.STARTING) { p.sendMessage(MM.deserialize("<red>This BedWars match has already started.")); return; }
        if (players().size() >= maxPlayers()) { p.sendMessage(MM.deserialize("<red>This BedWars match is full.")); return; }
        if ((state == State.WAITING || state == State.STARTING) && players().size() < maxPlayers()) {
            if (matchSessionRegistry == null || !matchSessionRegistry.join(activeSessionId, p.getUniqueId())) {
                p.sendMessage(MM.deserialize("<red>This BedWars session is unavailable or full."));
                return;
            }
            if (arenaRuntime == null || !arenaRuntime.join(p.getUniqueId(), resources().teamSize)) {
                matchSessionRegistry.leave(activeSessionId, p.getUniqueId());
                p.sendMessage(MM.deserialize("<red>This BedWars match could not assign you to a team."));
                return;
            }
            String assignedTeam = arenaRuntime.teamOf(p.getUniqueId());
            BwTeam assigned = teamById(assignedTeam);
            if (assigned == null) {
                arenaRuntime.leave(p.getUniqueId());
                matchSessionRegistry.leave(activeSessionId, p.getUniqueId());
                p.sendMessage(MM.deserialize("<red>Your team assignment is invalid."));
                return;
            }
            p.setGameMode(GameMode.ADVENTURE);
            p.teleport(resources().waitingSpawn);
            broadcast("<gray>" + p.getName() + " <yellow>joined <gray>(" + players().size() + "/" + maxPlayers() + ")");
            if (state == State.WAITING && players().size() >= getConfig().getInt("min-players", 2)) startCountdown();
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (!getConfig().getBoolean("single-server-mode", false)) e.quitMessage(null);
        UUID id = p.getUniqueId();
        if (matchSessionRegistry != null) matchSessionRegistry.leave(id);
        resources().clearScoreboard(id);
        if (arenaRuntime != null) arenaRuntime.clearCombat(id);
        if (state == State.WAITING || state == State.STARTING) {
            if (state == State.STARTING && players().size() < getConfig().getInt("min-players", 2)) cancelCountdown();
        } else if (state == State.PLAYING) {
            BwTeam t = teamOf(id);
            if (t != null) {
                t.alive.remove(id);
                if (matchController != null) matchController.eliminate(id);
                broadcast(t.tag() + p.getName() + " <gray>left the game.");
                checkWin();
            }
        }
        // A disconnected player must not remain in the session-owned roster or armor state.
        // Keep this after elimination so the team-level alive transition is recorded first.
        if (arenaRuntime != null) arenaRuntime.leave(id);
        else if (matchController != null) matchController.removePlayer(id);
        else if (gameplayState != null) gameplayState.removePlayer(id);
        if (arenaRuntime != null) arenaRuntime.clearCombat(id);
    }

    private void startCountdown() {
        if (matchSessionRegistry == null || !matchSessionRegistry.start(activeSessionId, getConfig().getInt("min-players", 2))) return;
        state = State.STARTING;
        countdownLeft = getConfig().getInt("countdown", 20);
        resources().countdownTask = new BukkitRunnable() {
            @Override public void run() {
                if (countdownLeft <= 0) { cancel(); startGame(); return; }
                if (countdownLeft <= 5 || countdownLeft % 10 == 0) {
                    for (UUID id : players()) {
                        Player p = Bukkit.getPlayer(id);
                        if (p == null) continue;
                        p.sendMessage(MM.deserialize("<yellow>Starting in <red>" + countdownLeft + "<yellow>s"));
                        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1f);
                    }
                }
                countdownLeft--;
            }
        }.runTaskTimer(this, 0L, 20L);
        resources().trackTask(resources().countdownTask);
    }

    private void cancelCountdown() {
        resources().cancelCountdown();
        if (matchSessionRegistry != null) matchSessionRegistry.cancelStart(activeSessionId);
        state = State.WAITING; matchStartedAt = null;
        broadcast("<red>Not enough players. Countdown cancelled.");
    }

    // ---------- game ----------

    private void startGame() {
        long connected = players().stream().filter(id -> Bukkit.getPlayer(id) != null).count();
        if (resources().teams.size() < 2 || connected < getConfig().getInt("min-players", 2)) {
            if (matchSessionRegistry != null) matchSessionRegistry.cancelStart(activeSessionId);
            state = State.WAITING; matchStartedAt = null;
            broadcast("<red>Cannot start: at least two teams and the configured minimum players are required.");
            return;
        }
        if (matchSessionRegistry != null) {
            MatchSessionRegistry.Session registered = matchSessionRegistry.get(activeSessionId).orElse(null);
            if (registered != null && registered.state() == MatchSessionRegistry.State.WAITING)
                matchSessionRegistry.start(activeSessionId, getConfig().getInt("min-players", 2));
        }
        if (matchController == null || !matchController.start()) {
            if (matchSessionRegistry != null) matchSessionRegistry.cancelStart(activeSessionId);
            state = State.WAITING;
            matchStartedAt = null;
            broadcast("<red>Cannot start: the match controller rejected the current roster.");
            return;
        }
        if (matchSessionRegistry == null || !matchSessionRegistry.markPlaying(activeSessionId)) {
            gameplayState.stop();
            if (matchSessionRegistry != null) matchSessionRegistry.cancelStart(activeSessionId);
            state = State.WAITING;
            getLogger().severe("BedWars session could not transition to PLAYING; refusing to start gameplay.");
            return;
        }
        state = State.PLAYING;
        matchStartedAt = Instant.now();
        List<BwTeam> list = new ArrayList<>(resources().teams.values());
        for (Map.Entry<String, BedwarsMatchState.TeamSnapshot> entry : gameplayState.teams().entrySet()) {
            BwTeam team = teamById(entry.getKey());
            if (team == null) continue;
            team.alive.clear();
            team.alive.addAll(entry.getValue().alive());
            team.active = !team.alive.isEmpty();
        }
        // Keep the Bukkit-facing team model and the session-owned state model in sync.
        // Inactive teams have no participants and therefore must not retain a respawnable bed.
        for (BwTeam t : list) {
            if (!t.active) {
                t.bedAlive = false;
                if (matchController != null) matchController.destroyBed(t.name);
                else gameplayState.destroyBed(t.name);
            }
        }
        for (UUID id : players()) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            giveStarter(p, teamOf(id));
            p.setGameMode(GameMode.SURVIVAL);
            p.teleport(teamOf(id).spawn);
            p.showTitle(Title.title(MM.deserialize("<gold><bold>BEDWARS"), MM.deserialize("<gray>Protect your bed, destroy the rest"),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(500))));
        }
        for (Location l : locs("shops")) {
            Villager v = world.spawn(l, Villager.class, vil -> {
                vil.setAI(false);
                vil.setInvulnerable(true);
                vil.setSilent(true);
                vil.customName(MM.deserialize("<green><bold>ITEM SHOP"));
                vil.setCustomNameVisible(true);
            });
            resources().trackShopEntity(v);
        }
        resources().trackTask(new BukkitRunnable() {
            int s = 0;
            @Override public void run() {
                if (state != State.PLAYING) { cancel(); return; }
                s++;
                for (BwTeam t : resources().teams.values()) {
                    if (!t.active || t.gen == null) continue;
                    drop(t.gen, Material.IRON_INGOT);
                    if (s % 6 == 0) drop(t.gen, Material.GOLD_INGOT);
                }
                if (s % 30 == 0) for (Location l : locs("diamond-gens")) drop(l, Material.DIAMOND);
                if (s % 60 == 0) for (Location l : locs("emerald-gens")) drop(l, Material.EMERALD);
            }
        }.runTaskTimer(this, 20L, 20L));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("bwjoin")) {
            if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
            resetPlayer(player);
            joinGame(player);
            return true;
        }
        if ((state == State.WAITING || state == State.STARTING) && !players().isEmpty()) {
            resources().cancelCountdown();
            startGame();
            sender.sendMessage("Game started.");
        }
        return true;
    }

    private void drop(Location l, Material m) {
        int cap = (m == Material.IRON_INGOT || m == Material.GOLD_INGOT) ? 48 : 12;
        int near = 0;
        for (org.bukkit.entity.Entity en : world.getNearbyEntities(l, 1.5, 1.5, 1.5)) {
            if (en instanceof Item it && it.getItemStack().getType() == m) near += it.getItemStack().getAmount();
        }
        if (near >= cap) return;
        Item it = world.dropItem(l, new ItemStack(m));
        it.setVelocity(new Vector(0, 0, 0));
    }

    private void giveStarter(Player p, BwTeam t) {
        p.getInventory().clear();
        p.getInventory().setHelmet(leather(Material.LEATHER_HELMET, t));
        p.getInventory().setChestplate(leather(Material.LEATHER_CHESTPLATE, t));
        String tier = (arenaRuntime == null ? null : arenaRuntime.armorTier(p.getUniqueId()));
        if (tier == null) {
            p.getInventory().setLeggings(leather(Material.LEATHER_LEGGINGS, t));
            p.getInventory().setBoots(leather(Material.LEATHER_BOOTS, t));
        } else {
            p.getInventory().setLeggings(new ItemStack(Material.valueOf(tier + "_LEGGINGS")));
            p.getInventory().setBoots(new ItemStack(Material.valueOf(tier + "_BOOTS")));
        }
        p.getInventory().addItem(new ItemStack(Material.WOODEN_SWORD));
    }

    private ItemStack leather(Material m, BwTeam t) {
        ItemStack i = new ItemStack(m);
        LeatherArmorMeta lm = (LeatherArmorMeta) i.getItemMeta();
        lm.setColor(t.dye.getColor());
        lm.setUnbreakable(true);
        i.setItemMeta(lm);
        return i;
    }

    private void spectate(Player p) {
        p.setGameMode(GameMode.SPECTATOR);
        Location l = resources().waitingSpawn;
        for (BwTeam t : resources().teams.values()) if (t.spawn != null) { l = t.spawn.clone().add(0, 15, 0); break; }
        p.teleport(l);
    }

    private void handleDeath(Player p) {
        BwTeam t = teamOf(p.getUniqueId());
        if (t == null) return;
        BedwarsArenaRuntime.CombatHit h = arenaRuntime == null ? null : arenaRuntime.consumeHit(p.getUniqueId());
        Player killer = h != null && System.currentTimeMillis() - h.timestampMillis() < 10000 ? Bukkit.getPlayer(h.attacker()) : null;
        p.getInventory().clear();
        p.setHealth(20);
        p.setFoodLevel(20);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));
        String how = killer != null ? " <gray>was killed by " + killer.getName() : " <gray>died";
        if (t.bedAlive) {
            broadcast(t.tag() + p.getName() + how + ".");
            p.setGameMode(GameMode.SPECTATOR);
            p.teleport(t.spawn.clone().add(0, 10, 0));
            p.showTitle(Title.title(MM.deserialize("<red><bold>YOU DIED"), MM.deserialize("<gray>Respawning in 5s"),
                    Title.Times.times(Duration.ZERO, Duration.ofSeconds(4), Duration.ofMillis(500))));
            resources().trackTask(Bukkit.getScheduler().runTaskLater(this, () -> {
                if (state == State.PLAYING && p.isOnline() && ownsMatchPlayer(p.getUniqueId())
                        && t.alive.contains(p.getUniqueId()) && matchController != null
                        && matchController.canRespawn(p.getUniqueId())) {
                    giveStarter(p, t);
                    p.setGameMode(GameMode.SURVIVAL);
                    p.teleport(t.spawn);
                }
            }, 100L));
        } else {
            broadcast(t.tag() + p.getName() + how + ". <red><bold>FINAL KILL");
            t.alive.remove(p.getUniqueId());
            if (matchController != null) matchController.eliminate(p.getUniqueId());
            else gameplayState.eliminate(p.getUniqueId());
            spectate(p);
            checkWin();
        }
    }

    private void checkWin() {
        if (state != State.PLAYING) return;
        List<BwTeam> left = new ArrayList<>();
        for (BwTeam t : resources().teams.values()) if (!t.alive.isEmpty()) left.add(t);
        if (left.size() <= 1) end(left.isEmpty() ? null : left.get(0));
    }

    private void end(BwTeam winner) {
        if (state == State.ENDING) return;
        state = State.ENDING;
        if (matchSessionRegistry != null) matchSessionRegistry.beginEnding(activeSessionId);
        String title = winner == null ? "<gray><bold>GAME OVER" : winner.label() + " <white><bold>WINS";
        for (UUID id : new HashSet<>(players())) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            p.showTitle(Title.title(MM.deserialize(title), MM.deserialize("<gray>Returning to lobby..."),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(6), Duration.ofSeconds(1))));
        }
        final String endingSession = activeSessionId;
        resources().trackTask(Bukkit.getScheduler().runTaskLater(this, () -> {
            if (activeSessionId == null || !activeSessionId.equals(endingSession)
                    || state != State.ENDING || arenaRuntime == null
                    || !arenaRuntime.sessionId().equals(endingSession)) return;
            for (UUID id : new HashSet<>(players())) {
                Player p = Bukkit.getPlayer(id);
                if (p == null) continue;
                if (getConfig().getBoolean("single-server-mode", false)) {
                    World lobbyWorld = Bukkit.getWorld(getConfig().getString("local-lobby-world", "world"));
                    if (lobbyWorld != null) p.teleport(lobbyWorld.getSpawnLocation());
                } else connect(p, getConfig().getString("lobby-server", "lobby"));
            }
            for (BwTeam team : resources().teams.values()) {
                team.alive.clear();
                team.bedAlive = true;
                team.active = false;
            }
            if (arenaRuntime != null) arenaRuntime.resetForNextRound();
            else if (matchController != null) matchController.resetForNextRound();
            else if (gameplayState != null) gameplayState.resetForNextRound();
            if (matchSessionRegistry != null) {
                matchSessionRegistry.close(activeSessionId);
                matchSessionRegistry.create(activeSessionId, world.getName(), maxPlayers());
                arenaRuntime = new BedwarsArenaRuntime(activeSessionId, world.getName(), matchController, resources());
                matchSessionRegistry.attachArenaRuntime(activeSessionId, arenaRuntime);
            }
            state = State.WAITING;
            matchStartedAt = null;
        }, 200L));
    }

    // ---------- blocks ----------

    private static String blockKey(Block b) {
        return b.getWorld().getName() + ":" + b.getX() + ":" + b.getY() + ":" + b.getZ();
    }

    /** The arena runtime is the source of truth for player-placed terrain. */
    private boolean trackPlacedBlock(Block block) {
        String key = blockKey(block);
        if (arenaRuntime != null) return arenaRuntime.trackPlacedBlock(key);
        if (matchController != null) return matchController.trackPlacedBlock(key);
        return gameplayState != null && gameplayState.trackPlacedBlock(key);
    }

    /** Removes a tracked block atomically and reports whether it belonged to this match. */
    private boolean untrackPlacedBlock(Block block) {
        String key = blockKey(block);
        if (arenaRuntime != null) return arenaRuntime.untrackPlacedBlock(key);
        if (matchController != null) return matchController.untrackPlacedBlock(key);
        return gameplayState != null && gameplayState.untrackPlacedBlock(key);
    }

    private BwTeam bedOwner(Block b) {
        BwTeam best = null;
        double bd = 3;
        for (BwTeam t : resources().teams.values()) {
            if (t.bed == null) continue;
            double d = t.bed.getBlock().getLocation().distanceSquared(b.getLocation());
            if (d <= bd) { bd = d; best = t; }
        }
        return best;
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (!ownsMatchWorld(e.getBlock().getWorld())) return;
        Player p = e.getPlayer();
        BwTeam mine = teamOf(p.getUniqueId());
        Block b = e.getBlock();
        if (state != State.PLAYING || mine == null) { e.setCancelled(true); return; }
        // The map-importer protects map terrain globally; BedWars explicitly re-allows
        // only valid in-match bed destruction and player-placed block removal below.
        if (Tag.BEDS.isTagged(b.getType())) {
            BwTeam owner = bedOwner(b);
            e.setDropItems(false);
            if (owner == null) { e.setCancelled(true); return; }
            if (owner == mine) {
                e.setCancelled(true);
                p.sendMessage(MM.deserialize("<red>You can't break your own bed."));
                return;
            }
            if (!owner.active) return;
            e.setCancelled(false);
            owner.bedAlive = false;
            if (matchController != null) matchController.destroyBed(owner.name);
            else gameplayState.destroyBed(owner.name);
            broadcast("<gray>" + owner.label() + " Bed <gray>was destroyed by " + mine.tag() + p.getName());
            for (UUID id : owner.alive) {
                Player o = Bukkit.getPlayer(id);
                if (o != null) o.showTitle(Title.title(MM.deserialize("<red><bold>BED DESTROYED"), MM.deserialize("<gray>You will no longer respawn"),
                        Title.Times.times(Duration.ZERO, Duration.ofSeconds(3), Duration.ofMillis(500))));
            }
            return;
        }
        if (!untrackPlacedBlock(b)) e.setCancelled(true);
        else e.setCancelled(false);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (!ownsMatchWorld(e.getBlock().getWorld())) return;
        Player p = e.getPlayer();
        if (state != State.PLAYING || teamOf(p.getUniqueId()) == null) { e.setCancelled(true); return; }
        Block b = e.getBlockPlaced();
        if (b.getY() > getConfig().getInt("max-build-y", 319)) {
            e.setCancelled(true);
            return;
        }
        if (b.getType() == Material.TNT) {
            e.setCancelled(true);
            ItemStack hand = e.getItemInHand();
            hand.setAmount(hand.getAmount() - 1);
            TNTPrimed tnt = world.spawn(b.getLocation().add(0.5, 0, 0.5), TNTPrimed.class);
            tnt.setFuseTicks(50);
            tnt.setSource(p);
            return;
        }
        // Map Importer cancels edits in managed map worlds at LOWEST priority.
        // Re-enable only a validated, active BedWars participant's normal placement.
        e.setCancelled(false);
        if (!trackPlacedBlock(b)) {
            e.setCancelled(true);
            getLogger().warning("Could not register placed block in the owning BedWars runtime: " + blockKey(b));
        }
    }

    @EventHandler
    public void onExplode(EntityExplodeEvent e) {
        if (!ownsMatchWorld(e.getLocation().getWorld())) return;
        e.blockList().removeIf(b -> !untrackPlacedBlock(b));
    }

    // ---------- combat ----------

    private Player attacker(org.bukkit.entity.Entity en) {
        if (en instanceof Player pl) return pl;
        if (en instanceof TNTPrimed t && t.getSource() instanceof Player pl) return pl;
        if (en instanceof Projectile pr && pr.getShooter() instanceof Player pl) return pl;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || !ownsMatchWorld(p.getWorld()) || !ownsMatchPlayer(p.getUniqueId())) return;
        BwTeam mine = teamOf(p.getUniqueId());
        if (state != State.PLAYING || mine == null || p.getGameMode() == GameMode.SPECTATOR) { e.setCancelled(true); return; }
        if (e instanceof EntityDamageByEntityEvent by) {
            Player a = attacker(by.getDamager());
            if (a != null) {
                BwTeam at = teamOf(a.getUniqueId());
                if (at == null || at == mine) { e.setCancelled(true); return; }
                if (arenaRuntime != null) arenaRuntime.recordHit(p.getUniqueId(), a.getUniqueId(), System.currentTimeMillis());
            }
        }
        if (p.getHealth() - e.getFinalDamage() <= 0) {
            e.setCancelled(true);
            handleDeath(p);
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!ownsMatchWorld(p.getWorld()) || !ownsMatchPlayer(p.getUniqueId())) return;
        if (e.getTo().getY() >= getConfig().getDouble("void-y", 0)) return;
        if (state == State.PLAYING && teamOf(p.getUniqueId()) != null && p.getGameMode() != GameMode.SPECTATOR) handleDeath(p);
        else if (p.getGameMode() != GameMode.SPECTATOR) p.teleport(resources().waitingSpawn);
    }

    @EventHandler
    public void onFood(FoodLevelChangeEvent e) { if (e.getEntity() instanceof Player p && ownsMatchWorld(p.getWorld()) && ownsMatchPlayer(p.getUniqueId()) && state != State.PLAYING) e.setCancelled(true); }

    @EventHandler
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && ownsMatchWorld(p.getWorld()) && ownsMatchPlayer(p.getUniqueId()) && p.getGameMode() == GameMode.SPECTATOR) e.setCancelled(true);
    }

    // ---------- shop ----------

    @EventHandler
    public void onNpc(PlayerInteractEntityEvent e) {
        if (!ownsMatchWorld(e.getPlayer().getWorld()) || !ownsMatchPlayer(e.getPlayer().getUniqueId()) || !resources().shopNpcIds.contains(e.getRightClicked().getUniqueId())) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (teamOf(e.getPlayer().getUniqueId()) != null) openShop(e.getPlayer());
    }

    private Material woolOf(BwTeam t) { return Material.valueOf(t.dye.name() + "_WOOL"); }

    private void openShop(Player p) {
        BwTeam t = teamOf(p.getUniqueId());
        Inventory inv = Bukkit.createInventory(new ShopHolder(), 27, MM.deserialize("<dark_gray>Item Shop"));
        for (int i = 0; i < shop.size() && i < 27; i++) {
            ShopItem s = shop.get(i);
            ItemStack it = new ItemStack(s.wool() && t != null ? woolOf(t) : s.give(), s.amount());
            ItemMeta meta = it.getItemMeta();
            meta.displayName(MM.deserialize("<white>" + s.name()).decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(MM.deserialize("<gray>Cost: <gold>" + s.price() + " " + pretty(s.cost())).decoration(TextDecoration.ITALIC, false)));
            it.setItemMeta(meta);
            inv.setItem(i, it);
        }
        p.openInventory(inv);
    }

    private int count(Player p, Material m) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && it.getType() == m) n += it.getAmount();
        return n;
    }

    private void buy(Player p, ShopItem s) {
        BwTeam t = teamOf(p.getUniqueId());
        if (t == null) return;
        if (count(p, s.cost()) < s.price()) {
            p.sendMessage(MM.deserialize("<red>Not enough " + pretty(s.cost()) + "."));
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }
        p.getInventory().removeItem(new ItemStack(s.cost(), s.price()));
        if (s.armor() != null) {
            if (arenaRuntime != null) arenaRuntime.setArmorTier(p.getUniqueId(), s.armor());
            gameplayState.setArmorTier(p.getUniqueId(), switch (s.armor()) {
                case "CHAINMAIL" -> 1;
                case "IRON" -> 2;
                case "DIAMOND" -> 3;
                default -> throw new IllegalArgumentException("Unknown armor tier: " + s.armor());
            });
            p.getInventory().setLeggings(new ItemStack(Material.valueOf(s.armor() + "_LEGGINGS")));
            p.getInventory().setBoots(new ItemStack(Material.valueOf(s.armor() + "_BOOTS")));
        } else {
            Material m = s.wool() ? woolOf(t) : s.give();
            p.getInventory().addItem(new ItemStack(m, s.amount())).values()
                    .forEach(left -> p.getWorld().dropItem(p.getLocation(), left));
        }
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getView().getTopInventory().getHolder() instanceof ShopHolder) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            int i = e.getSlot();
            if (i >= 0 && i < shop.size()) buy(p, shop.get(i));
            return;
        }
        if (ownsMatchPlayer(p.getUniqueId()) && state != State.PLAYING) e.setCancelled(true);
    }

    // ---------- scoreboard ----------

    private void refreshBoards() {
        List<String> lines = new ArrayList<>();
        lines.add("");
        if (state == State.PLAYING || state == State.ENDING) {
            for (BwTeam t : resources().teams.values()) {
                if (!t.active) continue;
                String status = t.bedAlive ? "<green>\u2714" : !t.alive.isEmpty() ? "<yellow>" + t.alive.size() : "<red>\u2718";
                lines.add(t.label() + " <white>" + status);
            }
        } else {
            lines.add("<white>Players: <green>" + players().size() + "/" + maxPlayers());
            lines.add(state == State.STARTING ? "<white>Starting in <green>" + countdownLeft + "s" : "<gray>Waiting for players...");
        }
        lines.add("");
        lines.add("<yellow>" + getConfig().getString("ip", "play.example.net"));
        for (UUID id : new HashSet<>(players())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) updateBoard(p, lines);
        }
    }

    private void updateBoard(Player p, List<String> lines) {
        Scoreboard sb = resources().scoreboards.computeIfAbsent(p.getUniqueId(), id -> {
            Scoreboard s = Bukkit.getScoreboardManager().getNewScoreboard();
            Objective o = s.registerNewObjective("bw", Criteria.DUMMY, MM.deserialize("<gold><bold>BEDWARS"));
            o.setDisplaySlot(DisplaySlot.SIDEBAR);
            resources().assignScoreboard(p, s);
            return s;
        });
        Objective o = sb.getObjective("bw");
        if (o == null) return;
        for (int i = 0; i < 15; i++) {
            String entry = "\u00a7" + Integer.toHexString(i) + "\u00a7r";
            if (i >= lines.size()) {
                o.getScore(entry).resetScore();
                continue;
            }
            org.bukkit.scoreboard.Team t = sb.getTeam("l" + i);
            if (t == null) { t = sb.registerNewTeam("l" + i); t.addEntry(entry); }
            t.prefix(MM.deserialize(lines.get(i)));
            o.getScore(entry).setScore(lines.size() - i);
        }
    }
}
