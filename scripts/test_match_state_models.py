#!/usr/bin/env python3
"""Compile and exercise isolated, dependency-free per-match state models."""
from pathlib import Path
import subprocess, tempfile
ROOT = Path(__file__).resolve().parents[1]
CASES = [
("bedwars", "dev.nexus.bedwars", "BedwarsMatchState", r'''package dev.nexus.bedwars;
import java.util.UUID;
public class StateHarness { public static void main(String[] x) {
 UUID a=UUID.randomUUID(), b=UUID.randomUUID();
 BedwarsMatchState one=new BedwarsMatchState("one"), two=new BedwarsMatchState("two");
 one.addTeam("red"); two.addTeam("blue");
 if(!one.assign(a,"red") || !two.assign(b,"blue")) throw new AssertionError("assign");
 one.start(); two.start(); one.destroyBed("red"); one.eliminate(a);
 if(!one.teams().get("red").members().contains(a) || one.bedAlive("red") || !two.bedAlive("blue") || two.aliveCount("blue")!=1) throw new AssertionError("match state leaked");
 one.trackPlacedBlock("one:1,2,3"); if(!two.placedBlocks().isEmpty()) throw new AssertionError("block state leaked");
 one.resetForNextRound();
 if(one.running() || one.teams().get("red").bedAlive()==false || !one.teams().get("red").members().isEmpty() || !one.placedBlocks().isEmpty()) throw new AssertionError("BedWars round reset");
 if(!one.assign(a,"red")) throw new AssertionError("BedWars player could not rejoin next round");
 System.out.println("PASS BedWars isolated state and round reset"); } }'''),
("minigames", "dev.nexus.minigames", "MinigameMatchState", r'''package dev.nexus.minigames;
import java.util.UUID;
public class StateHarness { public static void main(String[] x) {
 UUID a=UUID.randomUUID(), b=UUID.randomUUID();
 MinigameMatchState one=new MinigameMatchState("one",MinigameMatchState.Mode.SPLEEF), two=new MinigameMatchState("two",MinigameMatchState.Mode.TNT_RUN);
 one.join(a); one.join(b); two.join(a); two.join(b); one.start(); two.start(); one.eliminate(a); one.queueFloorBlock("one:4,5,6");
 if(one.isAlive(a) || !two.isAlive(a) || !two.pendingFloorBlocks().isEmpty() || one.aliveCount()!=1 || two.aliveCount()!=2) throw new AssertionError("match state leaked");
 one.resetForNextRound(); if(!one.participants().isEmpty() || !one.pendingFloorBlocks().isEmpty() || one.running()) throw new AssertionError("round reset");
 if(!one.join(a) || !one.join(b)) throw new AssertionError("Minigame players could not rejoin next round");
 one.start(); if(one.aliveCount()!=2) throw new AssertionError("Minigame next round did not start cleanly");
 System.out.println("PASS Minigames isolated state and round reset"); } }''')]
def main():
 for module,pkg,cls,body in CASES:
  source=ROOT/module/'src/main/java'/Path(*pkg.split('.'))/(cls+'.java')
  with tempfile.TemporaryDirectory(prefix='nexus-state-') as d:
   d=Path(d); harness=d/'StateHarness.java'; harness.write_text(body); out=d/'classes'; out.mkdir()
   subprocess.run(['javac','-d',str(out),str(source),str(harness)],check=True)
   subprocess.run(['java','-cp',str(out),pkg+'.StateHarness'],check=True)
 print('2/2 isolated state model harnesses passed')
if __name__=='__main__': main()
