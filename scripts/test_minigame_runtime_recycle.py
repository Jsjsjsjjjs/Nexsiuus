from pathlib import Path

root = Path(__file__).resolve().parents[1]
runtime = (root / "minigames/src/main/java/dev/nexus/minigames/MinigameArenaRuntime.java").read_text()
plugin = (root / "minigames/src/main/java/dev/nexus/minigames/Minigames.java").read_text()

checks = {
    "runtime has terminal closed state": "private boolean closed;" in runtime and "public boolean isClosed()" in runtime,
    "closed runtime rejects board capture": 'if (closed) throw new IllegalStateException("arena runtime is closed")' in runtime,
    "late task registration is cancelled": "if (closed) { task.cancel(); return; }" in runtime,
    "cleanup is idempotent": "if (closed) return;\n        closed = true;" in runtime,
    "end callback captures owning runtime": "final MinigameArenaRuntime endingRuntime = arenaRuntime;" in plugin,
    "old runtime is closed before replacement": "endingRuntime.cleanup();\n            arenaRuntime = new MinigameArenaRuntime(endingSession);" in plugin,
    "fresh runtime restores configured waiting spawn": 'Location configuredWaiting = loc(getConfig().getString("waiting-spawn"));' in plugin,
    "fresh runtime restarts board refresh": "arenaRuntime.track(new BukkitRunnable() {\n                @Override public void run() { refreshBoards(); }" in plugin,
    "floor callbacks reject stale runtime": "arenaRuntime != scheduledRuntime" in plugin,
}
for name, ok in checks.items():
    print(("PASS" if ok else "FAIL") + " " + name)
assert all(checks.values()), "Minigame runtime recycle contract failed"
print(f"Minigame runtime recycle contract: PASS ({len(checks)}/{len(checks)})")
