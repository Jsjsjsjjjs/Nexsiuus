package dev.nexus.ffa;

import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Free-for-all: instant respawn with a fixed kit, spawn protection, kill streaks, persistent stats. */
public final class Ffa extends JavaPlugin implements Listener, CommandExecutor {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String PREFIX = "<dark_gray>[<red>FFA<dark_gray>] <gray>";

    private record Hit(UUID by, long at) {}

    private final Map<UUID, Long> protectedUntil = new HashMap<>();
    private final Map<UUID, Hit> lastHit = new HashMap<>();
    private final Map<UUID, Integer> streak = new HashMap<>();
    /** Selected FFA ruleset per player; different rulesets cannot damage one another. */
    private final Map<UUID, String> modeByPlayer = new HashMap<>();
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private final List<String> activeMapWorlds = new ArrayList<>();
    private final Random rnd = new Random();
    private File dataFile;
    private YamlConfiguration data;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "stats.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        loadConfiguredMaps();
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("ffa").setExecutor(this);
        getServer().getScheduler().runTaskTimer(this, this::refreshBoards, 20L, 20L);
        getServer().getScheduler().runTaskTimer(this, this::saveData, 6000L, 6000L);
        int rotationSeconds = getConfig().getInt("rotation-seconds", 0);
        if (rotationSeconds > 0) {
            getServer().getScheduler().runTaskTimer(this, new Runnable() {
                private int elapsed;
                @Override public void run() {
                    if (++elapsed < rotationSeconds) return;
                    elapsed = 0;
                    rotateMap(null);
                }
            }, 20L, 20L);
            getLogger().info("Automatic FFA map rotation enabled: every " + rotationSeconds + " seconds.");
        }
    }

    @Override
    public void onDisable() { saveData(); }

    /** Loads only explicitly configured FFA worlds; absent folders are left untouched. */
    private void loadConfiguredMaps() {
        List<String> configured = runtimeFfaWorlds();
        if (configured.isEmpty()) configured = getConfig().getStringList("maps");
        activeMapWorlds.clear();
        for (String name : configured) {
            if (name == null || !name.matches("[A-Za-z0-9_-]{1,64}")) {
                getLogger().warning("Ignoring invalid FFA world name: " + name);
                continue;
            }
            if (Bukkit.getWorld(name) != null) { activeMapWorlds.add(name); continue; }
            File folder = new File(Bukkit.getWorldContainer(), name);
            if (!folder.isDirectory()) {
                getLogger().warning("FFA map folder missing; skipping " + name + ". Import it with NEXUS Map Importer first.");
                continue;
            }
            World world = Bukkit.createWorld(new WorldCreator(name));
            if (world == null) getLogger().warning("Could not load FFA world " + name);
            else { activeMapWorlds.add(name); getLogger().info("Loaded FFA map world " + name); }
        }
        String active = activeWorldName();
        if (!activeMapWorlds.contains(active) && !activeMapWorlds.isEmpty()) {
            getConfig().set("active-world", activeMapWorlds.get(0));
            saveConfig();
            getLogger().info("Selected first available verified FFA map: " + activeMapWorlds.get(0));
        } else if (!active.isBlank() && Bukkit.getWorld(active) == null) {
            getLogger().warning("Configured active-world '" + active + "' is not loaded; no verified FFA world is currently available.");
        }
    }


    /** Uses the map-importer runtime registry when present; falls back to explicit config for older installs. */
    private List<String> runtimeFfaWorlds() {
        if (!getConfig().getBoolean("use-runtime-registry", true)) return List.of();
        File registryFile = new File(Bukkit.getWorldContainer(),
                getConfig().getString("runtime-registry", "maps/generated/runtime-map-registry.yml"));
        if (!registryFile.isFile()) return List.of();
        YamlConfiguration registry = YamlConfiguration.loadConfiguration(registryFile);
        List<String> worlds = new ArrayList<>();
        for (Map<?, ?> row : registry.getMapList("maps")) {
            Object category = row.get("category"), world = row.get("world"), enabled = row.get("enabled"), verified = row.get("verified");
            if (category == null || world == null || !"ffa".equalsIgnoreCase(category.toString())) continue;
            if (!Boolean.TRUE.equals(enabled) || !Boolean.TRUE.equals(verified)) continue;
            String name = world.toString();
            if (name.matches("[A-Za-z0-9_-]{1,64}") && !worlds.contains(name)) worlds.add(name);
        }
        if (worlds.isEmpty()) getLogger().warning("Runtime map registry exists but contains no verified FFA maps; falling back to config.yml maps list.");
        else getLogger().info("Discovered " + worlds.size() + " verified FFA maps from the NEXUS runtime registry.");
        return worlds;
    }

    private void saveData() {
        try { data.save(dataFile); } catch (IOException ex) { getLogger().warning("Could not save stats: " + ex.getMessage()); }
    }

    // ---------- helpers ----------

    private void msg(Player p, String s) { p.sendMessage(MM.deserialize(PREFIX + s)); }

    private int stat(UUID id, String key) { return data.getInt("players." + id + "." + key); }

    private void add(Player p, String key, int n) {
        data.set("players." + p.getUniqueId() + ".name", p.getName());
        data.set("players." + p.getUniqueId() + "." + key, stat(p.getUniqueId(), key) + n);
    }

    private boolean canBuild(Player p) { return p.hasPermission("ffa.admin") && p.getGameMode() == GameMode.CREATIVE; }

    private Location parse(String s) {
        try {
            String[] a = s.split(",");
            World w = Bukkit.getWorld(a[0].trim());
            if (w == null) return null;
            return new Location(w, Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]),
                    Float.parseFloat(a[4]), Float.parseFloat(a[5]));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private String activeWorldName() {
        return getConfig().getString("active-world", "").trim();
    }

    private World activeWorld() {
        String name = activeWorldName();
        if (!name.isBlank() && activeMapWorlds.contains(name)) {
            World selected = Bukkit.getWorld(name);
            if (selected != null) return selected;
        }
        // Never fall back to the first server world: in the single-server topology that
        // is commonly the lobby, and an unavailable FFA map must not spill players there.
        for (String candidate : activeMapWorlds) {
            World loaded = Bukkit.getWorld(candidate);
            if (loaded != null) return loaded;
        }
        return null;
    }

    private List<Location> spawns() {
        List<Location> configured = new ArrayList<>();
        World selected = activeWorld();
        for (String value : getConfig().getStringList("spawns")) {
            Location location = parse(value);
            if (location != null && (selected == null || location.getWorld().equals(selected))) configured.add(location);
        }
        // Explicit operator-configured spawns always win. Otherwise consume the
        // verified map-importer metadata, translating schematic-relative points
        // by the same offset used for the imported world's spawn location.
        if (!configured.isEmpty() || selected == null) return configured;
        List<Location> metadataSpawns = metadataSpawns(selected);
        return metadataSpawns.isEmpty() ? List.of(selected.getSpawnLocation()) : metadataSpawns;
    }

    private List<Location> metadataSpawns(World selected) {
        File registryFile = new File(Bukkit.getWorldContainer(),
                getConfig().getString("runtime-registry", "maps/generated/runtime-map-registry.yml"));
        if (!registryFile.isFile()) return List.of();
        YamlConfiguration registry = YamlConfiguration.loadConfiguration(registryFile);
        for (Map<?, ?> row : registry.getMapList("maps")) {
            Object category = row.get("category"), worldName = row.get("world"), rawMetadata = row.get("metadata");
            if (category == null || !"ffa".equalsIgnoreCase(category.toString())
                    || worldName == null || !selected.getName().equalsIgnoreCase(worldName.toString())
                    || !(rawMetadata instanceof Map<?, ?> metadata)) continue;
            Object rawSpawns = metadata.get("spawns");
            if (!(rawSpawns instanceof List<?> points) || points.isEmpty()) return List.of();
            List<double[]> coordinates = new ArrayList<>();
            for (Object point : points) {
                if (!(point instanceof List<?> values) || values.size() < 3) continue;
                if (!(values.get(0) instanceof Number x) || !(values.get(1) instanceof Number y)
                        || !(values.get(2) instanceof Number z)) continue;
                double px = x.doubleValue(), py = y.doubleValue(), pz = z.doubleValue();
                if (!Double.isFinite(px) || !Double.isFinite(py) || !Double.isFinite(pz)) continue;
                coordinates.add(new double[]{px, py, pz,
                        values.size() > 3 && values.get(3) instanceof Number yaw ? yaw.doubleValue() : 0.0,
                        values.size() > 4 && values.get(4) instanceof Number pitch ? pitch.doubleValue() : 0.0});
            }
            if (coordinates.isEmpty()) return List.of();
            Object rawOrigin = row.get("paste-origin");
            if (!(rawOrigin instanceof List<?> origin) || origin.size() < 3
                    || !(origin.get(0) instanceof Number originX)
                    || !(origin.get(1) instanceof Number originY)
                    || !(origin.get(2) instanceof Number originZ)) {
                getLogger().warning("FFA metadata for " + selected.getName() + " has no valid importer paste-origin; using world spawn.");
                return List.of(selected.getSpawnLocation());
            }
            double dx = originX.doubleValue(), dy = originY.doubleValue(), dz = originZ.doubleValue();
            List<Location> result = new ArrayList<>(coordinates.size());
            for (double[] point : coordinates) {
                result.add(new Location(selected, point[0] + dx, point[1] + dy, point[2] + dz,
                        (float) point[3], (float) point[4]));
            }
            return result;
        }
        return List.of();
    }

    /** Picks the candidate spawn that is farthest from every other player, then lifts it out of any blocks. */
    private Location pickSpawn(Player p) {
        World selected = activeWorld();
        if (selected == null) return null;
        List<Location> all = spawns();
        if (all.isEmpty()) return selected.getSpawnLocation();
        Location best = null;
        double bestDist = -1;
        for (int i = 0; i < Math.min(6, all.size()); i++) {
            Location c = all.get(rnd.nextInt(all.size()));
            double nearest = Double.MAX_VALUE;
            for (Player o : Bukkit.getOnlinePlayers()) {
                if (o.equals(p) || o.getWorld() != c.getWorld() || o.getGameMode() == GameMode.SPECTATOR) continue;
                nearest = Math.min(nearest, o.getLocation().distanceSquared(c));
            }
            if (nearest > bestDist) { bestDist = nearest; best = c; }
        }
        Location l = best.clone();
        for (int i = 0; i < 12; i++) {
            Block b = l.getBlock();
            if (b.isPassable() && b.getRelative(0, 1, 0).isPassable()) break;
            l.add(0, 1, 0);
        }
        return l;
    }

    private String modeKey(UUID player) {
        return modeByPlayer.computeIfAbsent(player, id -> {
            String saved = data.getString("players." + id + ".mode", getConfig().getString("default-mode", "sword"));
            return validMode(saved) ? saved.toLowerCase(java.util.Locale.ROOT) : "sword";
        });
    }

    private boolean validMode(String mode) {
        return mode != null && mode.matches("[a-z0-9_-]{1,24}")
                && getConfig().isConfigurationSection("modes." + mode.toLowerCase(java.util.Locale.ROOT));
    }

    private void giveKit(Player p) {
        p.getInventory().clear();
        for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        String mode = modeKey(p.getUniqueId());
        String kitPath = "modes." + mode + ".kit";
        List<String> items = getConfig().getStringList(kitPath + ".items");
        if (items.isEmpty()) items = getConfig().getStringList("kit.items");
        for (String s : items) {
            try {
                String[] a = s.split(":");
                Material m = Material.matchMaterial(a[0]);
                if (m != null) p.getInventory().addItem(new ItemStack(m, a.length > 1 ? Integer.parseInt(a[1].trim()) : 1));
            } catch (RuntimeException ex) {
                getLogger().warning("Bad kit item: " + s);
            }
        }
        ConfigurationSection arm = getConfig().getConfigurationSection(kitPath + ".armor");
        if (arm == null) arm = getConfig().getConfigurationSection("kit.armor");
        if (arm != null) {
            p.getInventory().setHelmet(piece(arm.getString("helmet")));
            p.getInventory().setChestplate(piece(arm.getString("chestplate")));
            p.getInventory().setLeggings(piece(arm.getString("leggings")));
            p.getInventory().setBoots(piece(arm.getString("boots")));
        }
    }

    private ItemStack piece(String n) {
        Material m = n == null ? null : Material.matchMaterial(n);
        return m == null ? null : new ItemStack(m);
    }

    private boolean isFfaWorld(World world) {
        return world != null && activeMapWorlds.contains(world.getName());
    }

    private void spawn(Player p) {
        Location destination = pickSpawn(p);
        if (destination == null) {
            msg(p, "<red>No verified FFA map is currently available. Please try again later.");
            return;
        }
        modeKey(p.getUniqueId());
        p.setGameMode(GameMode.SURVIVAL);
        p.setHealth(20);
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.teleport(destination);
        giveKit(p);
        protectedUntil.put(p.getUniqueId(), System.currentTimeMillis() + getConfig().getInt("protection-seconds", 3) * 1000L);
        p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.2f);
    }

    private boolean isProtected(Player p) {
        Long t = protectedUntil.get(p.getUniqueId());
        return t != null && t > System.currentTimeMillis();
    }

    private Player attacker(Entity en) {
        if (en instanceof Player pl) return pl;
        if (en instanceof Projectile pr && pr.getShooter() instanceof Player pl) return pl;
        return null;
    }

    // ---------- death handling ----------

    private void die(Player victim, Player killer) {
        UUID vid = victim.getUniqueId();
        lastHit.remove(vid);
        add(victim, "deaths", 1);
        int lost = streak.getOrDefault(vid, 0);
        streak.put(vid, 0);
        if (killer != null && !killer.equals(victim)) {
            UUID kid = killer.getUniqueId();
            add(killer, "kills", 1);
            int st = streak.merge(kid, 1, Integer::sum);
            if (st > stat(kid, "best_streak")) data.set("players." + kid + ".best_streak", st);
            killer.setHealth(Math.min(killer.getMaxHealth(), killer.getHealth() + getConfig().getInt("kill-heal", 8)));
            killer.getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE));
            killer.playSound(killer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.3f);
            msg(killer, "You killed <white>" + victim.getName() + " <gray>(streak " + st + ")");
            msg(victim, "Killed by <white>" + killer.getName() + (lost >= 3 ? " <gray>(ended your " + lost + " streak)" : ""));
            if (st % 5 == 0) for (Player o : Bukkit.getOnlinePlayers()) {
                if (isFfaWorld(o.getWorld())) msg(o, "<gold>" + killer.getName() + " <yellow>is on a <red><bold>" + st + " <yellow>kill streak!");
            }
        } else {
            msg(victim, "You died.");
        }
        victim.showTitle(Title.title(MM.deserialize("<red><bold>YOU DIED"), MM.deserialize(""),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(700), Duration.ofMillis(200))));
        spawn(victim);
    }

    private Player recentAttacker(UUID victim) {
        Hit h = lastHit.get(victim);
        if (h == null || System.currentTimeMillis() - h.at() > getConfig().getInt("combat-seconds", 10) * 1000L) return null;
        return Bukkit.getPlayer(h.by());
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || !isFfaWorld(p.getWorld())) return;
        if (isProtected(p)) { e.setCancelled(true); return; }
        Player killer = null;
        if (e instanceof EntityDamageByEntityEvent by) {
            killer = attacker(by.getDamager());
            if (killer != null && killer.equals(p)) killer = null;
            if (killer != null && (!isFfaWorld(killer.getWorld())
                    || !modeKey(killer.getUniqueId()).equals(modeKey(p.getUniqueId())))) {
                e.setCancelled(true);
                return;
            }
            if (killer != null) {
                protectedUntil.remove(killer.getUniqueId());
                lastHit.put(p.getUniqueId(), new Hit(killer.getUniqueId(), System.currentTimeMillis()));
            }
        }
        if (p.getHealth() - e.getFinalDamage() <= 0) {
            e.setCancelled(true);
            die(p, killer != null ? killer : recentAttacker(p.getUniqueId()));
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!isFfaWorld(p.getWorld())) return;
        if (e.getTo().getY() < getConfig().getDouble("void-y", 0) && p.getGameMode() == GameMode.SURVIVAL) {
            die(p, recentAttacker(p.getUniqueId()));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!getConfig().getBoolean("single-server-mode", false)) {
            e.joinMessage(null);
            spawn(e.getPlayer());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (!getConfig().getBoolean("single-server-mode", false)) e.quitMessage(null);
        UUID id = p.getUniqueId();
        boolean hadFfaState = isFfaWorld(p.getWorld()) || lastHit.containsKey(id) || streak.containsKey(id)
                || modeByPlayer.containsKey(id);
        if (!hadFfaState) return;
        Player attacker = recentAttacker(id);
        if (attacker != null) {
            add(p, "deaths", 1);
            add(attacker, "kills", 1);
            msg(attacker, "<white>" + p.getName() + " <gray>left mid-fight. Kill credited.");
        }
        saveData();
        lastHit.remove(id);
        streak.remove(id);
        modeByPlayer.remove(id);
        protectedUntil.remove(id);
        boards.remove(id);
    }

    @EventHandler public void onBreak(BlockBreakEvent e) { if (isFfaWorld(e.getBlock().getWorld()) && !canBuild(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onPlace(BlockPlaceEvent e) { if (isFfaWorld(e.getBlock().getWorld()) && !canBuild(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onDrop(PlayerDropItemEvent e) { if (isFfaWorld(e.getPlayer().getWorld()) && !canBuild(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onHunger(FoodLevelChangeEvent e) { if (e.getEntity() instanceof Player p && isFfaWorld(p.getWorld())) e.setCancelled(true); }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p && isFfaWorld(p.getWorld()) && !canBuild(p) && e.getSlotType() == org.bukkit.event.inventory.InventoryType.SlotType.ARMOR) e.setCancelled(true);
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && isFfaWorld(p.getWorld()) && !canBuild(p) && e.getItem().getItemStack().getType() != Material.ARROW) e.setCancelled(true);
    }

    // ---------- scoreboard ----------

    private void refreshBoards() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isFfaWorld(p.getWorld())) continue;
            UUID id = p.getUniqueId();
            int k = stat(id, "kills");
            int d = stat(id, "deaths");
            List<String> lines = List.of("", "<white>Kills: <green>" + k, "<white>Deaths: <red>" + d,
                    "<white>K/D: <aqua>" + String.format("%.2f", d == 0 ? k : (double) k / d),
                    "<white>Streak: <gold>" + streak.getOrDefault(id, 0), "<white>Best: <yellow>" + stat(id, "best_streak"),
                    "", "<yellow>" + getConfig().getString("ip", "play.example.net"));
            Scoreboard sb = boards.computeIfAbsent(id, x -> {
                Scoreboard s = Bukkit.getScoreboardManager().getNewScoreboard();
                Objective o = s.registerNewObjective("ffa", Criteria.DUMMY, MM.deserialize("<red><bold>FFA"));
                o.setDisplaySlot(DisplaySlot.SIDEBAR);
                p.setScoreboard(s);
                return s;
            });
            Objective o = sb.getObjective("ffa");
            if (o == null) continue;
            for (int i = 0; i < lines.size(); i++) {
                String entry = "\u00a7" + Integer.toHexString(i) + "\u00a7r";
                Team t = sb.getTeam("l" + i);
                if (t == null) { t = sb.registerNewTeam("l" + i); t.addEntry(entry); }
                t.prefix(MM.deserialize(lines.get(i)));
                o.getScore(entry).setScore(lines.size() - i);
            }
        }
    }

    // ---------- commands ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] a) {
        if (!(sender instanceof Player p)) return true;
        String sub = a.length > 0 ? a[0].toLowerCase() : "stats";
        switch (sub) {
            case "mode" -> {
                if (a.length < 2) {
                    msg(p, "Your FFA mode: <white>" + modeKey(p.getUniqueId()) + "<gray>. Available: "
                            + String.join(", ", getConfig().getConfigurationSection("modes") == null
                            ? List.of("sword") : getConfig().getConfigurationSection("modes").getKeys(false)));
                    break;
                }
                String selected = a[1].toLowerCase(java.util.Locale.ROOT);
                if (!validMode(selected)) { msg(p, "Unknown FFA mode. Check <yellow>/ffa mode<gray>."); break; }
                modeByPlayer.put(p.getUniqueId(), selected);
                data.set("players." + p.getUniqueId() + ".mode", selected);
                saveData();
                if (isFfaWorld(p.getWorld())) spawn(p);
                msg(p, "Selected FFA mode <white>" + selected + "<gray>.");
            }
            case "join" -> {
                if (getConfig().getBoolean("single-server-mode", false)) spawn(p);
                else msg(p, "You are already on the FFA server.");
            }
            case "maps" -> listMaps(p);
            case "map" -> {
                if (!p.hasPermission("ffa.admin")) { msg(p, "No permission."); break; }
                if (a.length < 2) { msg(p, "Usage: /ffa map <world-name>"); break; }
                World selected = Bukkit.getWorld(a[1]);
                if (selected == null || !activeMapWorlds.contains(selected.getName())) {
                    msg(p, "That world is not a loaded, verified FFA map."); break;
                }
                getConfig().set("active-world", selected.getName());
                saveConfig();
                for (Player online : Bukkit.getOnlinePlayers()) if (isFfaWorld(online.getWorld())) spawn(online);
                msg(p, "Active map changed to <white>" + selected.getName() + "<gray>. All online players respawned.");
            }
            case "rotate" -> {
                if (!p.hasPermission("ffa.admin")) { msg(p, "No permission."); break; }
                rotateMap(p);
            }
            case "stats" -> {
                int k = stat(p.getUniqueId(), "kills");
                int d = stat(p.getUniqueId(), "deaths");
                msg(p, "Kills <green>" + k + " <gray>Deaths <red>" + d + " <gray>Best streak <gold>" + stat(p.getUniqueId(), "best_streak"));
            }
            case "top" -> top(p);
            case "addspawn", "clearspawns", "reload" -> admin(p, sub);
            default -> msg(p, "/ffa [join | mode [name] | stats | top | maps] <gray>| admin: map <world>, rotate");
        }
        return true;
    }


    private void listMaps(Player p) {
        List<String> maps = activeMapWorlds;
        String active = activeWorldName();
        msg(p, "Available maps <gray>(active: <white>" + (active.isBlank() ? "default" : active) + "<gray>)");
        if (maps.isEmpty()) { msg(p, "No maps configured. Add imported world names under maps in config.yml."); return; }
        for (String name : maps) {
            World w = Bukkit.getWorld(name);
            msg(p, (name.equals(active) ? "<green>▶ " : "<gray>• ") + "<white>" + name + " <dark_gray>- " + (w == null ? "<red>not loaded" : "<green>loaded"));
        }
    }

    private void rotateMap(CommandSender sender) {
        List<String> maps = activeMapWorlds;
        if (maps.isEmpty()) { if (sender != null) sender.sendMessage("No verified FFA maps available."); return; }
        int current = maps.indexOf(activeWorldName());
        for (int offset = 1; offset <= maps.size(); offset++) {
            String candidate = maps.get((Math.max(current, -1) + offset) % maps.size());
            World w = Bukkit.getWorld(candidate);
            if (w == null) continue;
            getConfig().set("active-world", candidate);
            saveConfig();
            for (Player online : Bukkit.getOnlinePlayers()) if (isFfaWorld(online.getWorld())) spawn(online);
            if (sender != null) {
                if (sender instanceof Player player) msg(player, "Rotated FFA to <white>" + candidate + "<gray>.");
                else sender.sendMessage("Rotated FFA to " + candidate + ".");
            } else {
                getLogger().info("Automatic map rotation selected " + candidate);
            }
            return;
        }
        if (sender instanceof Player player) msg(player, "None of the configured FFA worlds are loaded. Import/load them first.");
        else if (sender != null) sender.sendMessage("None of the configured FFA worlds are loaded. Import/load them first.");
    }

    private void top(Player p) {
        record Row(String name, int kills) {}
        List<Row> rows = new ArrayList<>();
        ConfigurationSection ps = data.getConfigurationSection("players");
        if (ps != null) for (String id : ps.getKeys(false)) rows.add(new Row(ps.getString(id + ".name", "?"), ps.getInt(id + ".kills")));
        rows.sort(Comparator.comparingInt(Row::kills).reversed());
        p.sendMessage(MM.deserialize(PREFIX + "<red><bold>Top kills"));
        for (int i = 0; i < Math.min(10, rows.size()); i++) {
            p.sendMessage(MM.deserialize("<yellow>" + (i + 1) + ". <white>" + rows.get(i).name() + " <gray>- <green>" + rows.get(i).kills()));
        }
        if (rows.isEmpty()) p.sendMessage(MM.deserialize("<gray>No kills yet."));
    }

    private void admin(Player p, String sub) {
        if (!p.hasPermission("ffa.admin")) { msg(p, "No permission."); return; }
        switch (sub) {
            case "addspawn" -> {
                Location l = p.getLocation();
                List<String> list = new ArrayList<>(getConfig().getStringList("spawns"));
                list.add(l.getWorld().getName() + "," + l.getX() + "," + l.getY() + "," + l.getZ() + "," + l.getYaw() + "," + l.getPitch());
                getConfig().set("spawns", list);
                saveConfig();
                msg(p, "Spawn #" + list.size() + " added.");
            }
            case "clearspawns" -> {
                getConfig().set("spawns", new ArrayList<String>());
                saveConfig();
                msg(p, "Spawns cleared.");
            }
            default -> {
                reloadConfig();
                msg(p, "Config reloaded.");
            }
        }
    }
}
