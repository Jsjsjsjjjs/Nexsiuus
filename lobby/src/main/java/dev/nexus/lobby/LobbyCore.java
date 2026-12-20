package dev.nexus.lobby;

import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.weather.WeatherChangeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.time.Duration;
import java.util.*;

public final class LobbyCore extends JavaPlugin implements Listener, PluginMessageListener {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String CHANNEL = "BungeeCord";

    private NamespacedKey actionKey;
    private NamespacedKey npcActionKey;
    private NamespacedKey npcIdKey;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private final Set<UUID> hidden = new HashSet<>();
    private final Map<String, Integer> counts = new HashMap<>();
    private int total = 0;

    /** Marks the GUI so clicks can be recognised. */
    private static final class MenuHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        actionKey = new NamespacedKey(this, "action");
        npcActionKey = new NamespacedKey(this, "npc_action");
        npcIdKey = new NamespacedKey(this, "npc_id");
        if (!singleServerMode()) {
            getServer().getMessenger().registerOutgoingPluginChannel(this, CHANNEL);
            getServer().getMessenger().registerIncomingPluginChannel(this, CHANNEL, this);
        }
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, this::refreshBoards, 20L, 20L);
        getServer().getScheduler().runTaskTimer(this, this::pollCounts, 40L, 100L);
        if (singleServerMode() && getConfig().getBoolean("single-server.automation.enabled", true)) {
            // World creation and block/entity changes must happen on the server thread.
            getServer().getScheduler().runTask(this, this::provisionSingleServerHubs);
        }
    }

    /** Creates missing hub worlds, simple safe spawn plazas and configured NPCs. */
    private void provisionSingleServerHubs() {
        ConfigurationSection automation = getConfig().getConfigurationSection("single-server.automation");
        if (automation == null || !automation.getBoolean("enabled", true)) return;
        List<String> hubs = new ArrayList<>(getConfig().getStringList("single-server.hub-worlds"));
        String mainWorld = getConfig().getString("spawn.world", "world");
        if (!hubs.contains(mainWorld)) hubs.add(mainWorld);
        for (String worldName : hubs) {
            if (worldName == null || !worldName.matches("[A-Za-z0-9_-]{1,64}")) {
                getLogger().warning("Skipping invalid hub world name: " + worldName);
                continue;
            }
            World world = Bukkit.getWorld(worldName);
            if (world == null) world = Bukkit.createWorld(new WorldCreator(worldName).environment(World.Environment.NORMAL));
            if (world == null) {
                getLogger().severe("Could not create hub world " + worldName);
                continue;
            }
            Location centre = hubSpawn(worldName, world);
            world.setSpawnLocation(centre);
            if (automation.getBoolean("build-basic-plaza", true)) buildBasicPlaza(centre, automation);
            spawnConfiguredNpcs(worldName, world, centre);
        }
        getLogger().info("Single-server automation finished: " + hubs.size() + " hub worlds checked; configured NPCs provisioned.");
    }

    private Location hubSpawn(String worldName, World world) {
        if (worldName.equals(getConfig().getString("spawn.world", "world"))) {
            Location configured = spawn();
            return configured != null && configured.getWorld().equals(world) ? configured : world.getSpawnLocation();
        }
        ConfigurationSection configured = getConfig().getConfigurationSection("single-server.automation.spawns." + worldName);
        if (configured != null) {
            double configuredY = configured.getDouble("y", 0);
            double safeY = configuredY > 0 ? configuredY : Math.max(80, world.getHighestBlockYAt(0, 0) + 2);
            return new Location(world, configured.getDouble("x", 0.5), safeY, configured.getDouble("z", 0.5), (float) configured.getDouble("yaw", 0), (float) configured.getDouble("pitch", 0));
        }
        return new Location(world, 0.5, Math.max(80, world.getHighestBlockYAt(0, 0) + 2), 0.5);
    }

    private void buildBasicPlaza(Location centre, ConfigurationSection automation) {
        World world = centre.getWorld();
        int radius = Math.max(5, Math.min(16, automation.getInt("plaza-radius", 8)));
        int y = centre.getBlockY() - 1;
        Material floor = Material.matchMaterial(automation.getString("floor-material", "SMOOTH_QUARTZ"));
        if (floor == null || !floor.isBlock()) floor = Material.SMOOTH_QUARTZ;
        Material trim = Material.matchMaterial(automation.getString("trim-material", "POLISHED_ANDESITE"));
        if (trim == null || !trim.isBlock()) trim = Material.POLISHED_ANDESITE;
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            boolean edge = Math.abs(x) == radius || Math.abs(z) == radius;
            world.getBlockAt(centre.getBlockX() + x, y, centre.getBlockZ() + z).setType(edge ? trim : floor, false);
            for (int dy = 0; dy <= 2; dy++) {
                Material existing = world.getBlockAt(centre.getBlockX() + x, y + 1 + dy, centre.getBlockZ() + z).getType();
                if (existing.isAir() || existing == Material.SHORT_GRASS || existing == Material.TALL_GRASS || existing == Material.SNOW)
                    world.getBlockAt(centre.getBlockX() + x, y + 1 + dy, centre.getBlockZ() + z).setType(Material.AIR, false);
            }
        }
        world.getBlockAt(centre.getBlockX(), y, centre.getBlockZ()).setType(Material.SEA_LANTERN, false);
    }

    private void spawnConfiguredNpcs(String worldName, World world, Location centre) {
        ConfigurationSection entries = getConfig().getConfigurationSection("single-server.automation.npcs." + worldName);
        if (entries == null) return;
        for (String id : entries.getKeys(false)) {
            ConfigurationSection entry = entries.getConfigurationSection(id);
            if (entry == null) continue;
            String menu = entry.getString("menu", "main");
            String npcAction = entry.getString("action", "menu:" + menu);
            ConfigurationSection menuSection = getConfig().getConfigurationSection("menus." + menu);
            if (npcAction.startsWith("menu:") && menuSection == null) { getLogger().warning("NPC " + id + " references missing menu " + menu); continue; }
            boolean exists = world.getEntitiesByClass(Villager.class).stream().anyMatch(v -> id.equals(v.getPersistentDataContainer().get(npcIdKey, PersistentDataType.STRING)));
            if (exists) continue;
            Location at = centre.clone().add(entry.getDouble("x", 0), entry.getDouble("y", 0), entry.getDouble("z", 0));
            String fallbackDisplay = menuSection == null ? id : menuSection.getString("npc-name", menuSection.getString("title", menu));
            String display = entry.getString("name", fallbackDisplay);
            Villager npc = world.spawn(at, Villager.class, v -> {
                v.setAI(false); v.setInvulnerable(true); v.setSilent(true); v.setCollidable(false);
                v.setPersistent(true); v.setRemoveWhenFarAway(false); v.setCustomNameVisible(true);
                v.customName(MM.deserialize(display));
                v.getPersistentDataContainer().set(npcActionKey, PersistentDataType.STRING, npcAction);
                v.getPersistentDataContainer().set(npcIdKey, PersistentDataType.STRING, id);
                v.setProfession(org.bukkit.entity.Villager.Profession.NONE);
                v.setVillagerType(org.bukkit.entity.Villager.Type.PLAINS);
            });
            npc.setRotation((float) entry.getDouble("yaw", 0), 0);
        }
    }

    // ---------- helpers ----------

    private boolean singleServerMode() { return getConfig().getBoolean("single-server.enabled", false); }

    private boolean isLobbyWorld(Player p) {
        if (!singleServerMode()) return true;
        String world = p.getWorld().getName();
        ConfigurationSection section = getConfig().getConfigurationSection("spawn");
        String main = section == null ? "world" : section.getString("world", "world");
        if (world.equals(main)) return true;
        return getConfig().getStringList("single-server.hub-worlds").contains(world);
    }

    private Component c(String s) {
        return MM.deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    private ItemStack item(Material m, String name, List<String> lore, String action) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(c(name));
        if (lore != null) meta.lore(lore.stream().map(this::c).toList());
        if (action != null) meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        it.setItemMeta(meta);
        return it;
    }

    private String actionOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
    }

    private boolean canBuild(Player p) {
        return p.hasPermission("lobby.build") && p.getGameMode() == GameMode.CREATIVE;
    }

    /** Resolve the configured lobby spawn without assuming config or worlds exist. */
    private Location spawn() {
        ConfigurationSection s = getConfig().getConfigurationSection("spawn");
        String worldName = s == null ? "world" : s.getString("world", "world");
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            getLogger().warning("Configured lobby world '" + worldName + "' is not loaded; using the first loaded world's spawn.");
            world = Bukkit.getWorlds().stream().findFirst().orElse(null);
        }
        if (world == null) {
            getLogger().severe("No loaded world is available for the lobby spawn.");
            return null;
        }
        if (s == null) return world.getSpawnLocation();
        return new Location(world, s.getDouble("x", world.getSpawnLocation().getX()),
                s.getDouble("y", world.getSpawnLocation().getY()),
                s.getDouble("z", world.getSpawnLocation().getZ()),
                (float) s.getDouble("yaw", 0), (float) s.getDouble("pitch", 0));
    }

    private void giveHotbar(Player p) {
        p.getInventory().clear();
        p.getInventory().setItem(0, item(Material.COMPASS, "<gold><bold>Game Selector <gray>(Right Click)",
                List.of("<gray>Choose a game to play."), "selector"));
        p.getInventory().setItem(8, visItem(!hidden.contains(p.getUniqueId())));
        p.getInventory().setHeldItemSlot(0);
    }

    private ItemStack visItem(boolean shown) {
        return shown
                ? item(Material.LIME_DYE, "<green><bold>Players: Visible <gray>(Right Click)", List.of("<gray>Click to hide players."), "visibility")
                : item(Material.GRAY_DYE, "<red><bold>Players: Hidden <gray>(Right Click)", List.of("<gray>Click to show players."), "visibility");
    }

    // ---------- network (BungeeCord / Velocity plugin messaging) ----------

    private void connect(Player p, String server) {
        if (singleServerMode()) {
            ConfigurationSection destination = getConfig().getConfigurationSection("single-server.destinations." + server);
            if (destination == null) {
                p.sendMessage(c("<red>No local destination is configured for <white>" + server + "<red>."));
                return;
            }
            String worldName = destination.getString("world", "").trim();
            World targetWorld = Bukkit.getWorld(worldName);
            if (targetWorld == null) {
                p.sendMessage(c("<red>Destination world <white>" + worldName + "<red> is not loaded."));
                return;
            }
            Location target = targetWorld.getSpawnLocation();
            if (destination.contains("x")) target = new Location(targetWorld, destination.getDouble("x"), destination.getDouble("y"), destination.getDouble("z"), (float) destination.getDouble("yaw"), (float) destination.getDouble("pitch"));
            p.setAllowFlight(false);
            p.setFlying(false);
            p.teleport(target);
            String command = destination.getString("command", "").trim();
            if (!command.isEmpty()) Bukkit.getScheduler().runTask(this, () -> Bukkit.dispatchCommand(p, command.startsWith("/") ? command.substring(1) : command));
            return;
        }
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF("Connect");
        out.writeUTF(server);
        p.sendPluginMessage(this, CHANNEL, out.toByteArray());
    }

    private void pollCounts() {
        if (singleServerMode()) {
            total = Bukkit.getOnlinePlayers().size();
            ConfigurationSection destinations = getConfig().getConfigurationSection("single-server.destinations");
            if (destinations != null) for (String key : destinations.getKeys(false)) {
                String worldName = destinations.getString(key + ".world", "");
                World world = Bukkit.getWorld(worldName);
                counts.put(key, world == null ? 0 : world.getPlayers().size());
            }
            return;
        }
        Player any = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        if (any == null) return;
        request(any, "ALL");
        ConfigurationSection games = getConfig().getConfigurationSection("games");
        if (games == null) return;
        for (String key : games.getKeys(false)) request(any, games.getString(key + ".server"));
    }

    private void request(Player via, String server) {
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF("PlayerCount");
        out.writeUTF(server);
        via.sendPluginMessage(this, CHANNEL, out.toByteArray());
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!CHANNEL.equals(channel)) return;
        ByteArrayDataInput in = ByteStreams.newDataInput(message);
        if (!"PlayerCount".equals(in.readUTF())) return;
        String server = in.readUTF();
        int n = in.readInt();
        if ("ALL".equals(server)) total = n; else counts.put(server, n);
    }

    // ---------- scoreboard ----------

    private void refreshBoards() {
        for (Player p : Bukkit.getOnlinePlayers()) if (isLobbyWorld(p)) updateBoard(p);
    }

    private void updateBoard(Player p) {
        Scoreboard sb = boards.computeIfAbsent(p.getUniqueId(), id -> {
            Scoreboard s = Bukkit.getScoreboardManager().getNewScoreboard();
            Objective o = s.registerNewObjective("lobby", Criteria.DUMMY, c(getConfig().getString("scoreboard.title", "Lobby")));
            o.setDisplaySlot(DisplaySlot.SIDEBAR);
            p.setScoreboard(s);
            return s;
        });
        p.setScoreboard(sb);
        Objective o = sb.getObjective("lobby");
        if (o == null) return;
        List<String> lines = getConfig().getStringList("scoreboard.lines");
        int online = total > 0 ? total : Bukkit.getOnlinePlayers().size();
        for (int i = 0; i < lines.size() && i < 15; i++) {
            String entry = "\u00a7" + Integer.toHexString(i) + "\u00a7r";
            Team t = sb.getTeam("l" + i);
            if (t == null) {
                t = sb.registerNewTeam("l" + i);
                t.addEntry(entry);
            }
            t.prefix(c(lines.get(i).replace("%player%", p.getName()).replace("%total%", String.valueOf(online))));
            o.getScore(entry).setScore(lines.size() - i);
        }
    }

    // ---------- menu ----------

    private void openMenu(Player p) { openMenu(p, getConfig().getString("menu.default", "main")); }

    private void openMenu(Player p, String menuKey) {
        ConfigurationSection menu = getConfig().getConfigurationSection("menus." + menuKey);
        if (menu == null) {
            p.sendMessage(c("<red>That NEXUS menu is not configured: <white>" + menuKey));
            return;
        }
        int size = Math.max(9, Math.min(54, ((menu.getInt("size", 27) + 8) / 9) * 9));
        Inventory inv = Bukkit.createInventory(new MenuHolder(), size, c(menu.getString("title", "NEXUS")));
        ItemStack pane = item(Material.BLACK_STAINED_GLASS_PANE, " ", null, null);
        if (menu.getBoolean("fill", true)) for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane);
        ConfigurationSection entries = menu.getConfigurationSection("items");
        if (entries != null) for (String key : entries.getKeys(false)) {
            ConfigurationSection entry = entries.getConfigurationSection(key);
            if (entry == null) continue;
            Material material = Material.matchMaterial(entry.getString("material", "STONE"));
            String action = entry.getString("action", "").trim();
            List<String> lore = entry.getStringList("lore");
            String countKey = entry.getString("count-world", "");
            if (!countKey.isBlank()) {
                World countWorld = Bukkit.getWorld(countKey);
                int count = countWorld == null ? 0 : countWorld.getPlayers().size();
                lore = lore.stream().map(line -> line.replace("%count%", String.valueOf(count))).toList();
            }
            inv.setItem(entry.getInt("slot", 13), item(material == null ? Material.STONE : material,
                    entry.getString("name", key), lore, action));
        }
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
    }

    private void runMenuAction(Player p, String action) {
        if (action == null || action.isBlank()) return;
        if (action.startsWith("menu:")) {
            openMenu(p, action.substring(5));
        } else if (action.startsWith("route:")) {
            String destination = action.substring(6);
            p.closeInventory();
            connect(p, destination);
        } else if (action.startsWith("command:")) {
            String command = action.substring(8).replace("%player%", p.getName()).trim();
            if (!command.isEmpty()) Bukkit.dispatchCommand(p, command.startsWith("/") ? command.substring(1) : command);
            p.closeInventory();
        } else if (action.startsWith("connect:")) {
            connect(p, action.substring(8));
        } else {
            p.sendMessage(c("<red>Unknown menu action."));
        }
    }

    private void toggleVisibility(Player p) {
        boolean wasHidden = hidden.remove(p.getUniqueId());
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other.equals(p)) continue;
            if (wasHidden) p.showPlayer(this, other); else p.hidePlayer(this, other);
        }
        if (!wasHidden) hidden.add(p.getUniqueId());
        p.getInventory().setItem(8, visItem(wasHidden));
        p.sendMessage(c(wasHidden ? "<green>Players are now visible." : "<red>Players are now hidden."));
    }

    // ---------- events ----------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        e.joinMessage(null);
        Location lobbySpawn = spawn();
        if (lobbySpawn != null) p.teleport(lobbySpawn);
        p.setGameMode(GameMode.ADVENTURE);
        p.setHealth(20);
        p.setFoodLevel(20);
        p.setAllowFlight(true);
        giveHotbar(p);
        for (UUID id : hidden) {
            Player h = Bukkit.getPlayer(id);
            if (h != null) h.hidePlayer(this, p);
        }
        p.showTitle(Title.title(
                MM.deserialize(getConfig().getString("join.title", "")),
                MM.deserialize(getConfig().getString("join.subtitle", "")),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(800))));
        p.sendMessage(c(getConfig().getString("join.message", "").replace("%player%", p.getName())));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.3f);
        updateBoard(p);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (!singleServerMode()) return;
        if (isLobbyWorld(p)) {
            p.setGameMode(GameMode.ADVENTURE);
            p.setAllowFlight(true);
            p.setFlying(false);
            giveHotbar(p);
            updateBoard(p);
        } else {
            p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
            if (p.getGameMode() != GameMode.CREATIVE && p.getGameMode() != GameMode.SPECTATOR) {
                p.setAllowFlight(false);
                p.setFlying(false);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        e.quitMessage(null);
        boards.remove(e.getPlayer().getUniqueId());
        hidden.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (!isLobbyWorld(e.getPlayer())) return;
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_AIR
                && e.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) return;
        String action = actionOf(e.getItem());
        if (action == null) return;
        e.setCancelled(true);
        if (action.equals("selector")) openMenu(e.getPlayer());
        else if (action.equals("visibility")) toggleVisibility(e.getPlayer());
    }

    @EventHandler
    public void onBlockInteract(PlayerInteractEvent e) {
        if (!isLobbyWorld(e.getPlayer())) return;
        if (canBuild(e.getPlayer())) return;
        org.bukkit.event.block.Action a = e.getAction();
        if (a == org.bukkit.event.block.Action.PHYSICAL
                || (a == org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK && e.getHand() == EquipmentSlot.HAND)) e.setCancelled(true);
    }

    @EventHandler
    public void onEntityInteract(PlayerInteractEntityEvent e) {
        if (!isLobbyWorld(e.getPlayer())) return;
        String action = e.getRightClicked().getPersistentDataContainer().get(npcActionKey, PersistentDataType.STRING);
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (action != null) {
            e.setCancelled(true);
            Player p = e.getPlayer();
            if (action.startsWith("menu:")) openMenu(p, action.substring(5));
            else runMenuAction(p, action);
            return;
        }
        if (!canBuild(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getView().getTopInventory().getHolder() instanceof MenuHolder) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            String action = actionOf(e.getCurrentItem());
            if (action != null) {
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.0f);
                runMenuAction(p, action);
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof MenuHolder) e.setCancelled(true);
    }

    @EventHandler
    public void onToggleFlight(PlayerToggleFlightEvent e) {
        Player p = e.getPlayer();
        if (!isLobbyWorld(p)) return;
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return;
        e.setCancelled(true);
        p.setAllowFlight(false);
        p.setFlying(false);
        p.setVelocity(p.getLocation().getDirection().multiply(1.2).setY(0.9));
        p.playSound(p.getLocation(), Sound.ENTITY_BAT_TAKEOFF, 0.7f, 1.4f);
        p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation(), 12, 0.25, 0.05, 0.25, 0.02);
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!isLobbyWorld(p)) return;
        Location to = e.getTo();
        if (p.getGameMode() == GameMode.ADVENTURE && !p.getAllowFlight() && p.isOnGround()) p.setAllowFlight(true);
        if (!canBuild(p) && to.getY() < getConfig().getDouble("void-y", 0)) {
            Location configuredSpawn = spawn();
            Location safe = configuredSpawn != null && p.getWorld().equals(configuredSpawn.getWorld())
                    ? configuredSpawn : p.getWorld().getSpawnLocation();
            p.teleport(safe);
            return;
        }
        Location from = e.getFrom();
        if (from.getBlockX() == to.getBlockX() && from.getBlockY() == to.getBlockY() && from.getBlockZ() == to.getBlockZ()) return;
        Block b = to.getBlock();
        if (b.getType() == Material.HEAVY_WEIGHTED_PRESSURE_PLATE) {
            p.setVelocity(to.getDirection().setY(0).normalize().multiply(2.2).setY(1.0));
            p.playSound(to, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.8f, 1.0f);
        }
    }

    @EventHandler public void onBreak(BlockBreakEvent e) { if (isLobbyWorld(e.getPlayer()) && !canBuild(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onPlace(BlockPlaceEvent e) { if (isLobbyWorld(e.getPlayer()) && !canBuild(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onDrop(PlayerDropItemEvent e) { if (isLobbyWorld(e.getPlayer()) && !canBuild(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onSwap(PlayerSwapHandItemsEvent e) { if (isLobbyWorld(e.getPlayer()) && !canBuild(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onHunger(FoodLevelChangeEvent e) { if (e.getEntity() instanceof Player p && isLobbyWorld(p)) e.setCancelled(true); }
    @EventHandler public void onDamage(EntityDamageEvent e) { if (e.getEntity() instanceof Player p && isLobbyWorld(p)) e.setCancelled(true); }
    @EventHandler public void onWeather(WeatherChangeEvent e) { if (singleServerMode() && !e.getWorld().getName().equals(getConfig().getString("spawn.world", "world"))) return; if (e.toWeatherState()) e.setCancelled(true); }

    @EventHandler
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && isLobbyWorld(p) && !canBuild(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onMobSpawn(CreatureSpawnEvent e) {
        if (singleServerMode() && !e.getLocation().getWorld().getName().equals(getConfig().getString("spawn.world", "world"))) return;
        if (e.getSpawnReason() == CreatureSpawnEvent.SpawnReason.NATURAL) e.setCancelled(true);
    }

    // ---------- commands ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) return true;
        if (cmd.getName().equalsIgnoreCase("nexusnpc")) {
            if (!p.hasPermission("lobby.admin")) { p.sendMessage(c("<red>No permission.")); return true; }
            if (args.length < 1) { p.sendMessage(c("<yellow>Usage: /nexusnpc create <menu-key> | remove")); return true; }
            if (args[0].equalsIgnoreCase("create")) {
                if (args.length != 2) { p.sendMessage(c("<yellow>Usage: /nexusnpc create <menu-key>")); return true; }
                ConfigurationSection menu = getConfig().getConfigurationSection("menus." + args[1]);
                ConfigurationSection game = getConfig().getConfigurationSection("games." + args[1]);
                if (menu == null && game == null) { p.sendMessage(c("<red>Unknown menu/game key. Check menus in config.yml.")); return true; }
                String display = menu != null ? menu.getString("npc-name", menu.getString("title", args[1])) : game.getString("name", args[1]);
                String action = menu != null ? "menu:" + args[1] : "connect:" + game.getString("server", "");
                Villager npc = p.getWorld().spawn(p.getLocation(), Villager.class, v -> {
                    v.setAI(false);
                    v.setInvulnerable(true);
                    v.setSilent(true);
                    v.setCollidable(false);
                    v.setPersistent(true);
                    v.setRemoveWhenFarAway(false);
                    v.setCustomNameVisible(true);
                    v.customName(MM.deserialize(display));
                    v.getPersistentDataContainer().set(npcActionKey, PersistentDataType.STRING, action);
                });
                p.sendMessage(c("<green>Created NEXUS NPC for <white>" + args[1] + "<green>. Right-click it to open the menu."));
            } else if (args[0].equalsIgnoreCase("remove")) {
                int removed = 0;
                for (Entity entity : p.getNearbyEntities(4, 4, 4)) {
                    if (entity.getPersistentDataContainer().has(npcActionKey, PersistentDataType.STRING)) { entity.remove(); removed++; }
                }
                p.sendMessage(c("<green>Removed <white>" + removed + " <green>NEXUS NPC(s) nearby."));
            } else p.sendMessage(c("<yellow>Usage: /nexusnpc create <menu-key> | remove"));
        } else if (cmd.getName().equalsIgnoreCase("nexussetup")) {
            if (!p.hasPermission("lobby.admin")) { p.sendMessage(c("<red>No permission.")); return true; }
            if (!singleServerMode()) { p.sendMessage(c("<red>Enable single-server mode first.")); return true; }
            if (args.length > 0 && args[0].equalsIgnoreCase("reload")) reloadConfig();
            provisionSingleServerHubs();
            p.sendMessage(c("<green>NEXUS hub automation completed. Missing hub worlds, basic plazas and configured NPCs have been provisioned."));
        } else if (cmd.getName().equalsIgnoreCase("setlobby")) {
            Location l = p.getLocation();
            getConfig().set("spawn.world", l.getWorld().getName());
            getConfig().set("spawn.x", l.getX());
            getConfig().set("spawn.y", l.getY());
            getConfig().set("spawn.z", l.getZ());
            getConfig().set("spawn.yaw", (double) l.getYaw());
            getConfig().set("spawn.pitch", (double) l.getPitch());
            saveConfig();
            p.sendMessage(c("<green>Lobby spawn set."));
        } else {
            Location lobbySpawn = spawn();
            if (lobbySpawn == null) p.sendMessage(c("<red>Lobby spawn is unavailable: no world is loaded."));
            else p.teleport(lobbySpawn);
        }
        return true;
    }
}
