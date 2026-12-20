#!/usr/bin/env python3
"""Compile and exercise safe first-time arena world provisioning for both plugins."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
MODULES = {
    "bedwars": "dev.nexus.bedwars",
    "minigames": "dev.nexus.minigames",
}
HARNESS = r'''package PACKAGE_NAME;
import java.nio.file.*;
import java.io.IOException;
public final class WorldCopyHarness {
  private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
  public static void main(String[] args) throws Exception {
    Path root = Files.createTempDirectory("nexus-world-copy-");
    Path template = Files.createDirectory(root.resolve("template"));
    Files.writeString(template.resolve("level.dat"), "level-data");
    Files.writeString(template.resolve("region.mca"), "region-data");
    Files.writeString(template.resolve("uid.dat"), "do-not-copy");
    Files.writeString(template.resolve("session.lock"), "do-not-copy");
    Files.createDirectories(template.resolve("region"));
    Files.writeString(template.resolve("region/chunk.dat"), "chunk-data");
    check(WorldTemplateCopier.copyIfMissing(root, "template", "arena_one"), "first copy must create world");
    Path arena = root.resolve("arena_one");
    check(Files.readString(arena.resolve("level.dat")).equals("level-data"), "level.dat copied");
    check(Files.readString(arena.resolve("region/chunk.dat")).equals("chunk-data"), "nested file copied");
    check(!Files.exists(arena.resolve("uid.dat")) && !Files.exists(arena.resolve("session.lock")), "runtime identity files excluded");
    Files.writeString(arena.resolve("operator.keep"), "preserve");
    check(!WorldTemplateCopier.copyIfMissing(root, "template", "arena_one"), "existing destination must be preserved");
    check(Files.readString(arena.resolve("operator.keep")).equals("preserve"), "existing destination not overwritten");
    try { WorldTemplateCopier.copyIfMissing(root, "../template", "bad"); throw new AssertionError("path traversal accepted"); }
    catch (IllegalArgumentException expected) { }
    try { WorldTemplateCopier.copyIfMissing(root, "template", "template"); throw new AssertionError("same template/destination accepted"); }
    catch (IllegalArgumentException expected) { }
    Path broken = Files.createDirectory(root.resolve("broken"));
    try { WorldTemplateCopier.copyIfMissing(root, "broken", "arena_broken"); throw new AssertionError("missing level.dat accepted"); }
    catch (IOException expected) { }
    check(!Files.exists(root.resolve("arena_broken")), "failed copy leaves no destination");
    try (var children = Files.list(root)) {
      check(children.noneMatch(p -> p.getFileName().toString().startsWith(".nexus-arena_broken-")), "failed copy staging cleaned");
    }
    System.out.println("PASS safe world template copier");
  }
}'''

def main():
    for module, package in MODULES.items():
        source = ROOT / module / "src/main/java" / Path(*package.split(".")) / "WorldTemplateCopier.java"
        with tempfile.TemporaryDirectory(prefix="nexus-world-copy-test-") as tmp:
            tmp = Path(tmp)
            harness = tmp / "WorldCopyHarness.java"
            harness.write_text(HARNESS.replace("PACKAGE_NAME", package))
            classes = tmp / "classes"
            classes.mkdir()
            subprocess.run(["javac", "-d", str(classes), str(source), str(harness)], check=True)
            subprocess.run(["java", "-cp", str(classes), f"{package}.WorldCopyHarness"], check=True)
    print("2/2 world template copier harnesses passed")

if __name__ == "__main__":
    main()
