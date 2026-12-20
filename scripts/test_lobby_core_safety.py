#!/usr/bin/env python3
"""Source-level regression checks for LobbyCore world/spawn safety."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
source = (ROOT / "lobby/src/main/java/dev/nexus/lobby/LobbyCore.java").read_text(encoding="utf-8")
assert 'getConfigurationSection("spawn")' in source
assert 'Bukkit.getWorlds().stream().findFirst().orElse(null)' in source
assert 'if (world == null)' in source
assert 'return null;' in source
assert 'Location lobbySpawn = spawn();' in source
assert 'configuredSpawn != null && p.getWorld().equals(configuredSpawn.getWorld())' in source
print("lobby core spawn safety: PASS")
