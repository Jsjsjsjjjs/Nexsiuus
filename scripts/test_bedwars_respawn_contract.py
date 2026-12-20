from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
JAVAC, JAVA = shutil.which("javac"), shutil.which("java")
if not JAVAC or not JAVA:
    raise SystemExit("BedWars respawn contract test requires Java 21 JDK tools.")
source = ROOT / "bedwars/src/main/java/dev/nexus/bedwars/BedwarsMatchState.java"
harness = r'''
import dev.nexus.bedwars.BedwarsMatchState;
import java.util.UUID;
public class RespawnContractCheck {
  public static void main(String[] args) {
    var state = new BedwarsMatchState("respawn");
    state.addTeam("RED"); state.addTeam("BLUE");
    UUID red = UUID.randomUUID(), blue = UUID.randomUUID();
    state.assign(red, "RED"); state.assign(blue, "BLUE");
    if (!state.canRespawn(red)) throw new AssertionError("living player with bed must respawn");
    state.eliminate(red);
    if (state.canRespawn(red)) throw new AssertionError("eliminated player must not respawn");
    if (!state.destroyBed("BLUE") || state.canRespawn(blue)) throw new AssertionError("bedless living player must not respawn");
  }
}
'''
with tempfile.TemporaryDirectory(prefix="nexus-bw-respawn-") as tmp:
    tmp = Path(tmp); h = tmp / "RespawnContractCheck.java"; h.write_text(harness, encoding="utf-8")
    subprocess.run([JAVAC, "-d", str(tmp), str(source), str(h)], check=True)
    subprocess.run([JAVA, "-cp", str(tmp), "RespawnContractCheck"], check=True)
print("BedWars respawn eligibility contract: PASS")
