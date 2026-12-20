package dev.nexus.practice;

import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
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
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * NEXUS Practice: kit-based 1v1 duels. Unranked queues and direct challenges work with no database;
 * ranked queues (Elo, ladder, streaks, rivalries) need MySQL and run all JDBC off the main thread.
 */
public final class Practice extends JavaPlugin implements Listener, CommandExecutor {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String PREFIX = "<dark_gray>[<aqua>Practice<dark_gray>] <gray>";

    record Kit(String name, Material icon, boolean ranked, List<String> items, Map<String, String> armor,
               boolean damage, int hitGoal, boolean liquidLoss, String fillPotion, List<String> effects) {}

    private record Entry(UUID id, String key, int rating, long since) {}

    private record Request(UUID from, String kit, long at) {}

    private static final class MenuHolder implements InventoryHolder {
        final boolean ranked;
        final List<String> kits;
        MenuHolder(boolean ranked, List<String> kits) { this.ranked = ranked; this.kits = kits; }
        @Override public Inventory getInventory() { return null; }
    }

    private static final class Duel {
        final String arena;
        final String kit;
        final boolean ranked;
        final Player a;
        final Player b;
        final double minY;
        boolean live;
        boolean ended;
        int hitsA;
        int hitsB;
        Duel(String arena, String kit, boolean ranked, Player a, Player b, double minY) {
            this.arena = arena; this.kit = kit; this.ranked = ranked; this.a = a; this.b = b; this.minY = minY;
        }
        Player other(Player p) { return p.equals(a) ? b : a; }
    }

    private final Map<String, Kit> kits = new LinkedHashMap<>();
    private final Map<UUID, Duel> duels = new HashMap<>();
    private final Map<String, List<Entry>> queues = new HashMap<>();
    private final Map<UUID, Entry> queuedBy = new HashMap<>();
    private final Set<String> busy = new HashSet<>();
    private final Set<String> runtimeEligibleArenas = new HashSet<>();
    private boolean runtimeArenaFilterActive;
    private final Map<UUID, Request> requests = new HashMap<>();
    private Database db;
    private volatile boolean rankedReady;

