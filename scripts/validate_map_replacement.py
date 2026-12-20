#!/usr/bin/env python3
"""Static safety gate for the opt-in NEXUS map replacement workflow.

This checks source-level guardrails only; it is not a live Paper/WorldEdit test.
"""
from pathlib import Path
import sys

root = Path(__file__).resolve().parents[1]
source = (root / 'map-importer/src/main/java/dev/nexus/maps/NexusMapImporter.java').read_text(encoding='utf-8')
method_start = source.index('private boolean importOne(')
method_end = source.index('    @Override public List<String> onTabComplete', method_start)
import_method = source[method_start:method_end]
checks = {
    'replacement is explicit opt-in': 'args[i].equalsIgnoreCase("--replace")' in source,
    'loaded worlds with players are refused': 'existing != null && !existing.getPlayers().isEmpty()' in source,
    'existing world backup happens before unload': import_method.index('backupWorld(entry);') < import_method.index('Bukkit.unloadWorld(existing, true)'),
    'old world is staged outside destination': '".nexus-replaced-" + entry.id()' in import_method and 'moveDirectory(worldFolder.toPath(), quarantine.toPath())' in import_method,
    'replacement requires a valid existing world': 'new File(worldFolder, "level.dat").isFile()' in source,
    'failed import attempts to restore old folder': 'moveDirectory(quarantine.toPath(), worldFolder.toPath())' in import_method,
    'import ledger is committed only after new world save': import_method.index('createdWorld.save();') < import_method.index('saveLedger(entry, newFingerprint);'),
    'unchanged imports remain idempotent': 'already imported; schematic and metadata hashes are unchanged.' in source,
    'restore remains path-traversal protected': 'output.startsWith(staging.toPath())' in source,
    'directory staging has atomic and safe fallback moves': 'AtomicMoveNotSupportedException' in source and 'private void moveDirectory(Path source, Path target)' in source,
}
for name, passed in checks.items():
    print(f'{"PASS" if passed else "FAIL"}: {name}')
print(f'\nMap replacement source safety: {sum(checks.values())}/{len(checks)} passed.')
sys.exit(0 if all(checks.values()) else 1)
