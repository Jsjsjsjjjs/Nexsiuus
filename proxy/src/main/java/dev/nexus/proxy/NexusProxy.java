package dev.nexus.proxy;

import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.plugin.Command;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.config.Configuration;
import net.md_5.bungee.config.ConfigurationProvider;
import net.md_5.bungee.config.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Proxy-side navigation and lightweight least-populated backend selection. */
public final class NexusProxy extends Plugin {
    private Configuration config;
    /** Short-lived connection reservations prevent simultaneous /play requests overfilling one backend. */
    private final Map<String, AtomicInteger> reservations = new ConcurrentHashMap<>();
    private final Object allocationLock = new Object();

    @Override
    public void onEnable() {
        try {
            if (!getDataFolder().exists()) Files.createDirectories(getDataFolder().toPath());
            File file = new File(getDataFolder(), "config.yml");
            if (!file.exists()) {
                try (var in = getResourceAsStream("config.yml")) {
                    if (in == null) throw new IOException("Bundled config.yml is missing");
                    Files.copy(in, file.toPath());
                }
            }
            config = ConfigurationProvider.getProvider(YamlConfiguration.class).load(file);
        } catch (IOException ex) {
            getLogger().severe("Could not load config.yml: " + ex.getMessage());
            return;
        }

        var manager = ProxyServer.getInstance().getPluginManager();
        manager.registerCommand(this, new HubCommand());
        manager.registerCommand(this, new ServerCommand());
        manager.registerCommand(this, new ServersCommand());
        manager.registerCommand(this, new PlayCommand());
        manager.registerCommand(this, new NetworkCommand());
        getLogger().info("NEXUS proxy routing enabled (backend pools: " + configuredPools().size() + ").");
    }

    private String prefix() {
        return ChatColor.translateAlternateColorCodes('&', config.getString("messages.prefix", "&8[&bNEXUS&8] "));
    }

    private void send(ProxiedPlayer player, String message) {
        player.sendMessage(new TextComponent(prefix() + ChatColor.translateAlternateColorCodes('&', message)));
    }

    private boolean isConfigured(String name) {
        return config.getSection("servers") != null
                && config.getSection("servers").getKeys().stream().anyMatch(key -> key.equalsIgnoreCase(name));
    }

    private ServerInfo server(String name) {
        if (!isConfigured(name)) return null;
        return ProxyServer.getInstance().getServerInfo(name);
    }

    private boolean connect(ProxiedPlayer player, String name) {
        ServerInfo target = server(name);
        if (target == null) {
            send(player, "&cThat server is not configured or registered with the proxy.");
            return false;
        }
        if (player.getServer() != null && player.getServer().getInfo().getName().equalsIgnoreCase(name)) {
            send(player, "&eYou're already connected there.");
            return false;
        }
        player.connect(target, (success, error) -> {
            if (!success) send(player, "&cCould not connect to " + name + ". It may be offline or full.");
        });
        return true;
    }

    private List<String> configuredPools() {
        List<String> pools = new ArrayList<>();
        if (config.getSection("pools") != null) pools.addAll(config.getSection("pools").getKeys());
        return pools;
    }

    private int reserved(String serverName) {
        AtomicInteger count = reservations.get(serverName.toLowerCase(Locale.ROOT));
        return count == null ? 0 : Math.max(0, count.get());
    }

    private List<ServerInfo> candidates(String pool) {
        List<String> names = config.getStringList("pools." + pool + ".servers");
        List<ServerInfo> result = new ArrayList<>();
        for (String name : names) {
            ServerInfo info = server(name);
            if (info == null) continue;
            int max = config.getInt("servers." + name + ".max-players", 0);
            int effective = info.getPlayers().size() + reserved(name);
            if (max > 0 && effective >= max) continue;
            result.add(info);
        }
        result.sort(Comparator.comparingInt(info -> info.getPlayers().size() + reserved(info.getName())));
        return result;
    }

    /** Atomically selects and reserves capacity before starting the proxy connection. */
    private ServerInfo reserveBackend(String pool) {
        synchronized (allocationLock) {
            for (ServerInfo info : candidates(pool)) {
                String key = info.getName().toLowerCase(Locale.ROOT);
                int max = config.getInt("servers." + info.getName() + ".max-players", 0);
                int effective = info.getPlayers().size() + reserved(info.getName());
                if (max > 0 && effective >= max) continue;
                reservations.computeIfAbsent(key, ignored -> new AtomicInteger()).incrementAndGet();
                return info;
            }
        }
        return null;
    }

