package dev.nexus.maps;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.session.ClipboardHolder;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.entity.Player;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.FileOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.util.zip.ZipInputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Safe, explicit importer: default imports never overwrite; --replace is backup-first and opt-in. */
public final class NexusMapImporter extends JavaPlugin implements CommandExecutor, TabCompleter, Listener {
    private final Map<String, MapEntry> entries = new LinkedHashMap<>();
    private final Map<String, String> importedFingerprints = new LinkedHashMap<>();
    private File importLedger;
    private boolean importRunning;
    private int batchSucceeded;
    private int batchFailed;
    private static final Pattern SAFE_NAME = Pattern.compile("[a-z0-9_]{1,48}");

    private record MapEntry(String id, String name, String category, String schematic, String metadata, String world, String game, String queue, boolean enabled) {}

    @Override public void onEnable() {
        saveDefaultConfig();
        if (getCommand("nexusmaps") != null) {
            getCommand("nexusmaps").setExecutor(this);
            getCommand("nexusmaps").setTabCompleter(this);
        }
        loadLedger();
        loadManifest();
        getServer().getPluginManager().registerEvents(this, this);
        // Re-apply protection and configured rules to already-loaded imported map worlds.
        for (World world : getServer().getWorlds()) applyMapWorldPolicy(world);
        publishRuntimeRegistry();
        getLogger().info("Loaded " + entries.size() + " map entries. Runtime registry: "
                + new File(getServer().getWorldContainer(), "maps/generated/runtime-map-registry.yml").getAbsolutePath());
    }

