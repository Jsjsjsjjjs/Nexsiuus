package dev.nexus.parkour;

import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Checkpoint parkour: timer starts when you leave the start, falls return you to your last checkpoint. */
public final class Parkour extends JavaPlugin implements Listener, CommandExecutor {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String PREFIX = "<dark_gray>[<green>Parkour<dark_gray>] <gray>";

    private static final class Run {
        boolean running;
        long startedAt;
        int cp = -1;       // index of the last checkpoint reached, -1 = start
        int falls;
    }

    private final Map<UUID, Run> runs = new HashMap<>();
    private NamespacedKey actionKey;
    private File dataFile;
    private YamlConfiguration data;
    private Location start;
    private Location finish;
    private final List<Location> checkpoints = new ArrayList<>();

    // ---------- setup ----------

    @Override
    public void onEnable() {
        saveDefaultConfig();
        actionKey = new NamespacedKey(this, "action");
        dataFile = new File(getDataFolder(), "times.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        loadCourse();
        if (!getConfig().getBoolean("single-server-mode", false)) getServer().getMessenger().registerOutgoingPluginChannel(this, "BungeeCord");
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("parkour").setExecutor(this);
        getServer().getScheduler().runTaskTimer(this, this::hud, 2L, 2L);
    }

    @Override
    public void onDisable() {
        for (UUID id : new ArrayList<>(runs.keySet())) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.setCollidable(true);
        }
        runs.clear();
    }

    private void loadCourse() {
        start = parse(getConfig().getString("start"));
        finish = parse(getConfig().getString("finish"));
        checkpoints.clear();
        for (String s : getConfig().getStringList("checkpoints")) {
            Location l = parse(s);
            if (l != null) checkpoints.add(l);
        }
        if (start == null || finish == null) getLogger().warning("Course not configured. Use /parkour setstart, addcp, setfinish.");
    }

