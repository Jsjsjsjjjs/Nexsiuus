from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
JAVAC = shutil.which("javac")
JAVA = shutil.which("java")
if not JAVAC or not JAVA:
    raise SystemExit("BedWars session-state test requires a JDK (javac/java).")

source = ROOT / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsMatchState.java"
registry = ROOT / "bedwars/src/main/java/dev/nexus/bedwars/MatchSessionRegistry.java"
controller = ROOT / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsMatchController.java"
runtime = ROOT / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsArenaRuntime.java"
harness = r'''
import dev.nexus.bedwars.BedwarsMatchState;
import dev.nexus.bedwars.MatchSessionRegistry;
import java.util.UUID;
public class SessionStateCheck {
 public static void main(String[] args) {
  var state = new BedwarsMatchState("one");
  state.addTeam("RED"); state.addTeam("BLUE");
  UUID red = UUID.randomUUID(), blue = UUID.randomUUID();
  if (!state.assign(red, "RED") || !state.assign(blue, "BLUE")) throw new AssertionError("assignment failed");
  if (!state.canRespawn(red)) throw new AssertionError("bed-alive player should respawn");
  if (!state.destroyBed("RED") || state.destroyBed("RED")) throw new AssertionError("bed destruction must be one-shot");
  if (state.canRespawn(red)) throw new AssertionError("bedless player must not respawn");
  if (!state.eliminate(red) || !state.teamEliminated("RED")) throw new AssertionError("final elimination failed");
  if (state.canRespawn(red)) throw new AssertionError("finally eliminated player must not respawn even if bed-state changes later");
  if (!state.winnerTeam().orElseThrow().equals("blue") || !state.isFinished() || state.survivingTeamCount() != 1) throw new AssertionError("winner detection failed");
  var draw = new BedwarsMatchState("draw");
  draw.addTeam("RED"); draw.addTeam("BLUE");
  UUID red2 = UUID.randomUUID(), blue2 = UUID.randomUUID();
  draw.assign(red2, "RED"); draw.assign(blue2, "BLUE");
  draw.eliminate(red2); draw.eliminate(blue2);
  if (draw.isFinished() || draw.survivingTeamCount() != 0 || draw.winnerTeam().isPresent()) throw new AssertionError("zero-survivor match must not report a winner");
  if (!state.removePlayer(red) || state.teamOf(red) != null) throw new AssertionError("disconnected player remained in match roster");
  if (state.removePlayer(red)) throw new AssertionError("duplicate player removal must be harmless");
  var registry = new MatchSessionRegistry();
  var session = registry.create("one", "world_one", 1);
  registry.attachMatchState("one", state);
  if (!registry.join("one", blue) || registry.join("one", red)) throw new AssertionError("capacity/unique membership failed");
  if (!session.contains(blue) || session.playerCount() != 1) throw new AssertionError("session membership snapshot mismatch");
  if (registry.join("one", UUID.randomUUID())) throw new AssertionError("capacity exceeded");
  if (!registry.start("one", 1) || !registry.markPlaying("one")) throw new AssertionError("start transition failed");
  if (!registry.beginEnding("one")) throw new AssertionError("ending transition failed");
  if (!registry.leave(blue) || session.contains(blue)) throw new AssertionError("registry leave failed");
  registry.assertConsistent();
  registry.close("one"); registry.assertConsistent();
  if (registry.get("one").isPresent() || registry.forPlayer(blue).isPresent()) throw new AssertionError("close leaked indexes");
 }
}
'''
with tempfile.TemporaryDirectory(prefix="nexus-bedwars-test-") as tmp:
    tmp = Path(tmp)
    h = tmp / "SessionStateCheck.java"
    h.write_text(harness, encoding="utf-8")
    # The pure-Java state harness stubs the Paper-facing resource adapter.
    stub_dir = tmp / "dev/nexus/bedwars"
    stub_dir.mkdir(parents=True)
    stub = stub_dir / "BedwarsArenaResources.java"
    stub.write_text("package dev.nexus.bedwars; public final class BedwarsArenaResources { public String sessionId(){return \"one\";} public String worldName(){return \"world_one\";} public void close(){} }")
    subprocess.run([JAVAC, "-d", str(tmp), str(stub), str(source), str(controller), str(runtime), str(registry), str(h)], check=True)
    subprocess.run([JAVA, "-cp", str(tmp), "SessionStateCheck"], check=True)
print("BedWars per-session state and registry lifecycle: PASS")
