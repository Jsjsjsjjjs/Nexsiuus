#!/usr/bin/env python3
"""Regression checks for plugin entry routing in the single-Paper-server topology."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def source(path: str) -> str:
    return (ROOT / path).read_text(encoding="utf-8")


parkour = source("parkour/src/main/java/dev/nexus/parkour/Parkour.java")
lobby_config = source("lobby/src/main/resources/config.yml")
ffa = source("ffa/src/main/java/dev/nexus/ffa/Ffa.java")

assert 'if (!getConfig().getBoolean("single-server-mode", false))' in parkour
assert 'joinCourse(e.getPlayer());' in parkour
assert 'case "join", "start" -> joinCourse(p);' in parkour
assert 'case "leave", "exit" -> leaveCourse(p);' in parkour
assert 'public void onDisable()' in parkour and 'player.setCollidable(true)' in parkour
assert 'public void onWorldChange(PlayerChangedWorldEvent e)' in parkour
assert 'action: "command:parkour join"' in lobby_config
assert 'Never fall back to the first server world' in ffa
assert 'if (destination == null)' in ffa
assert 'No verified FFA map is currently available' in ffa

# The lobby owns global player entry; game plugins must not auto-enrol players
# when single-server-mode is enabled.
for rel in (
    "bedwars/src/main/java/dev/nexus/bedwars/Bedwars.java",
    "minigames/src/main/java/dev/nexus/minigames/Minigames.java",
    "practice/src/main/java/dev/nexus/practice/Practice.java",
    "ffa/src/main/java/dev/nexus/ffa/Ffa.java",
):
    text = source(rel)
    assert 'getConfig().getBoolean("single-server-mode", false)' in text, rel

# Only the lobby may publish global connection messages in single-server mode.
for rel in (
    "bedwars/src/main/java/dev/nexus/bedwars/Bedwars.java",
    "minigames/src/main/java/dev/nexus/minigames/Minigames.java",
    "practice/src/main/java/dev/nexus/practice/Practice.java",
    "ffa/src/main/java/dev/nexus/ffa/Ffa.java",
    "parkour/src/main/java/dev/nexus/parkour/Parkour.java",
):
    text = source(rel)
    if rel.endswith("Ffa.java") or rel.endswith("Parkour.java"):
        assert 'if (!getConfig().getBoolean("single-server-mode", false)) {' in text, rel
        assert 'e.joinMessage(null);' in text, rel
    else:
        assert 'if (!getConfig().getBoolean("single-server-mode", false)) e.joinMessage(null);' in text, rel
    assert 'if (!getConfig().getBoolean("single-server-mode", false)) e.quitMessage(null);' in text, rel

practice = source("practice/src/main/java/dev/nexus/practice/Practice.java")
assert "boolean hadPracticeState = queuedBy.containsKey(id) || requests.containsKey(id) || duels.containsKey(id);" in practice
assert "if (!hadPracticeState) return;" in practice
assert "if (!isEnabled()) return;" in practice and "Shutdown raced the callback" in practice

assert "boolean hadFfaState = isFfaWorld(p.getWorld()) || lastHit.containsKey(id) || streak.containsKey(id)" in ffa
assert "if (!hadFfaState) return;" in ffa

print("single-server plugin entry safety: PASS")