    private Location parse(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            String[] a = s.split(",");
            World w = Bukkit.getWorld(a[0].trim());
            if (w == null) return null;
            return new Location(w, Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]),
                    a.length > 4 ? Float.parseFloat(a[4]) : 0f, a.length > 5 ? Float.parseFloat(a[5]) : 0f);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private String str(Location l) {
        return l.getWorld().getName() + "," + l.getX() + "," + l.getY() + "," + l.getZ() + "," + l.getYaw() + "," + l.getPitch();
    }

    private void msg(Player p, String s) { p.sendMessage(MM.deserialize(PREFIX + s)); }

    private boolean canBuild(Player p) { return p.hasPermission("parkour.admin") && p.getGameMode() == GameMode.CREATIVE; }

    private String time(long ms) {
        return String.format("%d:%02d.%d", ms / 60000, (ms / 1000) % 60, (ms / 100) % 10);
    }

    private boolean near(Location p, Location target) {
        double r = getConfig().getDouble("checkpoint-radius", 2.5);
        if (p.getWorld() != target.getWorld() || Math.abs(p.getY() - target.getY()) > 3) return false;
        double dx = p.getX() - target.getX();
        double dz = p.getZ() - target.getZ();
        return dx * dx + dz * dz <= r * r;
    }

    // ---------- player state ----------

    private ItemStack item(Material m, String name, String action) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(MM.deserialize(name).decoration(TextDecoration.ITALIC, false));
        meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        it.setItemMeta(meta);
        return it;
    }

    private void giveItems(Player p) {
        p.getInventory().clear();
        p.getInventory().setItem(0, item(Material.HEAVY_WEIGHTED_PRESSURE_PLATE, "<green><bold>Last checkpoint", "checkpoint"));
        p.getInventory().setItem(1, item(Material.RED_DYE, "<red><bold>Restart", "restart"));
        p.getInventory().setItem(8, item(Material.RED_BED, "<gray><bold>Back to lobby", "lobby"));
        p.getInventory().setHeldItemSlot(0);
    }

    private void toStart(Player p) {
        runs.put(p.getUniqueId(), new Run());
        p.setGameMode(GameMode.ADVENTURE);
        p.setHealth(20);
        p.setFoodLevel(20);
        p.setFallDistance(0);
        p.setCollidable(false);
        if (start != null) p.teleport(start);
        giveItems(p);
    }

    private void toCheckpoint(Player p) {
        Run r = runs.get(p.getUniqueId());
        if (r == null) return;
        Location l = r.cp >= 0 && r.cp < checkpoints.size() ? checkpoints.get(r.cp) : start;
        if (l == null) return;
        p.setFallDistance(0);
        p.setVelocity(new org.bukkit.util.Vector(0, 0, 0));
        Location t = l.clone();
        t.setYaw(p.getLocation().getYaw());
        t.setPitch(p.getLocation().getPitch());
        p.teleport(t);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        // In the single-server topology, joining the Paper server means joining the NEXUS
        // lobby, not automatically entering Parkour. Legacy standalone Parkour servers
        // retain their old auto-entry behaviour.
        if (!getConfig().getBoolean("single-server-mode", false)) {
            e.joinMessage(null);
            joinCourse(e.getPlayer());
        }
    }

    private void joinCourse(Player p) {
        if (start == null || finish == null) {
            msg(p, "<red>Parkour is not configured yet. Ask an administrator to finish course setup.");
            return;
        }
        toStart(p);
        msg(p, "<green>Parkour run started. Reach every checkpoint before the finish.");
    }

    private void leaveCourse(Player p) {
        runs.remove(p.getUniqueId());
        p.setCollidable(true);
        p.setFallDistance(0);
        p.getInventory().clear();
        World lobby = Bukkit.getWorld(getConfig().getString("local-lobby-world", "world"));
        if (getConfig().getBoolean("single-server-mode", false)) {
            if (lobby == null) {
                msg(p, "<red>The configured lobby world is unavailable.");
                return;
            }
            p.teleport(lobby.getSpawnLocation());
        } else {
            ByteArrayDataOutput out = ByteStreams.newDataOutput();
            out.writeUTF("Connect");
            out.writeUTF(getConfig().getString("lobby-server", "lobby"));
            p.sendPluginMessage(this, "BungeeCord", out.toByteArray());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (!getConfig().getBoolean("single-server-mode", false)) e.quitMessage(null);
        runs.remove(e.getPlayer().getUniqueId());
        e.getPlayer().setCollidable(true);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        Player player = e.getPlayer();
        if (!isCourseWorld(player.getWorld()) && runs.remove(player.getUniqueId()) != null) {
            player.setCollidable(true);
        }
    }

    // ---------- progress ----------

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        Run r = runs.get(p.getUniqueId());
        Location to = e.getTo();
        if (r == null || start == null || finish == null || to == null) return;
        if (to.getY() < getConfig().getDouble("void-y", 0)) {
            r.falls++;
            toCheckpoint(p);
            p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 0.8f);
            return;
        }
        if (!r.running) {
            if (to.getWorld() == start.getWorld() && to.distanceSquared(start) > 42.25) {
                r.running = true;
                r.startedAt = System.currentTimeMillis();
                p.sendActionBar(MM.deserialize("<green>Go!"));
            }
            return;
        }
        for (int i = r.cp + 1; i < checkpoints.size(); i++) {
            if (near(to, checkpoints.get(i))) {
                r.cp = i;
                msg(p, "Checkpoint <white>" + (i + 1) + "/" + checkpoints.size() + " <gray>- <aqua>" + time(System.currentTimeMillis() - r.startedAt));
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
                break;
            }
        }
        if (r.cp == checkpoints.size() - 1 && near(to, finish)) complete(p, r);
    }

    private void complete(Player p, Run r) {
        long ms = System.currentTimeMillis() - r.startedAt;
        String path = "players." + p.getUniqueId() + ".best";
        boolean pb = !data.contains(path) || ms < data.getLong(path);
        data.set("players." + p.getUniqueId() + ".name", p.getName());
        if (pb) data.set(path, ms);
        data.set("players." + p.getUniqueId() + ".completions", data.getInt("players." + p.getUniqueId() + ".completions") + 1);
        try { data.save(dataFile); } catch (IOException ex) { getLogger().warning("Could not save times: " + ex.getMessage()); }
        p.showTitle(Title.title(MM.deserialize("<gold><bold>FINISHED"), MM.deserialize("<white>" + time(ms) + (pb ? " <green>NEW BEST" : "")),
                Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(4), Duration.ofMillis(500))));
        msg(p, "Time <white>" + time(ms) + " <gray>with <white>" + r.falls + " <gray>falls" + (pb ? " <green>(personal best)" : ""));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        toStart(p);
    }

    private void hud() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Run r = runs.get(p.getUniqueId());
            if (r == null || !r.running) continue;
            p.sendActionBar(MM.deserialize("<yellow>" + time(now - r.startedAt) + " <gray>| <green>CP " + (r.cp + 1) + "/" + checkpoints.size()
                    + " <gray>| <red>" + r.falls + " falls"));
        }
    }

    // ---------- items ----------

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        if (!isCourseWorld(p.getWorld())) return;
        ItemStack it = e.getItem();
        if (it == null || !it.hasItemMeta()) {
            if (!canBuild(p) && e.getAction() == org.bukkit.event.block.Action.PHYSICAL) e.setCancelled(true);
            return;
        }
        String a = it.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
        if (a == null) return;
        e.setCancelled(true);
        switch (a) {
            case "checkpoint" -> toCheckpoint(p);
            case "restart" -> {
                toStart(p);
                msg(p, "Run restarted.");
            }
            case "lobby" -> leaveCourse(p);
            default -> { }
        }
    }

    // ---------- commands ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] a) {
        if (!(sender instanceof Player p)) return true;
        String sub = a.length > 0 ? a[0].toLowerCase() : "help";
        switch (sub) {
            case "join", "start" -> joinCourse(p);
            case "leave", "exit" -> leaveCourse(p);
            case "restart" -> {
                if (!isCourseWorld(p.getWorld())) { joinCourse(p); break; }
                toStart(p);
                msg(p, "Run restarted.");
            }
            case "checkpoint", "cp" -> toCheckpoint(p);
            case "best" -> {
                String path = "players." + p.getUniqueId() + ".best";
                msg(p, data.contains(path) ? "Your best: <white>" + time(data.getLong(path)) : "No finished run yet.");
            }
            case "top" -> top(p);
            case "setstart", "setfinish", "addcp", "clearcps", "reload" -> admin(p, sub);
            default -> msg(p, "/parkour <join | leave | restart | checkpoint | best | top>");
        }
        return true;
    }

    private void top(Player p) {
        record Row(String name, long ms) {}
        List<Row> rows = new ArrayList<>();
        ConfigurationSection ps = data.getConfigurationSection("players");
        if (ps != null) {
            for (String id : ps.getKeys(false)) if (ps.contains(id + ".best")) rows.add(new Row(ps.getString(id + ".name", "?"), ps.getLong(id + ".best")));
        }
        rows.sort(Comparator.comparingLong(Row::ms));
        p.sendMessage(MM.deserialize(PREFIX + "<green><bold>Fastest times"));
        for (int i = 0; i < Math.min(10, rows.size()); i++) {
            p.sendMessage(MM.deserialize("<yellow>" + (i + 1) + ". <white>" + rows.get(i).name() + " <gray>- <aqua>" + time(rows.get(i).ms())));
        }
        if (rows.isEmpty()) p.sendMessage(MM.deserialize("<gray>No finished runs yet."));
    }

    private void admin(Player p, String sub) {
        if (!p.hasPermission("parkour.admin")) { msg(p, "No permission."); return; }
        switch (sub) {
            case "setstart" -> getConfig().set("start", str(p.getLocation()));
            case "setfinish" -> getConfig().set("finish", str(p.getLocation()));
            case "addcp" -> {
                List<String> l = new ArrayList<>(getConfig().getStringList("checkpoints"));
                l.add(str(p.getLocation()));
                getConfig().set("checkpoints", l);
            }
            case "clearcps" -> getConfig().set("checkpoints", new ArrayList<String>());
            default -> reloadConfig();
        }
        saveConfig();
        loadCourse();
        msg(p, "Done. Checkpoints: " + checkpoints.size());
    }

    private boolean isCourseWorld(World world) {
        return world != null && start != null && start.getWorld().equals(world);
    }

    // ---------- protection ----------

    @EventHandler public void onDamage(EntityDamageEvent e) { if (e.getEntity() instanceof Player p && isCourseWorld(p.getWorld())) e.setCancelled(true); }
    @EventHandler public void onHunger(FoodLevelChangeEvent e) { if (e.getEntity() instanceof Player p && isCourseWorld(p.getWorld())) e.setCancelled(true); }
    @EventHandler public void onBreak(BlockBreakEvent e) { if (isCourseWorld(e.getBlock().getWorld()) && !canBuild(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onPlace(BlockPlaceEvent e) { if (isCourseWorld(e.getBlock().getWorld()) && !canBuild(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onDrop(PlayerDropItemEvent e) { if (isCourseWorld(e.getPlayer().getWorld()) && !canBuild(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onSwap(PlayerSwapHandItemsEvent e) { if (isCourseWorld(e.getPlayer().getWorld()) && !canBuild(e.getPlayer())) e.setCancelled(true); }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p && isCourseWorld(p.getWorld()) && !canBuild(p)) e.setCancelled(true);
    }
}