    private void releaseReservation(String serverName) {
        String key = serverName.toLowerCase(Locale.ROOT);
        AtomicInteger count = reservations.get(key);
        if (count != null && count.decrementAndGet() <= 0) reservations.remove(key, count);
    }

    private final class HubCommand extends Command {
        HubCommand() { super("hub", null, "lobby"); }
        @Override public void execute(net.md_5.bungee.api.CommandSender sender, String[] args) {
            if (!(sender instanceof ProxiedPlayer player)) { sender.sendMessage(new TextComponent("Players only.")); return; }
            connect(player, config.getString("lobby", "lobby"));
        }
    }

    private final class ServerCommand extends Command {
        ServerCommand() { super("server", null); }
        @Override public void execute(net.md_5.bungee.api.CommandSender sender, String[] args) {
            if (!(sender instanceof ProxiedPlayer player)) { sender.sendMessage(new TextComponent("Players only.")); return; }
            if (args.length != 1) { send(player, "&7Usage: &b/server <name>"); return; }
            connect(player, args[0].toLowerCase(Locale.ROOT));
        }
    }

    /** /play <pool> chooses the currently least-populated eligible backend. */
    private final class PlayCommand extends Command {
        PlayCommand() { super("play", null, "join"); }
        @Override public void execute(net.md_5.bungee.api.CommandSender sender, String[] args) {
            if (!(sender instanceof ProxiedPlayer player)) { sender.sendMessage(new TextComponent("Players only.")); return; }
            if (args.length != 1) {
                send(player, "&7Usage: &b/play <" + String.join("|", configuredPools()) + ">");
                return;
            }
            String pool = args[0].toLowerCase(Locale.ROOT);
            if (!configuredPools().stream().anyMatch(pool::equalsIgnoreCase)) {
                send(player, "&cUnknown game pool. Use &b/play &cto see available pools.");
                return;
            }
            ServerInfo target = reserveBackend(pool);
            if (target == null) {
                send(player, "&cNo available " + pool + " servers right now. Please try again shortly.");
                return;
            }
            // Bungee invokes the callback when the connection attempt has completed.
            // Release the temporary reservation on either success or failure; the live
            // player count then becomes the source of truth for subsequent allocations.
            player.connect(target, (success, error) -> {
                releaseReservation(target.getName());
                if (!success) send(player, "&cCould not connect to " + target.getName() + ". It may be offline or full.");
            });
        }
    }

    private final class ServersCommand extends Command {
        ServersCommand() { super("servers", null); }
        @Override public void execute(net.md_5.bungee.api.CommandSender sender, String[] args) {
            Collection<String> names = config.getSection("servers") == null
                    ? List.of() : config.getSection("servers").getKeys();
            if (names.isEmpty()) { sender.sendMessage(new TextComponent(prefix() + "No servers configured.")); return; }
            List<String> lines = new ArrayList<>();
            for (String name : names) {
                ServerInfo info = ProxyServer.getInstance().getServerInfo(name);
                String color = info == null ? ChatColor.RED.toString() : ChatColor.GREEN.toString();
                int online = info == null ? 0 : info.getPlayers().size();
                lines.add(color + config.getString("servers." + name + ".display", name)
                        + ChatColor.GRAY + " (" + online + "/"
                        + config.getInt("servers." + name + ".max-players", 0) + ")");
            }
            sender.sendMessage(new TextComponent(prefix() + String.join(ChatColor.DARK_GRAY + " • ", lines)));
        }
    }

    private final class NetworkCommand extends Command {
        NetworkCommand() { super("network", null, "nexusstatus"); }
        @Override public void execute(net.md_5.bungee.api.CommandSender sender, String[] args) {
            int online = ProxyServer.getInstance().getPlayers().size();
            sendStatus(sender, "&7Players online: &b" + online);
            for (String pool : configuredPools()) {
                List<ServerInfo> available = candidates(pool);
                int total = config.getStringList("pools." + pool + ".servers").size();
                sendStatus(sender, "&7" + pool + ": &b" + available.size() + "&7/" + total + " backends available");
            }
        }
        private void sendStatus(net.md_5.bungee.api.CommandSender sender, String message) {
            sender.sendMessage(new TextComponent(prefix() + ChatColor.translateAlternateColorCodes('&', message)));
        }
    }
}