    // ---------- setup ----------

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadKits();
        if (getConfig().getBoolean("database.enabled", false)) {
            try {
                db = new Database(getConfig().getString("database.url", ""), getConfig().getString("database.user", ""),
                        getConfig().getString("database.password", ""));
                db.init().whenComplete((v, ex) -> sync(() -> {
                    rankedReady = ex == null;
                    if (ex != null) getLogger().severe("Ranked disabled, database unavailable: " + ex.getMessage());
                    else getLogger().info("Ranked database ready.");
                }));
            } catch (RuntimeException ex) {
                getLogger().severe("Ranked disabled: " + ex.getMessage());
            }
        }
        getServer().getPluginManager().registerEvents(this, this);
        for (String c : List.of("queue", "ranked", "leave", "duel", "accept", "pvp")) {
            if (getCommand(c) != null) getCommand(c).setExecutor(this);
            else getLogger().severe("Command is missing from plugin.yml: " + c);
        }
        refreshRuntimePracticeArenas();
        validateArenas();
        getServer().getScheduler().runTaskTimer(this, this::matchmake, 20L, 20L);
    }

    @Override
    public void onDisable() {
        for (Duel d : new ArrayList<>(duels.values())) {
            for (Player p : List.of(d.a, d.b)) if (p.isOnline()) reset(p);
        }
        duels.clear();
        if (db != null) db.close();
    }


    /**
     * Reconciles configured duel arenas with the Map Importer's verified runtime registry.
     * Arena configuration is never deleted by reconciliation: unavailable entries are merely
     * excluded from matchmaking until their worlds become verified and available again.
     */
    private void refreshRuntimePracticeArenas() {
        runtimeEligibleArenas.clear();
        runtimeArenaFilterActive = false;
        if (!getConfig().getBoolean("use-runtime-registry", true)) return;
        File registryFile = new File(Bukkit.getWorldContainer(),
                getConfig().getString("runtime-registry", "maps/generated/runtime-map-registry.yml"));
        if (!registryFile.isFile()) {
            getLogger().info("Runtime map registry not found; retaining explicitly configured Practice arenas.");
            return;
        }
        runtimeArenaFilterActive = true;
        YamlConfiguration registry = YamlConfiguration.loadConfiguration(registryFile);
        Set<String> verifiedWorlds = new HashSet<>();
        for (Map<?, ?> row : registry.getMapList("maps")) {
            Object category = row.get("category"), worldValue = row.get("world");
            if (category == null || worldValue == null || !"practice".equalsIgnoreCase(category.toString())) continue;
            if (!Boolean.TRUE.equals(row.get("enabled")) || !Boolean.TRUE.equals(row.get("verified"))) continue;
            String worldName = worldValue.toString();
            if (!worldName.matches("[A-Za-z0-9_-]{1,64}")) continue;
            File folder = new File(Bukkit.getWorldContainer(), worldName);
            if (!folder.isDirectory() || !new File(folder, "level.dat").isFile()) continue;
            if (Bukkit.getWorld(worldName) == null && Bukkit.createWorld(new WorldCreator(worldName)) == null) {
                getLogger().warning("Verified Practice world could not be loaded: " + worldName);
                continue;
            }
            verifiedWorlds.add(worldName);
        }

        ConfigurationSection configured = getConfig().getConfigurationSection("arenas");
        if (configured == null) return;
        for (String arenaName : configured.getKeys(false)) {
            String first = getConfig().getString("arenas." + arenaName + ".1", "");
            String second = getConfig().getString("arenas." + arenaName + ".2", "");
            String worldOne = coordinateWorld(first);
            String worldTwo = coordinateWorld(second);
            if (worldOne != null && worldOne.equals(worldTwo) && verifiedWorlds.contains(worldOne)) {
                runtimeEligibleArenas.add(arenaName);
            } else {
                getLogger().warning("Practice arena '" + arenaName
                        + "' is temporarily unavailable: both spawns must reference the same verified imported Practice world. Configuration was preserved.");
            }
        }
        getLogger().info("Practice runtime registry: " + verifiedWorlds.size()
                + " verified world(s), " + runtimeEligibleArenas.size() + " eligible arena(s).");
    }

    private String coordinateWorld(String value) {
        if (value == null || value.isBlank()) return null;
        String[] parts = value.split(",", 2);
        String name = parts[0].trim();
        return name.matches("[A-Za-z0-9_-]{1,64}") ? name : null;
    }

    private void validateArenas() {
        ConfigurationSection arenas = getConfig().getConfigurationSection("arenas");
        if (arenas == null || arenas.getKeys(false).isEmpty()) {
            getLogger().warning("No practice arenas configured. Duels will remain queued until an arena is configured.");
            return;
        }
        for (String name : arenas.getKeys(false)) {
            ConfigurationSection arena = arenas.getConfigurationSection(name);
            if (arena == null || loc(arena.getString("1")) == null || loc(arena.getString("2")) == null) {
                getLogger().warning("Practice arena '" + name + "' has missing/invalid spawns or its world is not loaded.");
            }
        }
    }

    private void loadKits() {
        kits.clear();
        ConfigurationSection s = getConfig().getConfigurationSection("kits");
        if (s == null) return;
        for (String k : s.getKeys(false)) {
            ConfigurationSection c = s.getConfigurationSection(k);
            if (c == null) continue;
            Material icon = Material.matchMaterial(c.getString("icon", "IRON_SWORD"));
            Map<String, String> armor = new HashMap<>();
            ConfigurationSection a = c.getConfigurationSection("armor");
            if (a != null) for (String slot : a.getKeys(false)) armor.put(slot, a.getString(slot, ""));
            String key = k.toLowerCase(Locale.ROOT);
            Kit kit = new Kit(key, icon == null ? Material.IRON_SWORD : icon, c.getBoolean("ranked", false),
                    c.getStringList("items"), armor, c.getBoolean("damage", true), Math.max(0, c.getInt("hit-goal", 0)),
                    c.getBoolean("liquid-loss", false), c.getString("fill-potions", ""), c.getStringList("effects"));
            kits.put(key, kit);
        }
        if (kits.isEmpty()) getLogger().severe("No valid kits were loaded. Practice queues and challenges are unavailable.");
    }

    // ---------- helpers ----------

    private void msg(Player p, String s) { p.sendMessage(MM.deserialize(PREFIX + s)); }

    private void title(Player p, String t, String sub) {
        p.showTitle(Title.title(MM.deserialize(t), MM.deserialize(sub),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ZERO)));
    }

    private void sync(Runnable r) {
        // JDBC callbacks may complete after disable; never schedule work against a stopped plugin.
        if (!isEnabled()) return;
        try { getServer().getScheduler().runTask(this, () -> { if (isEnabled()) r.run(); }); }
        catch (IllegalStateException | org.bukkit.plugin.IllegalPluginAccessException ignored) {
            // Shutdown raced the callback. Its result is intentionally discarded.
        }
    }

    private Location loc(String s) {
        if (s == null || s.isBlank()) return null;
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

    private String str(Location l) {
        return l.getWorld().getName() + "," + l.getX() + "," + l.getY() + "," + l.getZ() + "," + l.getYaw() + "," + l.getPitch();
    }

    private boolean canBuild(Player p) { return p.hasPermission("pvp.admin") && p.getGameMode() == GameMode.CREATIVE; }

    private Player attacker(Entity en) {
        if (en instanceof Player pl) return pl;
        if (en instanceof Projectile pr && pr.getShooter() instanceof Player pl) return pl;
        return null;
    }

    private String freeArena() {
        ConfigurationSection s = getConfig().getConfigurationSection("arenas");
        if (s == null) return null;
        for (String k : s.getKeys(false)) {
            if (runtimeArenaFilterActive && !runtimeEligibleArenas.contains(k)) continue;
            if (!busy.contains(k) && loc(s.getString(k + ".1")) != null && loc(s.getString(k + ".2")) != null) return k;
        }
        return null;
    }

    private void reset(Player p) {
        p.getInventory().clear();
        for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        p.setGameMode(GameMode.ADVENTURE);
        p.setHealth(20);
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFireTicks(0);
        p.setFallDistance(0);
        Location l = loc(getConfig().getString("lobby"));
        p.teleport(l != null ? l : p.getWorld().getSpawnLocation());
    }

    private void giveKit(Player p, Kit k) {
        p.getInventory().clear();
        for (String s : k.items()) {
            try {
                String[] a = s.split(":");
                Material m = Material.matchMaterial(a[0]);
                if (m == null) continue;
                ItemStack it = new ItemStack(m, a.length > 1 ? Integer.parseInt(a[1].trim()) : 1);
                if (a.length > 2) it = withPotion(it, a[2]);
                p.getInventory().addItem(it);
            } catch (RuntimeException ex) {
                getLogger().warning("Bad item '" + s + "' in kit " + k.name());
            }
        }
        if (!k.fillPotion().isBlank()) {
            ItemStack pot = withPotion(new ItemStack(Material.SPLASH_POTION), k.fillPotion());
            for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i) == null) p.getInventory().setItem(i, pot.clone());
        }
        p.getInventory().setHelmet(piece(k, "helmet"));
        p.getInventory().setChestplate(piece(k, "chestplate"));
        p.getInventory().setLeggings(piece(k, "leggings"));
        p.getInventory().setBoots(piece(k, "boots"));
        for (String e : k.effects()) {
            try {
                String[] a = e.split(":");
                PotionEffectType t = Registry.POTION_EFFECT_TYPE.get(NamespacedKey.minecraft(a[0].toLowerCase(Locale.ROOT)));
                if (t != null) p.addPotionEffect(new PotionEffect(t, PotionEffect.INFINITE_DURATION,
                        a.length > 1 ? Integer.parseInt(a[1].trim()) : 0, false, false));
            } catch (RuntimeException ex) {
                getLogger().warning("Bad effect '" + e + "' in kit " + k.name());
            }
        }
    }

    private ItemStack withPotion(ItemStack it, String type) {
        PotionType pt = Registry.POTION.get(NamespacedKey.minecraft(type.toLowerCase(Locale.ROOT)));
        if (pt != null && it.getItemMeta() instanceof PotionMeta pm) {
            pm.setBasePotionType(pt);
            it.setItemMeta(pm);
        }
        return it;
    }

    private ItemStack piece(Kit k, String slot) {
        String n = k.armor().get(slot);
        Material m = n == null ? null : Material.matchMaterial(n);
        return m == null ? null : new ItemStack(m);
    }

    // ---------- queueing ----------

    private void enqueue(Player p, Kit kit, boolean ranked, int rating) {
        leaveQueue(p, false);
        String key = (ranked ? "r:" : "u:") + kit.name();
        Entry e = new Entry(p.getUniqueId(), key, rating, System.currentTimeMillis());
        queues.computeIfAbsent(key, k -> new ArrayList<>()).add(e);
        queuedBy.put(p.getUniqueId(), e);
        msg(p, "Queued for <white>" + kit.name() + (ranked ? " <gold>(ranked, " + rating + ")" : "")
                + "<gray>. Use <yellow>/leave <gray>to cancel.");
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.5f);
    }

    private void joinQueue(Player p, String kitName, boolean ranked) {
        Kit kit = kits.get(kitName.toLowerCase(Locale.ROOT));
        if (kit == null) { msg(p, "Unknown kit."); return; }
        if (duels.containsKey(p.getUniqueId())) { msg(p, "You are already in a duel."); return; }
        if (!ranked) { enqueue(p, kit, false, 0); return; }
        if (!kit.ranked()) { msg(p, "That kit has no ranked ladder."); return; }
        if (db == null || !rankedReady) { msg(p, "<red>Ranked is offline right now."); return; }
        UUID id = p.getUniqueId();
        String name = p.getName();
        db.rating(id.toString(), name, kit.name()).whenComplete((r, ex) -> sync(() -> {
            Player pl = Bukkit.getPlayer(id);
            if (pl == null || duels.containsKey(id)) return;
            if (ex != null) { msg(pl, "<red>Ranked is unavailable right now."); return; }
            enqueue(pl, kit, true, r);
        }));
    }

    private void leaveQueue(Player p, boolean message) {
        Entry e = queuedBy.remove(p.getUniqueId());
        if (e != null) {
            List<Entry> q = queues.get(e.key());
            if (q != null) q.remove(e);
        }
        if (message) msg(p, e != null ? "You left the queue." : "You are not queued.");
    }

    private void matchmake() {
        long now = System.currentTimeMillis();
        // Remove disconnected queue entries and expired challenge requests before pairing.
        for (List<Entry> entries : queues.values()) {
            entries.removeIf(e -> Bukkit.getPlayer(e.id()) == null);
        }
        queuedBy.entrySet().removeIf(e -> Bukkit.getPlayer(e.getKey()) == null);
        requests.entrySet().removeIf(e -> now - e.getValue().at() > 30_000L || Bukkit.getPlayer(e.getKey()) == null
                || Bukkit.getPlayer(e.getValue().from()) == null);
        int start = getConfig().getInt("ranked.window-start", 100);
        int growth = getConfig().getInt("ranked.window-growth", 25);
        for (Map.Entry<String, List<Entry>> q : queues.entrySet()) {
            List<Entry> list = q.getValue();
            if (list.size() < 2) continue;
            boolean ranked = q.getKey().startsWith("r:");
            String kitName = q.getKey().substring(2);
            boolean paired = false;
            for (int i = 0; i < list.size() && !paired; i++) {
                for (int j = i + 1; j < list.size() && !paired; j++) {
                    Entry x = list.get(i);
                    Entry y = list.get(j);
                    if (ranked) {
                        double waited = Math.max(now - x.since(), now - y.since()) / 1000.0;
                        if (Math.abs(x.rating() - y.rating()) > start + growth * waited) continue;
                    }
                    Player pa = Bukkit.getPlayer(x.id());
                    Player pb = Bukkit.getPlayer(y.id());
                    if (pa == null || pb == null) {
                        list.removeIf(e -> Bukkit.getPlayer(e.id()) == null);
                        paired = true;
                        continue;
                    }
                    if (kits.get(kitName) == null) continue;
                    String arena = freeArena();
                    if (arena == null) continue;
                    list.remove(j);
                    list.remove(i);
                    queuedBy.remove(x.id());
                    queuedBy.remove(y.id());
                    startDuel(pa, pb, kits.get(kitName), ranked, arena);
                    paired = true;
                }
            }
        }
    }

    // ---------- duel lifecycle ----------

    private void startDuel(Player a, Player b, Kit kit, boolean ranked, String arena) {
        ConfigurationSection s = getConfig().getConfigurationSection("arenas");
        Location one = loc(s.getString(arena + ".1"));
        Location two = loc(s.getString(arena + ".2"));
        double minY = Math.min(one.getY(), two.getY()) - getConfig().getDouble("arena-void-depth", 10);
        busy.add(arena);
        Duel d = new Duel(arena, kit.name(), ranked, a, b, minY);
        duels.put(a.getUniqueId(), d);
        duels.put(b.getUniqueId(), d);
        leaveQueue(a, false);
        leaveQueue(b, false);
        prep(a, kit, one);
        prep(b, kit, two);
        msg(a, "Opponent: <white>" + b.getName());
        msg(b, "Opponent: <white>" + a.getName());
        for (int i = 3; i >= 1; i--) {
            final int n = i;
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (!d.ended) for (Player p : List.of(a, b)) title(p, "<red><bold>" + n, "<gray>" + kit.name());
            }, (3 - i) * 20L);
        }
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (d.ended) return;
            d.live = true;
            for (Player p : List.of(a, b)) title(p, "<green><bold>FIGHT", "");
        }, 60L);
    }

    private void prep(Player p, Kit kit, Location at) {
        p.closeInventory();
        for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        p.setGameMode(GameMode.SURVIVAL);
        p.setHealth(20);
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.teleport(at);
        giveKit(p, kit);
    }

    private void lose(Duel d, Player loser) {
        if (d.ended) return;
        Player winner = d.other(loser);
        d.ended = true;
        d.live = false;
        title(winner, "<green><bold>VICTORY", "");
        msg(winner, "You defeated <white>" + loser.getName() + "<gray> (" + d.kit + ")");
        if (loser.isOnline()) {
            title(loser, "<red><bold>DEFEAT", "");
            msg(loser, "<white>" + winner.getName() + " <gray>won the duel.");
            loser.setGameMode(GameMode.SPECTATOR);
        }
        if (d.ranked && db != null && rankedReady) settle(d, winner, loser);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            for (Player p : List.of(winner, loser)) {
                duels.remove(p.getUniqueId());
                if (p.isOnline()) reset(p);
            }
            busy.remove(d.arena);
        }, 60L);
    }

    private void settle(Duel d, Player winner, Player loser) {
        UUID wid = winner.getUniqueId();
        UUID lid = loser.getUniqueId();
        db.settle(wid.toString(), winner.getName(), lid.toString(), loser.getName(), d.kit, getConfig().getInt("ranked.k-factor", 32))
                .whenComplete((r, ex) -> sync(() -> {
                    Player w = Bukkit.getPlayer(wid);
                    Player l = Bukkit.getPlayer(lid);
                    if (ex != null) {
                        getLogger().severe("Ranked settlement failed: " + ex.getMessage());
                        if (w != null) msg(w, "<red>Ranked result could not be saved.");
                        if (l != null) msg(l, "<red>Ranked result could not be saved.");
                        return;
                    }
                    if (w != null) msg(w, "<green>+" + r.change() + " rating <gray>(" + r.winnerNew() + ", " + tier(r.winnerNew()) + ")");
                    if (l != null) msg(l, "<red>-" + (r.loserOld() - r.loserNew()) + " rating <gray>(" + r.loserNew() + ", " + tier(r.loserNew()) + ")");
                }));
    }

    static String tier(int r) {
        if (r >= 2200) return "CHALLENGER";
        if (r >= 1900) return "MASTER";
        if (r >= 1650) return "DIAMOND";
        if (r >= 1400) return "PLATINUM";
        if (r >= 1200) return "GOLD";
        if (r >= 1000) return "SILVER";
        return "BRONZE";
    }

    // ---------- menus ----------

    private void openMenu(Player p, boolean ranked) {
        List<String> names = new ArrayList<>();
        for (Kit k : kits.values()) if (!ranked || k.ranked()) names.add(k.name());
        if (names.isEmpty()) { msg(p, "No kits available."); return; }
        Inventory inv = Bukkit.createInventory(new MenuHolder(ranked, names), 27,
                MM.deserialize(ranked ? "<dark_gray>Ranked: choose a kit" : "<dark_gray>Unranked: choose a kit"));
        for (int i = 0; i < names.size() && i < 27; i++) {
            Kit k = kits.get(names.get(i));
            ItemStack it = new ItemStack(k.icon());
            ItemMeta meta = it.getItemMeta();
            meta.displayName(MM.deserialize("<yellow>" + k.name()).decoration(TextDecoration.ITALIC, false));
            List<Entry> q = queues.get((ranked ? "r:" : "u:") + k.name());
            meta.lore(List.of(
                    MM.deserialize("<gray>Click to queue").decoration(TextDecoration.ITALIC, false),
                    MM.deserialize("<white>" + (q == null ? 0 : q.size()) + " <gray>waiting").decoration(TextDecoration.ITALIC, false)));
            it.setItemMeta(meta);
            inv.setItem(i, it);
        }
        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getView().getTopInventory().getHolder() instanceof MenuHolder h) {
            e.setCancelled(true);
            if (e.getClickedInventory() == e.getView().getTopInventory() && e.getSlot() >= 0 && e.getSlot() < h.kits.size()) {
                p.closeInventory();
                joinQueue(p, h.kits.get(e.getSlot()), h.ranked);
            }
            return;
        }
        if (isPracticeWorld(p.getWorld()) && !canBuild(p)) e.setCancelled(true);
    }

    // ---------- commands ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] a) {
        if (!(sender instanceof Player p)) return true;
        switch (cmd.getName().toLowerCase(Locale.ROOT)) {
            case "queue" -> {
                if (a.length > 0) joinQueue(p, a[0], false); else openMenu(p, false);
            }
            case "ranked" -> ranked(p, a);
            case "leave" -> {
                Duel active = duels.get(p.getUniqueId());
                if (active != null && !active.ended) {
                    if (!active.live) {
                        msg(p, "You cannot surrender during the countdown. Wait for the duel to begin.");
                    } else {
                        lose(active, p);
                    }
                } else {
                    leaveQueue(p, true);
                }
            }
            case "duel" -> {
                Player t = a.length > 0 ? Bukkit.getPlayerExact(a[0]) : null;
                String kit = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : (kits.isEmpty() ? null : kits.keySet().iterator().next());
                if (t == null || t.equals(p)) msg(p, "Usage: /duel <online-player> [kit]");
                else if (kit == null || !kits.containsKey(kit)) msg(p, "Unknown kit.");
                else if (duels.containsKey(t.getUniqueId()) || duels.containsKey(p.getUniqueId())) msg(p, "One of you is already in a duel.");
                else if (queuedBy.containsKey(t.getUniqueId()) || queuedBy.containsKey(p.getUniqueId())) msg(p, "Both players must leave matchmaking queues first.");
                else {
                    // A challenger may have only one outstanding outgoing request.
                    requests.entrySet().removeIf(entry -> entry.getValue().from().equals(p.getUniqueId()));
                    requests.put(t.getUniqueId(), new Request(p.getUniqueId(), kit, System.currentTimeMillis()));
                    msg(t, "<white>" + p.getName() + " <gray>challenged you to <white>" + kit + "<gray>. Type <green>/accept <gray>within 30s.");
                    msg(p, "Challenge sent to <white>" + t.getName() + "<gray>.");
                }
            }
            case "accept" -> {
                Request r = requests.remove(p.getUniqueId());
                Player from = r == null ? null : Bukkit.getPlayer(r.from());
                String arena = freeArena();
                if (r == null || System.currentTimeMillis() - r.at() > 30000) msg(p, "No pending challenge.");
                else if (from == null || duels.containsKey(from.getUniqueId()) || duels.containsKey(p.getUniqueId())
                        || queuedBy.containsKey(from.getUniqueId()) || queuedBy.containsKey(p.getUniqueId())) msg(p, "That challenge is no longer valid.");
                else if (arena == null) msg(p, "No free arena right now. Try again in a moment.");
                else startDuel(from, p, kits.get(r.kit()), false, arena);
            }
            case "pvp" -> admin(p, a);
            default -> { }
        }
        return true;
    }

    private void ranked(Player p, String[] a) {
        String sub = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "";
        switch (sub) {
            case "" -> openMenu(p, true);
            case "queue" -> {
                if (a.length < 2) openMenu(p, true); else joinQueue(p, a[1], true);
            }
            case "stats" -> {
                String kit = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "sword";
                if (db == null || !rankedReady) { msg(p, "<red>Ranked is offline right now."); return; }
                UUID id = p.getUniqueId();
                db.stats(id.toString(), p.getName(), kit).whenComplete((s, ex) -> sync(() -> {
                    Player pl = Bukkit.getPlayer(id);
                    if (pl == null) return;
                    if (ex != null || s == null) { msg(pl, "<red>Stats unavailable."); return; }
                    msg(pl, "<white>" + kit + " <gray>- <yellow>" + tier(s.rating()) + " <gray>(" + s.rating() + ") W/L <green>" + s.wins()
                            + "<gray>/<red>" + s.losses() + " <gray>Streak " + s.streak() + " (best " + s.best() + ")");
                }));
            }
            case "top" -> {
                String kit = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "sword";
                if (db == null || !rankedReady) { msg(p, "<red>Ranked is offline right now."); return; }
                UUID id = p.getUniqueId();
                db.top(kit, 10).whenComplete((rows, ex) -> sync(() -> {
                    Player pl = Bukkit.getPlayer(id);
                    if (pl == null) return;
                    if (ex != null) { msg(pl, "<red>Ladder unavailable."); return; }
                    pl.sendMessage(MM.deserialize(PREFIX + "<aqua><bold>Top " + kit));
                    for (int i = 0; i < rows.size(); i++) {
                        pl.sendMessage(MM.deserialize("<yellow>" + (i + 1) + ". <white>" + rows.get(i).name() + " <gray>- <aqua>"
                                + rows.get(i).rating() + " <gray>(" + tier(rows.get(i).rating()) + ")"));
                    }
                    if (rows.isEmpty()) pl.sendMessage(MM.deserialize("<gray>No ranked players yet."));
                }));
            }
            default -> msg(p, "/ranked [queue <kit> | stats [kit] | top <kit>]");
        }
    }

    private void admin(Player p, String[] a) {
        if (!p.hasPermission("pvp.admin")) { msg(p, "No permission."); return; }
        if (a.length >= 1 && a[0].equalsIgnoreCase("setlobby")) {
            getConfig().set("lobby", str(p.getLocation()));
            saveConfig();
            msg(p, "Lobby set.");
        } else if (a.length >= 3 && a[0].equalsIgnoreCase("arena") && (a[2].equals("1") || a[2].equals("2"))) {
            String arena = a[1].toLowerCase(Locale.ROOT);
            if (!arena.matches("[a-z0-9_-]{1,32}")) {
                msg(p, "Arena names may contain only lowercase letters, numbers, _ and - (maximum 32 characters).");
                return;
            }
            getConfig().set("arenas." + arena + "." + a[2], str(p.getLocation()));
            saveConfig();
            validateArenas();
            msg(p, "Arena <white>" + arena + " <gray>spawn " + a[2] + " set.");
        } else if (a.length >= 1 && a[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            loadKits();
            refreshRuntimePracticeArenas();
            validateArenas();
            msg(p, "Config reloaded (database settings need a restart).");
        } else {
            msg(p, "/pvp setlobby | /pvp arena <name> <1|2> | /pvp reload");
            msg(p, "Players can use /leave to exit a queue or surrender an active duel.");
        }
    }

    private boolean isPracticeWorld(org.bukkit.World world) {
        if (world == null) return false;
        org.bukkit.configuration.ConfigurationSection arenas = getConfig().getConfigurationSection("arenas");
        if (arenas == null) return false;
        for (String key : arenas.getKeys(false)) {
            if (runtimeArenaFilterActive && !runtimeEligibleArenas.contains(key)) continue;
            String first = getConfig().getString("arenas." + key + ".1", "");
            if (first.isBlank()) continue;
            String name = first.split(",", 2)[0].trim();
            if (world.getName().equals(name)) return true;
        }
        return false;
    }

    // ---------- events ----------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!getConfig().getBoolean("single-server-mode", false)) e.joinMessage(null);
        if (getConfig().getBoolean("single-server-mode", false)) return;
        reset(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (!getConfig().getBoolean("single-server-mode", false)) e.quitMessage(null);
        UUID id = p.getUniqueId();
        boolean hadPracticeState = queuedBy.containsKey(id) || requests.containsKey(id) || duels.containsKey(id);
        if (!hadPracticeState) return;
        leaveQueue(p, false);
        requests.remove(id);
        Duel d = duels.get(id);
        if (d != null && !d.ended) lose(d, p);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || !isPracticeWorld(p.getWorld())) return;
        Duel d = duels.get(p.getUniqueId());
        if (d == null || !d.live) { e.setCancelled(true); return; }
        Kit k = kits.get(d.kit);
        if (e instanceof EntityDamageByEntityEvent by) {
            Player dmg = attacker(by.getDamager());
            if (dmg == null || duels.get(dmg.getUniqueId()) != d) { e.setCancelled(true); return; }
            if (k.hitGoal() > 0) {
                int hits = dmg.equals(d.a) ? ++d.hitsA : ++d.hitsB;
                if (hits >= k.hitGoal()) { e.setCancelled(true); lose(d, p); return; }
            }
        }
        if (!k.damage()) {
            e.setDamage(0);
        } else if (p.getHealth() - e.getFinalDamage() <= 0) {
            e.setCancelled(true);
            lose(d, p);
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        Duel d = duels.get(p.getUniqueId());
        if (d == null || d.ended) return;
        Location f = e.getFrom();
        Location t = e.getTo();
        if (t == null) return;
        if (!d.live) {
            if (f.getX() != t.getX() || f.getZ() != t.getZ()) e.setCancelled(true);
            return;
        }
        if (t.getY() < d.minY) { lose(d, p); return; }
        if (kits.get(d.kit).liquidLoss() && t.getBlock().isLiquid()) lose(d, p);
    }

    @EventHandler public void onBreak(BlockBreakEvent e) { if (isPracticeWorld(e.getBlock().getWorld()) && !canBuild(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onPlace(BlockPlaceEvent e) { if (isPracticeWorld(e.getBlock().getWorld()) && !canBuild(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onDrop(PlayerDropItemEvent e) { if (isPracticeWorld(e.getPlayer().getWorld()) && !canBuild(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onHunger(FoodLevelChangeEvent e) { if (e.getEntity() instanceof Player p && isPracticeWorld(p.getWorld())) e.setCancelled(true); }

    @EventHandler
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && isPracticeWorld(p.getWorld()) && !canBuild(p)) e.setCancelled(true);
    }
}
