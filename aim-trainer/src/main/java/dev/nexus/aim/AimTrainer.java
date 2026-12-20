package dev.nexus.aim;

import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public final class AimTrainer extends JavaPlugin implements Listener, CommandExecutor {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String TAG = "aimtrainer_npc";
    private static final String PREFIX = "<dark_gray>[<red>Aim<dark_gray>] <gray>";
    private static final int ROUNDS = 5;

    enum Mode {
        GRIDSHOT("Gridshot", Material.TARGET, "Three targets at once. Clear them fast.", false),
        FLICK("Flick", Material.BOW, "One target, random spot. Snap to it.", false),
        MICROSHOT("Microshot", Material.SPECTRAL_ARROW, "Tiny targets. Precision only.", false),
        TRACKING("Tracking", Material.SPYGLASS, "Keep your crosshair on the moving target.", false),
        REACTION("Reaction", Material.CLOCK, "Click the moment the target appears.", true);

        final String title;
        final Material icon;
        final String desc;
        final boolean lowerBetter;

        Mode(String title, Material icon, String desc, boolean lowerBetter) {
            this.title = title; this.icon = icon; this.desc = desc; this.lowerBetter = lowerBetter;
        }

        String key() { return name().toLowerCase(); }
    }

    private static final class MenuHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    private static final class Tgt {
        BlockDisplay d;
        Location pos;
        double r;
        int slot = -1;
        long born;
    }

    private record Entry(String name, double score) {}

    private final class Session {
        final Player p;
        final Mode mode;
        final int boothIdx;
        final Location back;
        final GameMode oldMode;
        final Vector right;
        final Location center;
        final List<Tgt> targets = new ArrayList<>();
        boolean live;
        int shots, hits, ticks, onTicks, round, falseStarts;
        long endAt, sumMs, waitUntil, shownAt;
        boolean lastOn, waiting;
        double ph1, ph2, ph3;
        Location lastPos;
        final List<Long> times = new ArrayList<>();
        BukkitTask task;

        Session(Player p, Mode mode, int idx, Location booth) {
            this.p = p;
            this.mode = mode;
            this.boothIdx = idx;
            this.back = p.getLocation().clone();
            this.oldMode = p.getGameMode();
            Vector fwd = booth.getDirection().setY(0).normalize();
            this.right = new Vector(-fwd.getZ(), 0, fwd.getX());
            this.center = booth.clone().add(0, 1.62, 0).add(fwd.multiply(getConfig().getDouble("arena.distance", 12)));
        }
    }

    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Map<Integer, UUID> busy = new HashMap<>();
    private final List<Location> booths = new ArrayList<>();
    private final Random rnd = new Random();
    private File dataFile;
    private YamlConfiguration data;

    // ---------- setup ----------

    @Override
    public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        loadBooths();
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("aim").setExecutor(this);
    }

    @Override
    public void onDisable() {
        for (Session s : new ArrayList<>(sessions.values())) finish(s, false);
    }

    private void loadBooths() {
        booths.clear();
        for (String s : getConfig().getStringList("booths")) {
            try {
                String[] a = s.split(",");
                World w = Bukkit.getWorld(a[0]);
                if (w == null) continue;
                booths.add(new Location(w, Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]),
                        Float.parseFloat(a[4]), 0f));
            } catch (RuntimeException ex) {
                getLogger().warning("Bad booth entry: " + s);
            }
        }
    }

    private void msg(Player p, String s) { p.sendMessage(MM.deserialize(PREFIX + s)); }

    private double cfg(Mode m, String key, double def) { return getConfig().getDouble("modes." + m.key() + "." + key, def); }

    private double width() { return getConfig().getDouble("arena.width", 8); }

    private double height() { return getConfig().getDouble("arena.height", 5); }

    private String f1(double d) { return String.format("%.1f", d); }

    // ---------- NPC + menu ----------

    @EventHandler
    public void onNpc(PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof Villager v) || !v.getScoreboardTags().contains(TAG)) return;
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND) openMenu(e.getPlayer());
    }

    private void spawnNpc(Location l) {
        l.getWorld().spawn(l, Villager.class, v -> {
            v.setAI(false);
            v.setInvulnerable(true);
            v.setSilent(true);
            v.setPersistent(true);
            v.setRemoveWhenFarAway(false);
            v.customName(MM.deserialize("<red><bold>AIM TRAINER"));
            v.setCustomNameVisible(true);
            v.addScoreboardTag(TAG);
        });
    }

    private void openMenu(Player p) {
        if (sessions.containsKey(p.getUniqueId())) { msg(p, "You are already training. Use <yellow>/aim stop<gray>."); return; }
        Inventory inv = Bukkit.createInventory(new MenuHolder(), 27, MM.deserialize("<dark_gray>Aim Trainer"));
        ItemStack pane = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta();
        pm.displayName(MM.deserialize(" "));
        pane.setItemMeta(pm);
        for (int i = 0; i < 27; i++) inv.setItem(i, pane);
        Mode[] ms = Mode.values();
        for (int i = 0; i < ms.length; i++) {
            Mode m = ms[i];
            ItemStack it = new ItemStack(m.icon);
            ItemMeta meta = it.getItemMeta();
            meta.displayName(MM.deserialize("<red><bold>" + m.title).decoration(TextDecoration.ITALIC, false));
            Double pb = best(p.getUniqueId(), m);
            meta.lore(List.of(
                    MM.deserialize("<gray>" + m.desc).decoration(TextDecoration.ITALIC, false),
                    MM.deserialize(" ").decoration(TextDecoration.ITALIC, false),
                    MM.deserialize("<gray>Personal best: <white>" + (pb == null ? "none" : pbText(m, pb))).decoration(TextDecoration.ITALIC, false),
                    MM.deserialize("<green>Click to start").decoration(TextDecoration.ITALIC, false)));
            it.setItemMeta(meta);
            inv.setItem(11 + i, it);
        }
        p.openInventory(inv);
    }

    private String pbText(Mode m, double v) {
        return m == Mode.REACTION ? (long) v + " ms" : (m == Mode.TRACKING ? f1(v / 10.0) + "%" : String.valueOf((long) v));
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getView().getTopInventory().getHolder() instanceof MenuHolder) {
            e.setCancelled(true);
            int i = e.getSlot() - 11;
            if (e.getClickedInventory() == e.getView().getTopInventory() && i >= 0 && i < Mode.values().length) {
                p.closeInventory();
                startSession(p, Mode.values()[i]);
            }
        }
    }

    // ---------- session flow ----------

    private void startSession(Player p, Mode mode) {
        UUID id = p.getUniqueId();
        if (sessions.containsKey(id)) return;
        if (booths.isEmpty()) { msg(p, "No booths are set up yet. An admin needs to run <yellow>/aim booth add<gray>."); return; }
        int idx = -1;
        for (int i = 0; i < booths.size(); i++) if (!busy.containsKey(i)) { idx = i; break; }
        if (idx < 0) { msg(p, "All booths are in use. Try again in a moment."); return; }
        Session s = new Session(p, mode, idx, booths.get(idx));
        sessions.put(id, s);
        busy.put(idx, id);
        p.teleport(booths.get(idx));
        p.setGameMode(GameMode.ADVENTURE);
        for (int i = 3; i >= 1; i--) {
            final int n = i;
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (sessions.get(id) == s) title(p, "<red><bold>" + n, "<gray>" + mode.title);
            }, (3 - i) * 20L + 10L);
        }
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (sessions.get(id) == s) begin(s);
        }, 70L);
    }

    private void title(Player p, String t, String sub) {
        p.showTitle(Title.title(MM.deserialize(t), MM.deserialize(sub),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ZERO)));
    }

    private void begin(Session s) {
        s.live = true;
        s.endAt = System.currentTimeMillis() + (long) (cfg(s.mode, "duration", 30) * 1000);
        s.ph1 = rnd.nextDouble() * 6.28;
        s.ph2 = rnd.nextDouble() * 6.28;
        s.ph3 = rnd.nextDouble() * 6.28;
        title(s.p, "<green><bold>GO", "");
        switch (s.mode) {
            case GRIDSHOT -> { for (int i = 0; i < 3; i++) spawnGrid(s); }
            case FLICK, MICROSHOT -> spawnRandom(s);
            case TRACKING -> s.targets.add(spawn(s, s.center.clone(), cfg(s.mode, "size", 0.9), Material.RED_CONCRETE));
            case REACTION -> nextRound(s);
        }
        s.task = Bukkit.getScheduler().runTaskTimer(this, () -> tick(s), 0L, 1L);
    }

    private Location at(Session s, double x, double y) {
        return s.center.clone().add(s.right.clone().multiply(x)).add(0, y, 0);
    }

    private Tgt spawn(Session s, Location pos, double size, Material m) {
        Tgt t = new Tgt();
        t.pos = pos;
        t.r = size / 2.0;
        t.born = System.currentTimeMillis();
        final float f = (float) size;
        t.d = pos.getWorld().spawn(pos, BlockDisplay.class, d -> {
            d.setVisibleByDefault(false);
            d.setPersistent(false);
            d.setBlock(m.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(-f / 2, -f / 2, -f / 2), new AxisAngle4f(),
                    new Vector3f(f, f, f), new AxisAngle4f()));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(1);
            d.setGlowing(true);
            d.setGlowColorOverride(Color.WHITE);
        });
        s.p.showEntity(this, t.d);
        return t;
    }

    private void spawnGrid(Session s) {
        Set<Integer> used = new HashSet<>();
        for (Tgt t : s.targets) used.add(t.slot);
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < 9; i++) if (!used.contains(i)) free.add(i);
        int slot = free.get(rnd.nextInt(free.size()));
        Tgt t = spawn(s, at(s, (slot % 3 - 1) * width() / 3, (slot / 3 - 1) * height() / 3), cfg(s.mode, "size", 0.9), Material.RED_CONCRETE);
        t.slot = slot;
        s.targets.add(t);
    }

    private void spawnRandom(Session s) {
        double spread = cfg(s.mode, "spread", 0.9);
        Location pos = null;
        for (int i = 0; i < 10; i++) {
            double x = (rnd.nextDouble() * 2 - 1) * width() / 2 * spread;
            double y = (rnd.nextDouble() * 2 - 1) * height() / 2 * spread;
            pos = at(s, x, y);
            if (s.lastPos == null || pos.distance(s.lastPos) >= Math.min(width(), height()) * 0.35) break;
        }
        s.lastPos = pos;
        s.targets.add(spawn(s, pos, cfg(s.mode, "size", 0.6), Material.RED_CONCRETE));
    }

    private void nextRound(Session s) {
        s.waiting = true;
        s.waitUntil = System.currentTimeMillis() + 1000 + rnd.nextInt(2500);
    }

    private boolean rayHits(Player p, Tgt t) {
        Location eye = p.getEyeLocation();
        Vector c = t.pos.toVector().subtract(eye.toVector());
        double along = c.dot(eye.getDirection());
        if (along < 0) return false;
        return c.lengthSquared() - along * along <= t.r * t.r;
    }

    private void tick(Session s) {
        Player p = s.p;
        if (!p.isOnline()) { finish(s, false); return; }
        s.ticks++;
        long now = System.currentTimeMillis();
        if (s.mode == Mode.TRACKING) {
            double sec = s.ticks / 20.0;
            double spd = cfg(s.mode, "speed", 1.0);
            double x = (width() / 2 * 0.8) * Math.sin(0.9 * spd * sec + s.ph1) + (width() / 2 * 0.15) * Math.sin(2.3 * spd * sec + s.ph3);
            double y = (height() / 2 * 0.75) * Math.sin(1.3 * spd * sec + s.ph2);
            Tgt t = s.targets.get(0);
            t.pos = at(s, x, y);
            t.d.teleport(t.pos);
            boolean on = rayHits(p, t);
            if (on) s.onTicks++;
            if (on != s.lastOn) {
                s.lastOn = on;
                t.d.setBlock((on ? Material.LIME_CONCRETE : Material.RED_CONCRETE).createBlockData());
            }
        } else if (s.mode == Mode.REACTION && s.waiting && now >= s.waitUntil) {
            s.waiting = false;
            double x = (rnd.nextDouble() * 2 - 1) * width() / 4;
            double y = (rnd.nextDouble() * 2 - 1) * height() / 4;
            s.targets.add(spawn(s, at(s, x, y), cfg(s.mode, "size", 1.0), Material.LIME_CONCRETE));
            s.shownAt = now;
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.6f);
        }
        if (s.mode != Mode.REACTION && now >= s.endAt) { finish(s, true); return; }
        if (s.ticks % 4 == 0) hud(s, now);
    }

    private void hud(Session s, long now) {
        long left = Math.max(0, (s.endAt - now + 999) / 1000);
        String bar = switch (s.mode) {
            case TRACKING -> "<yellow>" + left + "s <gray>| <green>On target " + f1(s.ticks == 0 ? 0 : 100.0 * s.onTicks / s.ticks) + "%";
            case REACTION -> s.waiting ? "<red>Wait for it... <gray>Round " + (s.round + 1) + "/" + ROUNDS : "<green><bold>CLICK!";
            default -> "<yellow>" + left + "s <gray>| <green>" + s.hits + " hits <gray>| <aqua>"
                    + f1(s.shots == 0 ? 0 : 100.0 * s.hits / s.shots) + "% acc";
        };
        s.p.sendActionBar(MM.deserialize(bar));
    }

    // ---------- shooting ----------

    @EventHandler
    public void onSwing(PlayerAnimationEvent e) {
        if (e.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Session s = sessions.get(e.getPlayer().getUniqueId());
        if (s != null && s.live) shoot(s);
    }

    private void shoot(Session s) {
        if (s.mode == Mode.TRACKING) return;
        Player p = s.p;
        long now = System.currentTimeMillis();
        Location eye = p.getEyeLocation();
        Vector o = eye.toVector();
        Vector dir = eye.getDirection();
        Tgt best = null;
        double bestT = Double.MAX_VALUE;
        for (Tgt t : s.targets) {
            Vector c = t.pos.toVector().subtract(o);
            double along = c.dot(dir);
            if (along < 0) continue;
            if (c.lengthSquared() - along * along <= t.r * t.r && along < bestT) { best = t; bestT = along; }
        }
        if (s.mode == Mode.REACTION) {
            if (s.targets.isEmpty()) {
                s.falseStarts++;
                p.sendMessage(MM.deserialize(PREFIX + "<red>Too early! <gray>Wait for the target."));
                s.waitUntil = now + 1000 + rnd.nextInt(2500);
            } else if (best != null) {
                s.times.add(now - s.shownAt);
                p.sendMessage(MM.deserialize(PREFIX + "<green>" + (now - s.shownAt) + " ms"));
                hitFx(s, best);
                best.d.remove();
                s.targets.clear();
                s.round++;
                if (s.round >= ROUNDS) finish(s, true); else nextRound(s);
            }
            return;
        }
        s.shots++;
        if (best == null) {
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.4f, 0.7f);
            return;
        }
        s.hits++;
        s.sumMs += now - best.born;
        hitFx(s, best);
        s.targets.remove(best);
        best.d.remove();
        if (s.mode == Mode.GRIDSHOT) spawnGrid(s); else spawnRandom(s);
    }

    private void hitFx(Session s, Tgt t) {
        s.p.playSound(s.p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
        s.p.spawnParticle(Particle.CRIT, t.pos, 15, 0.2, 0.2, 0.2, 0.1);
    }

    // ---------- results ----------

    private void finish(Session s, boolean done) {
        boolean wasLive = s.live;
        s.live = false;
        if (s.task != null) s.task.cancel();
        for (Tgt t : s.targets) t.d.remove();
        s.targets.clear();
        sessions.remove(s.p.getUniqueId());
        busy.remove(s.boothIdx);
        Player p = s.p;
        if (p.isOnline()) {
            p.setGameMode(s.oldMode);
            p.teleport(s.back);
        }
        if (!done || !wasLive || !p.isOnline()) return;

        double score;
        List<String> lines = new ArrayList<>();
        switch (s.mode) {
            case TRACKING -> {
                double pct = s.ticks == 0 ? 0 : 100.0 * s.onTicks / s.ticks;
                score = Math.round(pct * 10);
                lines.add("<white>On target: <green>" + f1(pct) + "%");
            }
            case REACTION -> {
                if (s.times.isEmpty()) { msg(p, "No valid rounds. Try again."); return; }
                double avg = s.times.stream().mapToLong(Long::longValue).average().orElse(0);
                long fastest = s.times.stream().mapToLong(Long::longValue).min().orElse(0);
                score = Math.round(avg);
                lines.add("<white>Average: <green>" + (long) score + " ms <gray>(fastest " + fastest + " ms)");
                lines.add("<white>False starts: <red>" + s.falseStarts);
            }
            default -> {
                int miss = s.shots - s.hits;
                score = Math.max(0, s.hits * 100 - miss * 25);
                lines.add("<white>Score: <green>" + (long) score);
                lines.add("<white>Hits: <green>" + s.hits + " <gray>/ " + s.shots + " shots (" + f1(s.shots == 0 ? 0 : 100.0 * s.hits / s.shots) + "% accuracy)");
                lines.add("<white>Avg time per target: <aqua>" + (s.hits == 0 ? 0 : s.sumMs / s.hits) + " ms");
            }
        }
        boolean pb = savePb(p, s.mode, score);
        p.sendMessage(MM.deserialize("<dark_gray><strikethrough>                    "));
        p.sendMessage(MM.deserialize("<red><bold>" + s.mode.title + " <gray>results"));
        for (String l : lines) p.sendMessage(MM.deserialize(l));
        if (pb) p.sendMessage(MM.deserialize("<gold><bold>NEW PERSONAL BEST"));
        p.sendMessage(MM.deserialize("<dark_gray><strikethrough>                    "));
        p.playSound(p.getLocation(), pb ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
    }

    private Double best(UUID id, Mode m) {
        String path = "players." + id + "." + m.key();
        return data.contains(path) ? data.getDouble(path) : null;
    }

    private boolean savePb(Player p, Mode m, double score) {
        Double old = best(p.getUniqueId(), m);
        data.set("players." + p.getUniqueId() + ".name", p.getName());
        boolean better = old == null || (m.lowerBetter ? score < old : score > old);
        if (better) data.set("players." + p.getUniqueId() + "." + m.key(), score);
        try { data.save(dataFile); } catch (IOException ex) { getLogger().warning("Could not save data: " + ex.getMessage()); }
        return better;
    }

    private void top(Player p, Mode m) {
        List<Entry> list = new ArrayList<>();
        ConfigurationSection ps = data.getConfigurationSection("players");
        if (ps != null) {
            for (String id : ps.getKeys(false)) {
                if (ps.contains(id + "." + m.key())) list.add(new Entry(ps.getString(id + ".name", "?"), ps.getDouble(id + "." + m.key())));
            }
        }
        Comparator<Entry> cmp = Comparator.comparingDouble(Entry::score);
        if (!m.lowerBetter) cmp = cmp.reversed();
        list.sort(cmp);
        p.sendMessage(MM.deserialize(PREFIX + "<red><bold>Top " + m.title));
        if (list.isEmpty()) p.sendMessage(MM.deserialize("<gray>No scores yet."));
        for (int i = 0; i < Math.min(10, list.size()); i++) {
            p.sendMessage(MM.deserialize("<gray>" + (i + 1) + ". <white>" + list.get(i).name() + " <gray>- <green>" + pbText(m, list.get(i).score())));
        }
    }

    // ---------- commands ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] a) {
        if (!(sender instanceof Player p)) return true;
        String sub = a.length > 0 ? a[0].toLowerCase() : "";
        switch (sub) {
            case "" -> openMenu(p);
            case "stop" -> {
                Session s = sessions.get(p.getUniqueId());
                if (s == null) msg(p, "You are not training."); else finish(s, false);
            }
            case "top" -> {
                Mode m = Mode.GRIDSHOT;
                if (a.length > 1) {
                    try { m = Mode.valueOf(a[1].toUpperCase()); }
                    catch (IllegalArgumentException ex) { msg(p, "Modes: gridshot, flick, microshot, tracking, reaction"); return true; }
                }
                top(p, m);
            }
            case "npc", "booth" -> admin(p, a);
            default -> msg(p, "/aim | /aim stop | /aim top [mode]");
        }
        return true;
    }

    private void admin(Player p, String[] a) {
        if (!p.hasPermission("aim.admin")) { msg(p, "No permission."); return; }
        String sub = a.length > 1 ? a[1].toLowerCase() : "";
        if (a[0].equalsIgnoreCase("npc")) {
            if (sub.equals("add")) {
                spawnNpc(p.getLocation());
                msg(p, "Trainer NPC placed.");
            } else if (sub.equals("clear")) {
                int n = 0;
                for (World w : Bukkit.getWorlds()) {
                    for (Villager v : w.getEntitiesByClass(Villager.class)) {
                        if (v.getScoreboardTags().contains(TAG)) { v.remove(); n++; }
                    }
                }
                msg(p, "Removed " + n + " NPC(s) in loaded chunks.");
            } else {
                msg(p, "/aim npc add | /aim npc clear");
            }
        } else {
            List<String> list = new ArrayList<>(getConfig().getStringList("booths"));
            if (sub.equals("add")) {
                Location l = p.getLocation();
                list.add(l.getWorld().getName() + "," + l.getX() + "," + l.getY() + "," + l.getZ() + "," + l.getYaw());
                getConfig().set("booths", list);
                saveConfig();
                loadBooths();
                msg(p, "Booth #" + list.size() + " added. Players will stand here and face this direction.");
            } else if (sub.equals("clear")) {
                getConfig().set("booths", new ArrayList<String>());
                saveConfig();
                loadBooths();
                msg(p, "All booths removed.");
            } else {
                msg(p, "Booths: " + list.size() + ". Use /aim booth add | /aim booth clear");
            }
        }
    }

    // ---------- protection ----------

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (!sessions.containsKey(e.getPlayer().getUniqueId())) return;
        Location f = e.getFrom();
        Location t = e.getTo();
        if (t != null && (f.getX() != t.getX() || f.getY() != t.getY() || f.getZ() != t.getZ())) {
            e.setTo(new Location(f.getWorld(), f.getX(), f.getY(), f.getZ(), t.getYaw(), t.getPitch()));
        }
    }

    @EventHandler
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (!sessions.containsKey(e.getPlayer().getUniqueId())) return;
        String m = e.getMessage().toLowerCase();
        if (m.equals("/aim") || m.startsWith("/aim ") || m.equals("/aimtrainer") || m.startsWith("/aimtrainer ")) return;
        e.setCancelled(true);
        msg(e.getPlayer(), "Finish or <yellow>/aim stop <gray>first.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Session s = sessions.get(e.getPlayer().getUniqueId());
        if (s != null) finish(s, false);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && sessions.containsKey(p.getUniqueId())) e.setCancelled(true);
    }

    @EventHandler
    public void onFood(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && sessions.containsKey(p.getUniqueId())) e.setCancelled(true);
    }
}
