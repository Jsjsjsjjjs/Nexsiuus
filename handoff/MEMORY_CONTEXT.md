# NEXUS — Durable Memory / Continuation Context

Use this file when opening a new chat or branch and continue from the project archive included in this pack.

## User's standing project instructions

- The user wants actual implementation, bug fixes and builds—not repeated status-only passes, plans, or invented progress.
- Continue through the implementation phases without waiting for repeated prompts. Skip only work that genuinely requires manual/live-server verification; implement all source/build/test work that can be done.
- After each meaningful implementation batch, provide a concise checklist/phase update and truthful validation results.
- Do not claim completion or successful builds without executing them.
- Preserve the single-Paper-server architecture.
- Do not reintroduce unrelated removed project context.

## Current NEXUS context

- Current project is NEXUS single-server edition, root version `2.0.0`, Java 21, default eight-plugin Maven reactor.
- Current phase: Phase 5, BedWars and Minigames live multi-instance migration.
- BedWars already has state/controller/session/coordinator/runtime foundations and partial live adapter migration. The live Bukkit adapter still has one active arena and global Bukkit resources; simultaneous live matches are not complete.
- Minigames has coordinator/session/state foundations but still needs live per-session runtime/event migration.
- The latest complete source is `NEXUS_PROJECT_LATEST.zip` in this handoff pack.
- Maven is unavailable in the prior build environment. Full Paper compilation and live-server testing are not verified.
- Latest static acceptance was 12/17, with blockers documented in `LATEST_KNOWLEDGE.md`.

## Next action

Open the latest project source, inspect the current BedWars adapter and runtime, and implement the next real extraction: session-owned Bukkit team state, world binding, scoreboard/NPC/task ownership and session-resolved event dispatch. Add regression tests and run all available checks. Then proceed to Minigames. Do not stop at a status summary.
