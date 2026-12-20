package dev.nexus.minigames;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.FileVisitResult;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Locale;
import java.util.regex.Pattern;

/** Runtime world lifecycle for isolated arena instances on this single Paper server. */
public final class ArenaWorldManager {
    private static final Pattern WORLD_TOKEN = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final Pattern MATCH_TOKEN = Pattern.compile("[A-Za-z0-9_-]{1,48}");
    private final JavaPlugin plugin;
    private final String prefix;

    public ArenaWorldManager(JavaPlugin plugin, String prefix) {
        if (plugin == null || prefix == null || !prefix.matches("[a-z]{2,8}"))
            throw new IllegalArgumentException("plugin and a short lowercase world prefix are required");
        this.plugin = plugin;
        this.prefix = "nexus-" + prefix + "-";
    }

    /** Loads the configured persistent world, creating it from the template only when absent. */
    public World loadOrCreate(String templateName, String worldName) throws IOException {
        validateWorldName(templateName);
        validateWorldName(worldName);
        if (templateName.equalsIgnoreCase(worldName))
            throw new IllegalArgumentException("template and destination worlds must differ");
        Path root = Bukkit.getWorldContainer().toPath().toAbsolutePath().normalize();
        Path destination = root.resolve(worldName).normalize();
        if (!destination.getParent().equals(root)) throw new IllegalArgumentException("invalid world destination");
        if (Files.isSymbolicLink(destination) || (Files.exists(destination) && !Files.isRegularFile(destination.resolve("level.dat"))))
            throw new IOException("existing world folder has no level.dat: " + worldName);
        if (!Files.exists(destination) && !WorldTemplateCopier.copyIfMissing(root, templateName, worldName))
            throw new IOException("world destination appeared during provisioning: " + worldName);
        World world = Bukkit.getWorld(worldName);
        if (world == null) world = new WorldCreator(worldName).createWorld();
        if (world == null) throw new IOException("Paper could not load world: " + worldName);
        return world;
    }

    /** Creates a fresh, uniquely named arena world for a match; never reuses stale folders. */
    public World createInstance(String templateName, String matchId) throws IOException {
        validateWorldName(templateName);
        if (matchId == null || !MATCH_TOKEN.matcher(matchId).matches())
            throw new IllegalArgumentException("invalid match identifier");
        String worldName = prefix + matchId.toLowerCase(Locale.ROOT);
        if (worldName.length() > 64) throw new IllegalArgumentException("generated world name is too long");
        Path root = Bukkit.getWorldContainer().toPath().toAbsolutePath().normalize();
        if (Files.exists(root.resolve(worldName)))
            throw new IOException("arena instance already exists; refusing to reuse potentially dirty world: " + worldName);
        if (!WorldTemplateCopier.copyIfMissing(root, templateName, worldName))
            throw new IOException("arena destination appeared during provisioning: " + worldName);
        World world = Bukkit.getWorld(worldName);
        if (world == null) world = new WorldCreator(worldName).createWorld();
        if (world == null) {
            try { deleteInstanceFolder(worldName); }
            catch (IOException cleanup) { plugin.getLogger().severe("Could not clean failed arena provision " + worldName + ": " + cleanup.getMessage()); }
            throw new IOException("Paper could not load arena instance: " + worldName);
        }
        plugin.getLogger().info("Provisioned isolated arena world '" + worldName + "'.");
        return world;
    }

    /** Deletes an unloaded NEXUS arena folder so its match ID can be safely recycled. */
    public boolean deleteInstance(String worldName) throws IOException {
        if (worldName == null || !worldName.matches("nexus-" + prefix.substring("nexus-".length()) + "[A-Za-z0-9_-]{1,48}")) return false;
        if (Bukkit.getWorld(worldName) != null) return false;
        Path root = Bukkit.getWorldContainer().toPath().toAbsolutePath().normalize();
        Path folder = root.resolve(worldName).normalize();
        if (!root.equals(folder.getParent()) || Files.isSymbolicLink(folder)) return false;
        if (!Files.exists(folder)) return true;
        if (!Files.isRegularFile(folder.resolve("level.dat")) || Files.isSymbolicLink(folder.resolve("level.dat"))) return false;
        Files.walkFileTree(folder, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (Files.isSymbolicLink(file)) throw new IOException("symbolic link found in arena folder");
                Files.delete(file); return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                if (error != null) throw error;
                Files.delete(dir); return FileVisitResult.CONTINUE;
            }
        });
        return !Files.exists(folder);
    }

    private void deleteInstanceFolder(String worldName) throws IOException {
        deleteInstance(worldName);
    }

    /** Unloads only a NEXUS-managed arena world, and only when it has no players. */
    public boolean unloadInstance(World world) {
        if (world == null || !world.getName().startsWith(prefix)) return false;
        if (!world.getPlayers().isEmpty()) return false;
        return Bukkit.unloadWorld(world, false);
    }

    private static void validateWorldName(String value) {
        if (value == null || !WORLD_TOKEN.matcher(value).matches())
            throw new IllegalArgumentException("invalid world name");
    }
}
