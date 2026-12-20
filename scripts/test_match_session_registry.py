#!/usr/bin/env python3
"""Compile and exercise the dependency-free BedWars/Minigames session registries."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
MODULES = {
    "bedwars": "dev.nexus.bedwars",
    "minigames": "dev.nexus.minigames",
}
HARNESS = r'''package PACKAGE_NAME;
import java.util.UUID;
public final class RegistryHarness {
  private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
  public static void main(String[] args) {
    MatchSessionRegistry registry = new MatchSessionRegistry();
    UUID a = UUID.randomUUID(), b = UUID.randomUUID();
    var one = registry.create("match_one", "bw_world_one", 1);
    var two = registry.create("match_two", "bw_world_two", 2);
    check(registry.join(one.id(), a), "first join");
    check(!registry.join(one.id(), b), "capacity enforcement");
    check(registry.join(two.id(), b), "second isolated session join");
    check(registry.forPlayer(a).orElseThrow() == one, "player-to-session index A");
    check(registry.forPlayer(b).orElseThrow() == two, "player-to-session index B");
    check(registry.forWorld("BW_WORLD_ONE").orElseThrow() == one, "case-insensitive world routing");
    check(registry.forWorld("missing_world").isEmpty(), "unknown world has no session");
    check(one.playerCount() == 1 && two.playerCount() == 1, "session isolation");
    registry.assertConsistent();
    STATE_SETUP
    try { registry.create("match_three", "BW_WORLD_ONE", 2); throw new AssertionError("duplicate world accepted"); }
    catch (IllegalArgumentException expected) { }
    try { registry.create("MATCH_ONE", "bw_world_three", 2); throw new AssertionError("case-variant duplicate id accepted"); }
    catch (IllegalArgumentException expected) { }
    check(registry.get("MATCH_ONE").orElseThrow() == one, "case-insensitive session lookup");
    check(registry.forWorld(" Bw_World_One ").orElseThrow() == one, "trimmed world lookup");
    one.transition(MatchSessionRegistry.State.STARTING);
    one.transition(MatchSessionRegistry.State.PLAYING);
    try { one.transition(MatchSessionRegistry.State.WAITING); throw new AssertionError("invalid transition accepted"); }
    catch (IllegalStateException expected) { }
    check(!registry.leave("match_two", a), "cross-session leave rejected");
    check(registry.forPlayer(a).orElseThrow() == one, "rejected cross-session leave preserves owner");
    check(registry.leave("match_one", a), "session-scoped leave");
    check(registry.forPlayer(a).isEmpty(), "leave clears player index");
    registry.close("match_two");
    check(two.matchState().orElseThrow().running() == false, "close stops owned gameplay state");
    check(registry.forPlayer(b).isEmpty(), "close clears player index");
    check(registry.get("MATCH_TWO").isEmpty(), "close removes session case-insensitively");
    check(registry.forWorld("bw_world_two").isEmpty(), "closed world no longer resolves");
    if (registry.get("match_one").isPresent()) registry.close("match_one");
    check(one.matchState().orElseThrow().running() == false, "close stops match-one gameplay state");
    check(registry.get("match_one").isEmpty(), "playing session closes through ENDING");
    check(registry.forPlayer(a).isEmpty(), "playing-session close clears player index");
    var three = registry.create("match_three", "bw_world_three", 2);
    UUID c = UUID.randomUUID(), d = UUID.randomUUID();
    check(registry.joinAvailable(c).orElseThrow() == three, "joinAvailable selects waiting session");
    check(registry.join("match_three", d), "second player joins selected session");
    check(!registry.start("match_three", 3), "minimum player gate enforced");
    check(registry.start("match_three", 2), "session starts at minimum player count");
    check(!registry.join("match_three", UUID.randomUUID()), "starting session rejects late join");
    check(registry.cancelStart("match_three"), "starting session can cancel back to waiting");
    check(registry.cancelStart("match_three") == false, "only starting sessions can cancel");
    check(registry.join("match_three", UUID.randomUUID()) == false, "capacity remains enforced after cancellation");
    check(registry.start("match_three", 2), "cancelled session can start again");
    check(registry.markPlaying("match_three"), "starting session becomes playing");
    check(registry.beginEnding("match_three"), "playing session enters ending");
    registry.close("match_three");
    check(registry.get("match_three").isEmpty(), "ending session closes");
    check(registry.forPlayer(c).isEmpty() && registry.forPlayer(d).isEmpty(), "close clears all participant indexes");
    registry.assertConsistent();
    var four = registry.create("match_four", "bw_world_four", 4);
    UUID e = UUID.randomUUID();
    check(registry.join(four.id(), e), "join before shutdown");
    STATE_SETUP_EXTRA
    registry.assertConsistent();
    registry.closeAll();
    check(stateFour.running() == false, "closeAll stops attached gameplay state");
    check(registry.sessions().isEmpty(), "closeAll removes every session");
    check(registry.forPlayer(e).isEmpty(), "closeAll clears player index");
    check(registry.forWorld("bw_world_four").isEmpty(), "closeAll clears world index");
    registry.assertConsistent();
    System.out.println("PASS session registry");
  }
}
'''

def main():
    for module, package in MODULES.items():
        source = ROOT / module / "src/main/java" / Path(*package.split(".")) / "MatchSessionRegistry.java"
        with tempfile.TemporaryDirectory(prefix="nexus-session-test-") as tmp:
            tmp = Path(tmp)
            harness = tmp / "RegistryHarness.java"
            if module == "bedwars":
                setup = """BedwarsMatchState stateOne = new BedwarsMatchState(\"match_one\"), stateTwo = new BedwarsMatchState(\"match_two\");
    stateOne.addTeam(\"red\"); stateTwo.addTeam(\"blue\");
    registry.attachMatchState(\"match_one\", stateOne); registry.attachMatchState(\"match_two\", stateTwo);
    check(one.matchState().orElseThrow() == stateOne && two.matchState().orElseThrow() == stateTwo, \"BedWars state ownership\");
    stateOne.start(); stateTwo.start();"""
                state_source = ROOT / module / "src/main/java" / Path(*package.split(".")) / "BedwarsMatchState.java"
            else:
                setup = """MinigameMatchState stateOne = new MinigameMatchState(\"match_one\", MinigameMatchState.Mode.SPLEEF), stateTwo = new MinigameMatchState(\"match_two\", MinigameMatchState.Mode.TNT_RUN);
    registry.attachMatchState(\"match_one\", stateOne); registry.attachMatchState(\"match_two\", stateTwo);
    check(one.matchState().orElseThrow() == stateOne && two.matchState().orElseThrow() == stateTwo, \"Minigames state ownership\");
    stateOne.join(a); stateOne.join(b); stateOne.start(); stateTwo.join(a); stateTwo.join(b); stateTwo.start();"""
                state_source = ROOT / module / "src/main/java" / Path(*package.split(".")) / "MinigameMatchState.java"
            if module == "bedwars":
                extra = "BedwarsMatchState stateFour = new BedwarsMatchState(\"match_four\"); stateFour.addTeam(\"red\"); registry.attachMatchState(\"match_four\", stateFour); stateFour.start();"
            else:
                extra = "MinigameMatchState stateFour = new MinigameMatchState(\"match_four\", MinigameMatchState.Mode.SPLEEF); stateFour.join(e); stateFour.join(UUID.randomUUID()); stateFour.start(); registry.attachMatchState(\"match_four\", stateFour);"
            harness.write_text(HARNESS.replace("PACKAGE_NAME", package).replace("STATE_SETUP_EXTRA", extra).replace("STATE_SETUP", setup))
            classes = tmp / "classes"
            classes.mkdir()
            compile_sources = [str(source), str(state_source), str(harness)]
            if module == "bedwars":
                compile_sources.append(str(ROOT / module / "src/main/java" / Path(*package.split(".")) / "BedwarsMatchController.java"))
                compile_sources.append(str(ROOT / module / "src/main/java" / Path(*package.split(".")) / "BedwarsArenaRuntime.java"))
                stub_dir = tmp / "dev/nexus/bedwars"
                stub_dir.mkdir(parents=True)
                stub = stub_dir / "BedwarsArenaResources.java"
                stub.write_text("package dev.nexus.bedwars; public final class BedwarsArenaResources { public String sessionId(){return \"match_one\";} public String worldName(){return \"world_one\";} public void close(){} }")
                compile_sources.append(str(stub))
            subprocess.run(["javac", "-d", str(classes), *compile_sources], check=True)
            subprocess.run(["java", "-cp", str(classes), f"{package}.RegistryHarness"], check=True)
    print("2/2 registry harnesses passed")

if __name__ == "__main__":
    main()
