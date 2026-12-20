from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

bedwars = (ROOT / "bedwars/src/main/java/dev/nexus/bedwars/Bedwars.java").read_text(encoding="utf-8")
minigames = (ROOT / "minigames/src/main/java/dev/nexus/minigames/Minigames.java").read_text(encoding="utf-8")

for label, source in (("BedWars", bedwars), ("Minigames", minigames)):
    if "private boolean ownsMatchPlayer(UUID playerId)" not in source:
        raise AssertionError(f"{label} has no session-owned player resolver")
    if "matchSessionRegistry.forPlayer(playerId)" not in source:
        raise AssertionError(f"{label} does not resolve participant ownership through the registry")
    if "private boolean ownsMatchWorld(World candidate)" not in source:
        raise AssertionError(f"{label} has no session-owned world resolver")
    if "matchSessionRegistry.forWorld(candidate.getName())" not in source:
        raise AssertionError(f"{label} does not resolve world ownership through the registry")

# A regression guard for a server-wide inventory cancellation bug: BedWars must
# not cancel unrelated players' inventory clicks when its own match is waiting.
click_handler = bedwars.split("public void onClick(InventoryClickEvent e)", 1)[1].split("// ---------- scoreboard ----------", 1)[0]
if "ownsMatchPlayer(p.getUniqueId()) && state != State.PLAYING" not in click_handler:
    raise AssertionError("BedWars inventory cancellation is not scoped to its registered match participants")

# Gameplay event handlers must be constrained by registry ownership.
for snippet in (
    "ownsMatchWorld(e.getBlock().getWorld())",
    "ownsMatchWorld(p.getWorld())",
    "ownsMatchPlayer(p.getUniqueId())",
):
    if snippet not in bedwars:
        raise AssertionError(f"BedWars event routing missing {snippet}")
for snippet in (
    "ownsMatchWorld(e.getBlock().getWorld())",
    "ownsMatchWorld(p.getWorld())",
    "ownsMatchPlayer(p.getUniqueId())",
):
    if snippet not in minigames:
        raise AssertionError(f"Minigames event routing missing {snippet}")

print("Session event ownership audit: PASS (world/player ownership and inventory isolation)")
