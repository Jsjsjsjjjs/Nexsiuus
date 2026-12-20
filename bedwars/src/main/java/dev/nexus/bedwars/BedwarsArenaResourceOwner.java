package dev.nexus.bedwars;

/** Minimal lifecycle contract kept free of Bukkit types for deterministic state tests. */
@FunctionalInterface
interface BedwarsArenaResourceOwner {
    void close();
}