    /** Applies stable map-world gamerules. Gamerules alone do not prevent player block edits. */
    private void applyMapWorldPolicy(World world) {
        if (world == null || !isManagedMapWorld(world)) return;
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, getConfig().getBoolean("map-world.gamerules.do-daylight-cycle", false));
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, getConfig().getBoolean("map-world.gamerules.do-weather-cycle", false));
        world.setGameRule(GameRule.DO_MOB_SPAWNING, getConfig().getBoolean("map-world.gamerules.do-mob-spawning", false));
        world.setGameRule(GameRule.MOB_GRIEFING, getConfig().getBoolean("map-world.gamerules.mob-griefing", false));
        world.setGameRule(GameRule.DO_FIRE_TICK, getConfig().getBoolean("map-world.gamerules.do-fire-tick", false));
        world.setGameRule(GameRule.TNT_EXPLODES, getConfig().getBoolean("map-world.gamerules.tnt-explodes", true));
    }

    private boolean isManagedMapWorld(World world) {
        if (world == null) return false;
        for (MapEntry entry : entries.values()) {
            if (entry.enabled() && entry.world().equalsIgnoreCase(world.getName())) return true;
        }
        return false;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void applyPolicyWhenWorldLoads(WorldLoadEvent event) {
        applyMapWorldPolicy(event.getWorld());
    }

    /** Protect imported map terrain by default. Gameplay plugins may explicitly allow their mechanics. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void protectMapBlocks(BlockBreakEvent event) {
        if (getConfig().getBoolean("map-world.protect-blocks", true)
                && isManagedMapWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void protectMapPlacement(BlockPlaceEvent event) {
        if (getConfig().getBoolean("map-world.protect-blocks", true)
                && isManagedMapWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    /** Explosions may still deal entity damage, but must never edit protected map terrain. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void protectMapFromEntityExplosions(EntityExplodeEvent event) {
        if (getConfig().getBoolean("map-world.protect-blocks", true)
                && isManagedMapWorld(event.getLocation().getWorld())) event.blockList().clear();
    }

    /** Prevent block-origin explosions from modifying imported map terrain as well. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void protectMapFromBlockExplosions(BlockExplodeEvent event) {
        if (getConfig().getBoolean("map-world.protect-blocks", true)
                && isManagedMapWorld(event.getBlock().getWorld())) event.blockList().clear();
    }

    private void loadLedger() {
        importLedger = new File(getDataFolder(), "imports.yml");
        importedFingerprints.clear();
        if (!importLedger.isFile()) return;
        YamlConfiguration ledger = YamlConfiguration.loadConfiguration(importLedger);
        ConfigurationSection section = ledger.getConfigurationSection("imports");
        if (section == null) return;
        for (String id : section.getKeys(false)) {
            String fingerprint = section.getString(id + ".fingerprint");
            if (fingerprint != null && fingerprint.matches("[a-f0-9]{64}")) importedFingerprints.put(id, fingerprint);
        }
    }

    private void saveLedger(MapEntry entry, String fingerprint) throws IOException {
        YamlConfiguration ledger = importLedger.isFile() ? YamlConfiguration.loadConfiguration(importLedger) : new YamlConfiguration();
        ledger.set("imports." + entry.id() + ".world", entry.world());
        ledger.set("imports." + entry.id() + ".fingerprint", fingerprint);
        ledger.set("imports." + entry.id() + ".imported-at", java.time.Instant.now().toString());
        if (!getDataFolder().isDirectory() && !getDataFolder().mkdirs()) throw new IOException("Cannot create importer data directory");
        ledger.save(importLedger);
        importedFingerprints.put(entry.id(), fingerprint);
        publishRuntimeRegistry();
    }

    /** Publishes manifest-backed runtime availability for backend plugins without inventing map coordinates. */
    private void publishRuntimeRegistry() {
        File output = new File(getServer().getWorldContainer(), "maps/generated/runtime-map-registry.yml");
        YamlConfiguration registry = new YamlConfiguration();
        registry.set("schema-version", 1);
        registry.set("generated-at", java.time.Instant.now().toString());
        List<Map<String, Object>> maps = new ArrayList<>();
        for (MapEntry entry : entries.values()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", entry.id()); row.put("display-name", entry.name());
            row.put("category", entry.category()); row.put("world", entry.world());
            row.put("enabled", entry.enabled());
            // Publish the exact schematic paste origin so consumers can translate
            // every relative spawn/objective coordinate without relying on the
            // world's integer-rounded Bukkit spawn location.
            row.put("paste-origin", List.of(
                    getConfig().getInt("paste-origin.x", 0),
                    getConfig().getInt("paste-origin.y", 64),
                    getConfig().getInt("paste-origin.z", 0)));
            if (!entry.game().isBlank()) row.put("game", entry.game());
            if (!entry.queue().isBlank()) row.put("queue", entry.queue());
            File folder = new File(Bukkit.getWorldContainer(), entry.world());
            boolean folderReady = folder.isDirectory() && new File(folder, "level.dat").isFile();
            String current = null;
            try { current = fingerprint(entry); } catch (IOException ignored) { }
            String recorded = importedFingerprints.get(entry.id());
            boolean verified = entry.enabled() && folderReady && current != null && current.equals(recorded);
            row.put("world-folder-ready", folderReady);
            row.put("source-fingerprint", current == null ? "" : current);
            row.put("imported-fingerprint", recorded == null ? "" : recorded);
            row.put("verified", verified);
            row.put("loaded", Bukkit.getWorld(entry.world()) != null);
            if (entry.metadata() != null && !entry.metadata().isBlank()) {
                try {
                    Map<String, Object> metadata = readMetadataDocument(entry);
                    validateMetadataDocument(entry, metadata);
                    row.put("metadata", metadata);
                    row.put("metadata-valid", true);
                } catch (IOException invalidMetadata) {
                    row.put("metadata-valid", false);
                    row.put("metadata-error", invalidMetadata.getMessage());
                }
            } else {
                row.put("metadata-valid", true);
            }
            if (entry.category().equalsIgnoreCase("bedwars")) row.put("queue", "");
            maps.add(row);
        }
        registry.set("maps", maps);
        try {
            File parent = output.getParentFile();
            if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("cannot create maps/generated directory");
            File temp = new File(parent, output.getName() + ".tmp");
            registry.save(temp);
            try {
                Files.move(temp.toPath(), output.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                Files.move(temp.toPath(), output.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            getLogger().severe("Could not publish runtime map registry: " + ex.getMessage());
        }
    }

    private String fingerprint(MapEntry entry) throws IOException {
        File root = new File(getServer().getWorldContainer(), "maps");
        File schematic = new File(root, entry.schematic());
        String rootPath = root.getCanonicalPath() + File.separator;
        if (!schematic.getCanonicalPath().startsWith(rootPath) || !schematic.isFile()) throw new IOException("Missing or unsafe schematic path");
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(Files.readAllBytes(schematic.toPath()));
            if (entry.metadata() != null && !entry.metadata().isBlank()) {
                File metadata = new File(root, entry.metadata());
                if (!metadata.getCanonicalPath().startsWith(rootPath) || !metadata.isFile()) throw new IOException("Missing or unsafe metadata file: " + entry.metadata());
                digest.update(entry.metadata().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                digest.update(Files.readAllBytes(metadata.toPath()));
            }
            digest.update(entry.world().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            digest.update(getDescription().getVersion().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String origin = getConfig().getInt("paste-origin.x", 0) + "," + getConfig().getInt("paste-origin.y", 64) + "," + getConfig().getInt("paste-origin.z", 0);
            digest.update(origin.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException("SHA-256 unavailable", impossible); }
    }

    private boolean isUnchangedImported(MapEntry entry) {
        try {
            String recorded = importedFingerprints.get(entry.id());
            File worldFolder = new File(Bukkit.getWorldContainer(), entry.world());
            return recorded != null && recorded.equals(fingerprint(entry))
                    && worldFolder.isDirectory() && new File(worldFolder, "level.dat").isFile();
        } catch (IOException ex) { return false; }
    }

    /** Prefer an atomic same-filesystem directory move, with a conservative same-volume fallback. */
    private void moveDirectory(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
            Files.move(source, target);
        }
    }

    private void loadManifest() {
        entries.clear();
        File manifest = new File(getServer().getWorldContainer(), getConfig().getString("manifest", "maps/manifest.yml"));
        if (!manifest.isFile()) {
            getLogger().severe("Manifest not found: " + manifest.getAbsolutePath() + ". Copy the repository maps/ directory beside the server folder.");
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(manifest);
        int schemaVersion = yaml.getInt("schema-version", -1);
        if (schemaVersion != 1) {
            getLogger().severe("Unsupported map manifest schema-version " + schemaVersion + "; expected 1. No maps were loaded.");
            return;
        }
        Set<String> worlds = new HashSet<>();
        for (Map<?, ?> raw : yaml.getMapList("maps")) {
            Object id = raw.get("id"), name = raw.get("display-name"), category = raw.get("category"), schematic = raw.get("schematic"), metadata = raw.get("metadata"), world = raw.get("world");
            if (id == null || name == null || category == null || schematic == null || world == null) {
                getLogger().warning("Skipped malformed manifest entry: required id/display-name/category/schematic/world field missing.");
                continue;
            }
            String mapId = id.toString().trim();
            String worldName = world.toString().trim();
            String schematicPath = schematic.toString().trim();
            if (!SAFE_NAME.matcher(mapId).matches() || !SAFE_NAME.matcher(worldName).matches()) {
                getLogger().warning("Skipped unsafe map id/world name: " + mapId + " / " + worldName);
                continue;
            }
            if (schematicPath.isBlank() || new File(schematicPath).isAbsolute() || schematicPath.contains("..")) {
                getLogger().warning("Skipped unsafe schematic path for " + mapId);
                continue;
            }
            boolean enabled = !Boolean.FALSE.equals(raw.get("enabled"));
            // Manifest entries are read from yaml.getMapList(), so values must be
            // read from the current raw map (there is no ConfigurationSection here).
            String categoryName = category.toString().trim().toLowerCase(Locale.ROOT);
            if (!Set.of("practice", "bedwars", "parkour", "minigames", "ffa").contains(categoryName)) {
                getLogger().warning("Skipped map with unsupported category '" + categoryName + "': " + mapId);
                continue;
            }
            Object gameValue = raw.get("game");
            Object queueValue = raw.get("queue");
            String game = gameValue == null ? "" : gameValue.toString().trim().toLowerCase(Locale.ROOT);
            String queue = queueValue == null ? "" : queueValue.toString().trim().toLowerCase(Locale.ROOT);
            if (categoryName.equals("minigames") && !Set.of("spleef", "tntrun").contains(game)) {
                getLogger().warning("Skipped minigame map with unsupported game '" + game + "': " + mapId);
                continue;
            }
            if (categoryName.equals("bedwars") && !Set.of("solo", "doubles", "quads").contains(queue)) {
                getLogger().warning("Skipped BedWars map with unsupported queue '" + queue + "': " + mapId);
                continue;
            }
            MapEntry e = new MapEntry(mapId, name.toString().trim(), categoryName, schematicPath,
                    metadata == null ? "" : metadata.toString().trim(), worldName, game, queue, enabled);
            if (entries.containsKey(e.id())) {
                getLogger().warning("Duplicate map id ignored: " + e.id());
                continue;
            }
            if (!worlds.add(e.world())) {
                getLogger().warning("Duplicate world name ignored for map " + e.id() + ": " + e.world());
                continue;
            }
            entries.put(e.id(), e);
        }
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("nexus.maps.admin")) { sender.sendMessage("§cYou do not have permission."); return true; }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (importRunning) { sender.sendMessage("§cCannot reload while an import batch is running."); return true; }
            reloadConfig();
            loadLedger();
            loadManifest();
            publishRuntimeRegistry();
            sender.sendMessage("§aReloaded map importer config and manifest: " + entries.size() + " valid entries.");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            sender.sendMessage("§6NEXUS Maps §7- §f" + entries.size() + " manifest entries");
            for (MapEntry e : entries.values()) {
                World loaded = Bukkit.getWorld(e.world());
                boolean folder = new File(Bukkit.getWorldContainer(), e.world()).isDirectory();
                String state = isUnchangedImported(e) ? "imported / unchanged" : loaded != null ? "loaded / unverified" : folder ? "saved / unverified" : "not imported";
                sender.sendMessage((e.enabled() ? "§a" : "§7") + e.id() + " §8→ §f" + e.world() + " §7[" + state + "]");
            }
            return true;
        }
        if (args[0].equalsIgnoreCase("verify")) {
            if (args.length != 2) { sender.sendMessage("§eUsage: /nexusmaps verify <id>"); return true; }
            MapEntry entry = entries.get(args[1].toLowerCase(Locale.ROOT));
            if (entry == null) { sender.sendMessage("§cUnknown map ID."); return true; }
            File folder = new File(Bukkit.getWorldContainer(), entry.world());
            World loaded = Bukkit.getWorld(entry.world());
            boolean level = new File(folder, "level.dat").isFile();
            boolean ledger = isUnchangedImported(entry);
            sender.sendMessage("§6Map verification: §f" + entry.id());
            sender.sendMessage((level ? "§aPASS" : "§cFAIL") + " §7world folder and level.dat");
            sender.sendMessage((loaded != null ? "§aPASS" : "§eWARN") + " §7world " + (loaded != null ? "loaded" : "not loaded"));
            sender.sendMessage((ledger ? "§aPASS" : "§cFAIL") + " §7source fingerprint matches import ledger");
            sender.sendMessage(level && ledger ? "§aVERIFIED: imported source matches ledger. In-game gameplay still requires operator inspection." : "§cNOT VERIFIED: do not route players to this map.");
            return true;
        }
        if (args[0].equalsIgnoreCase("backup")) {
            if (args.length != 2) { sender.sendMessage("§eUsage: /nexusmaps backup <id>"); return true; }
            MapEntry entry = entries.get(args[1].toLowerCase(Locale.ROOT));
            if (entry == null) { sender.sendMessage("§cUnknown map ID."); return true; }
            try {
                File archive = backupWorld(entry);
                sender.sendMessage("§aBackup created: §f" + archive.getAbsolutePath());
            } catch (Exception ex) {
                sender.sendMessage("§cBackup failed: " + ex.getMessage());
                getLogger().severe("World backup failed for " + entry.id() + ": " + ex.getMessage());
            }
            return true;
        }
        if (args[0].equalsIgnoreCase("restore")) {
            if (args.length != 3) { sender.sendMessage("§eUsage: /nexusmaps restore <id> <backup-file.zip>"); return true; }
            MapEntry entry = entries.get(args[1].toLowerCase(Locale.ROOT));
            if (entry == null) { sender.sendMessage("§cUnknown map ID."); return true; }
            try {
                File restored = restoreWorld(entry, args[2]);
                sender.sendMessage("§aRestored world folder: §f" + restored.getAbsolutePath());
                sender.sendMessage("§eThe world is not loaded automatically. Restart or load it during maintenance, then run /nexusmaps verify " + entry.id() + ".");
            } catch (Exception ex) {
                sender.sendMessage("§cRestore refused/failed: " + ex.getMessage());
                getLogger().warning("World restore failed for " + entry.id() + ": " + ex.getMessage());
            }
            return true;
        }
        if (args[0].equalsIgnoreCase("check")) {
            if (args.length != 2) { sender.sendMessage("§eUsage: /nexusmaps check <id|category|all>"); return true; }
            List<MapEntry> selected = selectEntries(args[1]);
            if (selected.isEmpty()) { sender.sendMessage("§cNo enabled maps matched that selector."); return true; }
            long free = new File(getServer().getWorldContainer().getAbsolutePath()).getUsableSpace();
            sender.sendMessage("§6NEXUS import preflight §7- §f" + selected.size() + " map(s); free disk: " + (free / 1024 / 1024) + " MiB");
            int ready = 0;
            for (MapEntry entry : selected) {
                String issue = inspectEntry(entry);
                if (issue == null) { ready++; sender.sendMessage("§aREADY §f" + entry.id() + " §7→ " + entry.world()); }
                else sender.sendMessage("§cBLOCKED §f" + entry.id() + " §7- " + issue);
            }
            sender.sendMessage("§ePreflight result: " + ready + "/" + selected.size() + " ready. This checks files and conflicts; it does not guarantee sufficient memory or a successful live paste.");
            return true;
        }
        if (!args[0].equalsIgnoreCase("import") || args.length < 2 || args.length > 4) {
            sender.sendMessage("§eUsage: /nexusmaps status | check <id|category|all> | verify <id> | backup <id> | restore <id> <backup-file.zip> | import <id|category|all> [--dry-run] [--replace]"); return true;
        }
        boolean dryRun = false;
        boolean replace = false;
        for (int i = 2; i < args.length; i++) {
            if (args[i].equalsIgnoreCase("--dry-run")) dryRun = true;
            else if (args[i].equalsIgnoreCase("--replace")) replace = true;
            else { sender.sendMessage("§cUnknown import option: " + args[i]); return true; }
        }
        if (dryRun && replace) { sender.sendMessage("§cChoose either --dry-run or --replace, not both."); return true; }
        if (importRunning) { sender.sendMessage("§cA map import batch is already running. Please wait for it to finish."); return true; }
        List<MapEntry> requested = selectEntries(args[1]);
        if (requested.isEmpty()) {
            sender.sendMessage("§cUnknown map id/category or no enabled maps in that category. Run /nexusmaps status.");
            return true;
        }
        int blocked = 0;
        for (MapEntry entry : requested) {
            String issue = inspectEntry(entry, replace);
            if (issue != null) { blocked++; sender.sendMessage("§cPreflight blocked " + entry.id() + ": " + issue); }
        }
        if (blocked > 0) {
            sender.sendMessage("§cImport cancelled: " + blocked + " selected map(s) failed preflight. Fix the listed issues and retry.");
            return true;
        }
        if (requested.isEmpty()) { sender.sendMessage("§cNo enabled maps selected."); return true; }
        if (dryRun) {
            int unchanged = 0;
            for (MapEntry entry : requested) {
                if (isUnchangedImported(entry)) { unchanged++; sender.sendMessage("§eSKIP §f" + entry.id() + " §7- already imported; source hashes unchanged"); }
                else sender.sendMessage("§aREADY §f" + entry.id() + " §7→ " + entry.world());
            }
            sender.sendMessage("§6Dry-run complete: " + (requested.size() - unchanged) + " ready, " + unchanged + " unchanged. No worlds were modified.");
            return true;
        }
        importRunning = true;
        batchSucceeded = 0;
        batchFailed = 0;
        sender.sendMessage("§eStarting " + requested.size() + " import(s)" + (replace ? " with protected replacement" : "") + ". Each schematic paste runs synchronously; schedule this during maintenance.");
        importNext(sender, requested, 0, replace);
        return true;
    }


    /** Creates an atomic ZIP snapshot of an imported world before any operator maintenance. */
    private File backupWorld(MapEntry entry) throws IOException {
        File worldFolder = new File(Bukkit.getWorldContainer(), entry.world());
        if (!worldFolder.isDirectory() || !new File(worldFolder, "level.dat").isFile())
            throw new IOException("world folder is missing or has no level.dat");
        World loaded = Bukkit.getWorld(entry.world());
        if (loaded != null) loaded.save();
        File backupDir = new File(getDataFolder(), "backups");
        if (!backupDir.isDirectory() && !backupDir.mkdirs()) throw new IOException("cannot create backup directory");
        String stamp = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(java.time.ZoneOffset.UTC).format(java.time.Instant.now());
        File target = new File(backupDir, entry.id() + "-" + stamp + ".zip");
        File temp = new File(backupDir, target.getName() + ".tmp");
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(temp)); var paths = Files.walk(worldFolder.toPath())) {
            for (Path path : paths.sorted().toList()) {
                if (Files.isSymbolicLink(path)) throw new IOException("world contains a symbolic link: " + path);
                if (!Files.isRegularFile(path)) continue;
                String fileName = path.getFileName().toString();
                if (fileName.equals("session.lock")) continue;
                String relative = worldFolder.toPath().relativize(path).toString().replace(File.separatorChar, '/');
                zip.putNextEntry(new ZipEntry(relative));
                Files.copy(path, zip);
                zip.closeEntry();
            }
        } catch (Exception ex) {
            Files.deleteIfExists(temp.toPath());
            if (ex instanceof IOException io) throw io;
            throw new IOException("could not archive world", ex);
        }
        try {
            Files.move(temp.toPath(), target.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
            Files.move(temp.toPath(), target.toPath());
        }
        return target;
    }

    /** Restores only into a missing, unloaded world folder. Existing worlds are never overwritten. */
    private File restoreWorld(MapEntry entry, String archiveName) throws IOException {
        if (!archiveName.matches(Pattern.quote(entry.id()) + "-[0-9]{8}-[0-9]{6}\\.zip"))
            throw new IOException("backup filename must be a timestamped backup for this map ID");
        File backupDir = new File(getDataFolder(), "backups").getCanonicalFile();
        File archive = new File(backupDir, archiveName).getCanonicalFile();
        if (!archive.getParentFile().equals(backupDir) || !archive.isFile()) throw new IOException("backup archive not found in importer backups directory");
        File destination = new File(Bukkit.getWorldContainer(), entry.world()).getCanonicalFile();
        if (Bukkit.getWorld(entry.world()) != null || destination.exists())
            throw new IOException("target world already exists or is loaded; restore never overwrites worlds");
        File staging = new File(Bukkit.getWorldContainer(), ".nexus-restore-" + entry.id() + "-" + System.nanoTime()).getCanonicalFile();
        if (!staging.getParentFile().equals(destination.getParentFile())) throw new IOException("invalid staging path");
        if (!staging.mkdirs()) throw new IOException("cannot create staging directory");
        long totalBytes = 0;
        int files = 0;
        try (ZipInputStream zip = new ZipInputStream(new FileInputStream(archive))) {
            ZipEntry item;
            while ((item = zip.getNextEntry()) != null) {
                Path relative = Path.of(item.getName());
                if (relative.isAbsolute() || item.getName().contains("\\") || item.getName().startsWith("/") || relative.normalize().startsWith(".."))
                    throw new IOException("unsafe path in backup archive");
                Path output = staging.toPath().resolve(relative).normalize();
                if (!output.startsWith(staging.toPath())) throw new IOException("archive entry escapes staging directory");
                if (item.isDirectory()) Files.createDirectories(output);
                else {
                    Files.createDirectories(output.getParent());
                    try (var out = Files.newOutputStream(output)) {
                        byte[] buffer = new byte[8192]; int read;
                        while ((read = zip.read(buffer)) != -1) {
                            totalBytes += read;
                            if (totalBytes > 8L * 1024 * 1024 * 1024) throw new IOException("backup exceeds 8 GiB safety limit");
                            out.write(buffer, 0, read);
                        }
                    }
                    files++;
                }
                zip.closeEntry();
            }
            if (files == 0 || !new File(staging, "level.dat").isFile()) throw new IOException("archive is incomplete: level.dat is missing");
            try {
                Files.move(staging.toPath(), destination.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                Files.move(staging.toPath(), destination.toPath());
            }
            return destination;
        } catch (Exception ex) {
            try (var paths = Files.walk(staging.toPath())) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            } catch (Exception cleanup) { getLogger().warning("Could not remove restore staging directory " + staging + ": " + cleanup.getMessage()); }
            if (ex instanceof IOException io) throw io;
            throw new IOException("could not restore backup", ex);
        }
    }


    private record LocationSpec(double x, double y, double z, float yaw, float pitch) {}

    /** Loads the complete metadata document (the repository uses JSON, a YAML flow-syntax subset). */
    private Map<String, Object> readMetadataDocument(MapEntry entry) throws IOException {
        if (entry.metadata() == null || entry.metadata().isBlank()) return Map.of();
        File root = new File(getServer().getWorldContainer(), "maps");
        File metadata = new File(root, entry.metadata());
        String rootPath = root.getCanonicalPath() + File.separator;
        if (!metadata.getCanonicalPath().startsWith(rootPath) || !metadata.isFile())
            throw new IOException("metadata missing or unsafe for " + entry.id());
        YamlConfiguration values = YamlConfiguration.loadConfiguration(metadata);
        return new LinkedHashMap<>(values.getValues(false));
    }

    /** Validates all supported coordinate groups, including BedWars team spawn/bed/generator/shop data. */
    private void validateMetadataDocument(MapEntry entry, Map<String, Object> metadata) throws IOException {
        Object sizeValue = metadata.get("size");
        double[] size = null;
        if (sizeValue instanceof List<?> dimensions && dimensions.size() >= 3) {
            size = new double[3];
            for (int i = 0; i < 3; i++) {
                if (!(dimensions.get(i) instanceof Number number) || !Double.isFinite(number.doubleValue()) || number.doubleValue() <= 0)
                    throw new IOException("metadata size must contain three positive numeric dimensions for " + entry.id());
                size[i] = number.doubleValue();
            }
        }
        validateCoordinate(entry, "waiting", metadata.get("waiting"), size, 3, 5);
        validateCoordinate(entry, "start", metadata.get("start"), size, 3, 5);
        Object spawns = metadata.get("spawns");
        if (spawns != null) {
            if (!(spawns instanceof List<?> list)) throw new IOException("metadata spawns must be an array for " + entry.id());
            for (int i = 0; i < list.size(); i++) validateCoordinate(entry, "spawns[" + i + "]", list.get(i), size, 3, 5);
        }
        Object teams = metadata.get("teams");
        if (teams != null) {
            if (!(teams instanceof List<?> list) || list.size() < 2) throw new IOException("BedWars metadata teams must contain at least two teams for " + entry.id());
            Set<String> names = new HashSet<>();
            for (int i = 0; i < list.size(); i++) {
                if (!(list.get(i) instanceof Map<?, ?> team)) throw new IOException("metadata teams[" + i + "] must be an object for " + entry.id());
                Object name = team.get("name");
                if (name == null || !SAFE_NAME.matcher(name.toString().toLowerCase(Locale.ROOT)).matches() || !names.add(name.toString().toLowerCase(Locale.ROOT)))
                    throw new IOException("metadata team names must be unique safe identifiers for " + entry.id());
                for (String key : List.of("spawn", "bed", "gen", "shop")) {
                    if (team.containsKey(key)) validateCoordinate(entry, "teams[" + i + "]." + key, team.get(key), size, 3, key.equals("bed") || key.equals("gen") ? 3 : 5);
                }
                for (String required : List.of("spawn", "bed", "gen")) if (!team.containsKey(required))
                    throw new IOException("metadata team " + name + " is missing " + required + " for " + entry.id());
            }
        }
    }

    private void validateCoordinate(MapEntry entry, String label, Object value, double[] size, int min, int max) throws IOException {
        if (value == null) return;
        if (!(value instanceof List<?> coordinates) || coordinates.size() < min || coordinates.size() > max)
            throw new IOException("metadata " + label + " must be a numeric coordinate array for " + entry.id());
        for (int i = 0; i < coordinates.size(); i++) {
            if (!(coordinates.get(i) instanceof Number number) || !Double.isFinite(number.doubleValue()))
                throw new IOException("metadata " + label + " contains a non-numeric coordinate for " + entry.id());
            if (i < 3 && size != null && (number.doubleValue() < 0 || number.doubleValue() > size[i]))
                throw new IOException("metadata " + label + " lies outside declared map dimensions for " + entry.id());
        }
    }

    /** Reads schematic-relative waiting/start/first-spawn coordinates from the map's JSON metadata. */
    private LocationSpec readMetadataSpawn(MapEntry entry) throws IOException {
        if (entry.metadata() == null || entry.metadata().isBlank()) return null;
        Map<String, Object> document = readMetadataDocument(entry);
        validateMetadataDocument(entry, document);
        Object candidate = document.get("waiting");
        if (!(candidate instanceof List<?>)) candidate = document.get("start");
        if (!(candidate instanceof List<?>)) {
            List<?> spawns = document.get("spawns") instanceof List<?> list ? list : null;
            if (spawns != null && !spawns.isEmpty()) candidate = spawns.get(0);
        }
        if (!(candidate instanceof List<?> coordinates) || coordinates.size() < 3) return null;
        try {
            double sx = ((Number) coordinates.get(0)).doubleValue();
            double sy = ((Number) coordinates.get(1)).doubleValue();
            double sz = ((Number) coordinates.get(2)).doubleValue();
            float yaw = coordinates.size() > 3 ? ((Number) coordinates.get(3)).floatValue() : 0f;
            float pitch = coordinates.size() > 4 ? ((Number) coordinates.get(4)).floatValue() : 0f;
            if (!Double.isFinite(sx) || !Double.isFinite(sy) || !Double.isFinite(sz)
                    || !Float.isFinite(yaw) || !Float.isFinite(pitch)
                    || Math.abs(sx) > 100000 || Math.abs(sy) > 100000 || Math.abs(sz) > 100000)
                throw new IOException("metadata contains invalid spawn coordinates for " + entry.id());
            return new LocationSpec(sx, sy, sz, yaw, pitch);
        } catch (ClassCastException | IndexOutOfBoundsException ex) {
            throw new IOException("metadata spawn must be a numeric [x,y,z,yaw,pitch] array for " + entry.id(), ex);
        }
    }

    private List<MapEntry> selectEntries(String selectorText) {
        String selector = selectorText.toLowerCase(Locale.ROOT);
        List<MapEntry> selected = new ArrayList<>();
        if (selector.equals("all")) entries.values().stream().filter(MapEntry::enabled).forEach(selected::add);
        else if (entries.containsKey(selector)) {
            MapEntry entry = entries.get(selector);
            if (entry.enabled()) selected.add(entry);
        } else entries.values().stream().filter(MapEntry::enabled)
                .filter(entry -> entry.category().equalsIgnoreCase(selector)).forEach(selected::add);
        return selected;
    }

    /** Performs non-mutating checks before any world folder is created. */
    private String inspectEntry(MapEntry entry) { return inspectEntry(entry, false); }

    private String inspectEntry(MapEntry entry, boolean replace) {
        File worldFolder = new File(Bukkit.getWorldContainer(), entry.world());
        if (worldFolder.exists() || Bukkit.getWorld(entry.world()) != null) {
            if (isUnchangedImported(entry)) return null;
            if (!replace) return "world folder already exists and is not verified as this unchanged import (use --replace only after a backup is acceptable)";
            World loaded = Bukkit.getWorld(entry.world());
            if (loaded != null && !loaded.getPlayers().isEmpty()) return "world is loaded with players; evacuate players before replacement";
            if (!worldFolder.isDirectory() || !new File(worldFolder, "level.dat").isFile()) return "existing target is not a valid world folder; manual inspection required";
        }
        try {
            File root = new File(getServer().getWorldContainer(), "maps");
            File schematic = new File(root, entry.schematic());
            String rootPath = root.getCanonicalPath() + File.separator;
            String schematicPath = schematic.getCanonicalPath();
            if (!schematicPath.startsWith(rootPath) || !schematic.isFile()) return "schematic missing or path escapes maps directory";
            if (entry.metadata() != null && !entry.metadata().isBlank()) {
                File metadata = new File(root, entry.metadata());
                String metadataPath = metadata.getCanonicalPath();
                if (!metadataPath.startsWith(rootPath) || !metadata.isFile()) return "metadata missing or path escapes maps directory";
                Map<String, Object> metadataDocument = readMetadataDocument(entry);
                validateMetadataDocument(entry, metadataDocument); // Validate all supported spawn/team coordinate groups.
            }
            ClipboardFormat format = ClipboardFormats.findByFile(schematic);
            if (format == null) return "unsupported schematic format";
            try (FileInputStream in = new FileInputStream(schematic); ClipboardReader reader = format.getReader(in)) {
                Clipboard clipboard = reader.read();
                long volume = (long) clipboard.getRegion().getWidth() * clipboard.getRegion().getHeight() * clipboard.getRegion().getLength();
                if (volume <= 0 || volume > 2_000_000L) return "invalid or oversized schematic volume: " + volume;
            }
            return null;
        } catch (Exception ex) { return "cannot read schematic: " + ex.getMessage(); }
    }

    private void importNext(CommandSender sender, List<MapEntry> list, int index, boolean replace) {
        if (index >= list.size()) {
            importRunning = false;
            sender.sendMessage("§6NEXUS import summary §7- §a" + batchSucceeded + " succeeded §7/ §c" + batchFailed + " failed or skipped §7(out of " + list.size() + ").");
            return;
        }
        MapEntry entry = list.get(index);
        Bukkit.getScheduler().runTask(this, () -> {
            boolean success;
            try {
                success = importOne(sender, entry, replace);
            } catch (Throwable error) {
                success = false;
                getLogger().severe("Unexpected importer error for " + entry.id() + ": " + error.getMessage());
                sender.sendMessage("§cUnexpected error importing " + entry.id() + ". Check console.");
            }
            if (success) {
                batchSucceeded++;
                sender.sendMessage("§aImported §f" + entry.name() + " §7→ §f" + entry.world());
            } else batchFailed++;
            importNext(sender, list, index + 1, replace);
        });
    }

    private boolean importOne(CommandSender sender, MapEntry entry, boolean replace) {
        File worldFolder = new File(Bukkit.getWorldContainer(), entry.world());
        if (worldFolder.exists() || Bukkit.getWorld(entry.world()) != null) {
            if (isUnchangedImported(entry)) {
                sender.sendMessage("§eSkipped " + entry.id() + ": already imported; schematic and metadata hashes are unchanged.");
                return true;
            }
            if (!replace) {
                sender.sendMessage("§cRefusing " + entry.id() + ": world exists and differs from the import ledger. Use --replace to create a backup and replace it.");
                return false;
            }
        }
        String newFingerprint;
        try { newFingerprint = fingerprint(entry); }
        catch (IOException ex) { sender.sendMessage("§cReplacement/import blocked: " + ex.getMessage()); return false; }
        File quarantine = new File(Bukkit.getWorldContainer(), ".nexus-replaced-" + entry.id() + "-" + System.nanoTime());
        boolean quarantined = false;
        if (worldFolder.exists() || Bukkit.getWorld(entry.world()) != null) {
            World existing = Bukkit.getWorld(entry.world());
            if (existing != null && !existing.getPlayers().isEmpty()) {
                sender.sendMessage("§cRefusing replacement: evacuate all players from " + entry.world() + " first.");
                return false;
            }
            try {
                backupWorld(entry);
                if (existing != null && !Bukkit.unloadWorld(existing, true)) throw new IOException("server refused to unload existing world");
                if (!worldFolder.isDirectory() || !new File(worldFolder, "level.dat").isFile()) throw new IOException("existing world folder changed during replacement preflight");
                moveDirectory(worldFolder.toPath(), quarantine.toPath());
                quarantined = true;
            } catch (Exception ex) {
                sender.sendMessage("§cReplacement stopped before import: " + ex.getMessage());
                getLogger().warning("Could not safely stage existing world for " + entry.id() + ": " + ex.getMessage());
                return false;
            }
        }
        File root = new File(getServer().getWorldContainer(), "maps");
        File schematic = new File(root, entry.schematic());
        World createdWorld = null;
        boolean worldCreatedByThisImport = false;
        try {
            String rootPath = root.getCanonicalPath() + File.separator;
            String schematicPath = schematic.getCanonicalPath();
            if (!schematicPath.startsWith(rootPath) || !schematic.isFile()) {
                throw new IOException("missing or unsafe schematic path: " + schematic);
            }
            ClipboardFormat format = ClipboardFormats.findByFile(schematic);
            if (format == null) throw new IOException("unsupported schematic format: " + schematic.getName());
            Clipboard clipboard;
            try (FileInputStream in = new FileInputStream(schematic); ClipboardReader reader = format.getReader(in)) {
                clipboard = reader.read();
            }
            long volume = (long) clipboard.getRegion().getWidth() * clipboard.getRegion().getHeight() * clipboard.getRegion().getLength();
            if (volume <= 0 || volume > 2_000_000L) {
                throw new IOException("invalid/oversized schematic volume: " + volume);
            }

            World.Environment environment;
            try { environment = World.Environment.valueOf(getConfig().getString("environment", "NORMAL").toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException ex) { environment = World.Environment.NORMAL; }
            createdWorld = new WorldCreator(entry.world()).environment(environment).type(WorldType.NORMAL).createWorld();
            if (createdWorld == null) throw new IOException("could not create world " + entry.world());
            worldCreatedByThisImport = true;
            createdWorld.setAutoSave(true);
            applyMapWorldPolicy(createdWorld);
            createdWorld.setTime(6000);
            int x = getConfig().getInt("paste-origin.x", 0), y = getConfig().getInt("paste-origin.y", 64), z = getConfig().getInt("paste-origin.z", 0);
            try (EditSession editSession = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(createdWorld))) {
                Operations.complete(new ClipboardHolder(clipboard).createPaste(editSession)
                        .to(BlockVector3.at(x, y, z)).ignoreAirBlocks(false).build());
            }
            LocationSpec metadataSpawn = readMetadataSpawn(entry);
            if (metadataSpawn != null) {
                int spawnX = x + (int) Math.floor(metadataSpawn.x());
                int spawnY = y + (int) Math.floor(metadataSpawn.y());
                int spawnZ = z + (int) Math.floor(metadataSpawn.z());
                if (spawnY < createdWorld.getMinHeight() || spawnY >= createdWorld.getMaxHeight())
                    throw new IOException("metadata spawn Y is outside world height: " + spawnY);
                createdWorld.setSpawnLocation(new org.bukkit.Location(createdWorld, x + metadataSpawn.x(),
                        y + metadataSpawn.y(), z + metadataSpawn.z(), metadataSpawn.yaw(), metadataSpawn.pitch()));
                getLogger().info("Applied metadata spawn for " + entry.id() + " at " + spawnX + "," + spawnY + "," + spawnZ);
            } else {
                createdWorld.setSpawnLocation(x + clipboard.getDimensions().getBlockX() / 2,
                        y + clipboard.getDimensions().getBlockY() + 2, z + clipboard.getDimensions().getBlockZ() / 2);
                getLogger().warning("No supported spawn field in metadata for " + entry.id() + "; using schematic-centre fallback.");
            }
            createdWorld.save();
            saveLedger(entry, newFingerprint);
            if (quarantined) {
                try (var paths = Files.walk(quarantine.toPath())) {
                    for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
                } catch (Exception cleanupError) {
                    getLogger().warning("New map is imported and ledger committed, but old quarantine could not be cleaned: " + quarantine + " (" + cleanupError.getMessage() + ")");
                }
            }
            getLogger().info("Imported " + entry.id() + " into " + entry.world() + " (" + volume + " schematic volume blocks; SHA-256 ledger saved)");
            return true;
        } catch (Exception ex) {
            getLogger().severe("Import failed for " + entry.id() + ": " + ex.getMessage());
            sender.sendMessage("§cImport failed for " + entry.id() + ": " + ex.getMessage());
            // Roll back only the new folder created by this attempt, then restore the staged prior world.
            try {
                if (worldCreatedByThisImport) {
                    if (createdWorld != null) Bukkit.unloadWorld(createdWorld, false);
                    if (worldFolder.exists()) {
                        try (var paths = Files.walk(worldFolder.toPath())) {
                            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
                        }
                    }
                    getLogger().warning("Removed incomplete world created by failed import: " + entry.world());
                }
                if (quarantined && quarantine.exists() && !worldFolder.exists()) {
                    moveDirectory(quarantine.toPath(), worldFolder.toPath());
                    getLogger().warning("Restored previous world folder after failed replacement: " + entry.world());
                }
            } catch (Exception rollbackError) {
                getLogger().severe("Could not fully roll back failed import for " + entry.id() + ": " + rollbackError.getMessage()
                        + ". Inspect both " + worldFolder.getAbsolutePath() + " and " + quarantine.getAbsolutePath() + " before retrying.");
            }
            publishRuntimeRegistry();
            return false;
        }
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("nexus.maps.admin")) return List.of();
        if (args.length == 1) return List.of("status", "check", "verify", "backup", "restore", "import", "reload").stream()
                .filter(v -> v.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        if (args.length == 2 && (args[0].equalsIgnoreCase("import") || args[0].equalsIgnoreCase("check") || args[0].equalsIgnoreCase("verify") || args[0].equalsIgnoreCase("backup") || args[0].equalsIgnoreCase("restore"))) {
            Set<String> selectors = new java.util.TreeSet<>();
            selectors.add("all");
            for (MapEntry e : entries.values()) if (e.enabled()) {
                selectors.add(e.id());
                selectors.add(e.category().toLowerCase(Locale.ROOT));
            }
            return selectors.stream().filter(v -> v.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("restore")) {
            File dir = new File(getDataFolder(), "backups");
            String prefix = args[2].toLowerCase(Locale.ROOT);
            if (!dir.isDirectory()) return List.of();
            String id = args[1].toLowerCase(Locale.ROOT) + "-";
            File[] files = dir.listFiles((d, name) -> name.startsWith(id) && name.endsWith(".zip") && name.toLowerCase(Locale.ROOT).startsWith(prefix));
            if (files == null) return List.of();
            return java.util.Arrays.stream(files).map(File::getName).sorted().toList();
        }
        if (args.length >= 3 && args[0].equalsIgnoreCase("import")) {
            List<String> options = List.of("--dry-run", "--replace");
            return options.stream().filter(v -> v.startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))).toList();
        }
        return List.of();
    }

}
