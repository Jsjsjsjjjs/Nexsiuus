#!/usr/bin/env python3
"""Source-level guardrails for Paper arena world lifecycle managers."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

for module, plugin, prefix in (("bedwars", "Bedwars", "bw"), ("minigames", "Minigames", "mg")):
    base = ROOT / module / "src/main/java/dev/nexus" / module
    manager = (base / "ArenaWorldManager.java").read_text()
    source = (base / f"{plugin}.java").read_text()
    checks = {
        "persistent world provisioning integrated": "arenaWorldManager.loadOrCreate(templateWorldName, gameWorldName)" in source and "private ArenaWorldManager arenaWorldManager;" in source,
        "unique per-match world names": ('this.prefix = "nexus-" + prefix + "-"' in manager and f'new ArenaWorldManager(this, "{prefix}")' in source),
        "fresh instances reject stale folders": "refusing to reuse potentially dirty world" in manager,
        "world load uses Paper WorldCreator": "new WorldCreator(worldName).createWorld()" in manager,
        "unload refuses occupied worlds": "!world.getPlayers().isEmpty()" in manager,
        "unload restricted to managed prefix": "!world.getName().startsWith(prefix)" in manager,
        "filesystem provisioning is shared": "WorldTemplateCopier.copyIfMissing" in manager,
        "path traversal constrained": "destination.getParent().equals(root)" in manager,
    }
    failed = [name for name, ok in checks.items() if not ok]
    if failed:
        raise SystemExit(f"{module}: FAIL: {', '.join(failed)}")
    print(f"{module}: PASS ({len(checks)}/{len(checks)})")
print("Arena world manager audit: PASS")
