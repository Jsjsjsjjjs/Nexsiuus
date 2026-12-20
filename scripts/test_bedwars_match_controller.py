from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
JAVAC, JAVA = shutil.which("javac"), shutil.which("java")
if not JAVAC or not JAVA:
    raise SystemExit("BedWars controller test requires JDK 21+")

sources = [
    ROOT / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsMatchState.java",
    ROOT / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsMatchController.java",
]
harness = r'''
import dev.nexus.bedwars.BedwarsMatchController;
import java.util.List;
import java.util.UUID;
public class ControllerCheck {
 public static void main(String[] args) {
  var a = new BedwarsMatchController("arena_a", List.of("RED", "BLUE", "GREEN"));
  var b = new BedwarsMatchController("arena_b", List.of("RED", "BLUE", "GREEN"));
  UUID p1 = UUID.randomUUID(), p2 = UUID.randomUUID(), p3 = UUID.randomUUID();
  if (!a.join(p1) || !a.join(p2) || !a.join(p3)) throw new AssertionError("joins failed");
  if (!a.state().teamOf(p1).equals("blue") || !a.state().teamOf(p2).equals("green") || !a.state().teamOf(p3).equals("red"))
   throw new AssertionError("team balancing/tie-breaking failed");
  if (b.state().teamOf(p1) != null) throw new AssertionError("arena state leaked across controllers");
  var capped = new BedwarsMatchController("capped", List.of("RED", "BLUE"));
  if (!capped.join(UUID.randomUUID(), 1) || !capped.join(UUID.randomUUID(), 1)
      || capped.join(UUID.randomUUID(), 1)) throw new AssertionError("team capacity was not enforced");
  if (!a.start() || a.join(UUID.randomUUID())) throw new AssertionError("start/join lock failed");
  var block = new BedwarsMatchController.BlockPosition("nexus-bw-arena_a", 4, 70, -9);
  if (!a.trackPlacedBlock(block) || a.trackPlacedBlock(block) || !a.untrackPlacedBlock(block))
   throw new AssertionError("placed-block tracking is not idempotent");
  if (!a.trackPlacedBlock("nexus-bw-arena_a:1:70:1")
      || a.trackPlacedBlock("nexus-bw-arena_a:1:70:1")
      || !a.untrackPlacedBlock("nexus-bw-arena_a:1:70:1"))
   throw new AssertionError("runtime block-key tracking is not idempotent");
  if (!a.destroyBed("blue") || a.destroyBed("blue")) throw new AssertionError("bed destruction not idempotent");
  a.eliminate(p2);
  if (a.canRespawn(p2)) throw new AssertionError("eliminated player can respawn");
  a.resetForNextRound();
  if (a.state().running() || !a.placedBlocks().isEmpty() || a.state().teamOf(p1) != null)
   throw new AssertionError("round reset leaked transient state");
  if (b.state().running() || !b.placedBlocks().isEmpty()) throw new AssertionError("reset affected another arena");
 }
}
'''
with tempfile.TemporaryDirectory(prefix="nexus-bw-controller-") as d:
    d = Path(d)
    h = d / "ControllerCheck.java"
    h.write_text(harness, encoding="utf-8")
    subprocess.run([JAVAC, "-d", str(d), *map(str, sources), str(h)], check=True)
    subprocess.run([JAVA, "-cp", str(d), "ControllerCheck"], check=True)
print("BedWars independent match-controller lifecycle: PASS")
