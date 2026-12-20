#!/usr/bin/env python3
"""Ensure live BedWars team status is sourced from its match-owned controller."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ADAPTER = (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/Bedwars.java").read_text()

checks = {
    "Bukkit team wrapper contains no mutable alive roster": "final Set<UUID> alive" not in ADAPTER,
    "Bukkit team wrapper contains no mutable bed flag": "boolean bedAlive = true" not in ADAPTER,
    "Bukkit team wrapper contains no mutable active flag": "boolean active;" not in ADAPTER,
    "team snapshots resolve through match controller": "matchController.state().teams().get(team.name.toLowerCase" in ADAPTER,
    "bed status reads from controller snapshot": "return snapshot != null && snapshot.bedAlive();" in ADAPTER,
    "alive roster reads from controller snapshot": "return snapshot == null ? Set.of() : snapshot.alive();" in ADAPTER,
    "generator activity derives from controller membership": "if (!teamActive(t) || t.gen == null) continue;" in ADAPTER,
    "win check derives from controller alive state": "if (!teamAlive(t).isEmpty()) left.add(t);" in ADAPTER,
    "bed destruction updates controller before notifying alive members": "matchController.destroyBed(owner.name);" in ADAPTER and "for (UUID id : teamAlive(owner))" in ADAPTER,
    "round reset no longer manually clears duplicate team state": "team.alive.clear()" not in ADAPTER and "team.bedAlive = true" not in ADAPTER,
}
failed = [name for name, ok in checks.items() if not ok]
for name, ok in checks.items():
    print(f"{'PASS' if ok else 'FAIL'}: {name}")
print(f"{len(checks) - len(failed)}/{len(checks)} BedWars team authority checks passed")
if failed:
    raise SystemExit(1)
