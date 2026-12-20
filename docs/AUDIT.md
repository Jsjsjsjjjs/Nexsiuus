# Merge and audit report

## What each build had
| Area | My build | ChatGPT build | Chosen |
|---|---|---|---|
| Lobby | Full plugin | Not built | Mine |
| BedWars | Playable engine | Maps only (docs said plugin not built) | My engine + their island style, rebuilt |
| Minigames | Spleef + TNT Run engine | Maps only | Mine |
| Aim trainer | Full plugin | Not built | Mine |
| PvP | Duels, queues, kits | Ranked Elo + MySQL, hardcoded kits | Merged: my duel engine + their ranked/DB ideas |
| Proxy | None | /hub /server /servers | Theirs, fixed |
| Website + schema | None | Express ladder site, MySQL schema | Theirs, fixed |
| Maps | None | 11 schematics | Theirs, BedWars rebuilt, plus metadata |

Dropped: their `NexusPaper` map-generator/admin plugin (superseded by schematics; its gamerule calls are version-fragile).

## Bugs found and fixed
**ChatGPT build**
- Ranked: a player quitting mid-match kept the kit items saved to their real inventory (snapshot deleted on quit). Gone: practice resets on join and never snapshots.
- Ranked: loser rating loss used the wrong side of the Elo formula (heavy favourites cost underdogs ~30 points). Now zero-sum Elo.
- Ranked: a disconnect with no winner left both players stuck "in a match" forever; deaths relied on the respawn screen while teleporting dead players. Now lethal damage is cancelled and cleanup always runs.
- Ranked: MySQL called on the main thread (lag spikes). Now one async DB thread, rating read under row locks in one transaction.
- Website: `/api/ladder` always failed on MySQL 8.0.22+ (`execute` with numeric `LIMIT ?`). Fixed.
- Website: no API 404, no username validation, rate limits ignored real IPs behind a proxy, dead mobile menu, hardcoded server IP. Fixed (`TRUST_PROXY`, `SERVER_IP`, `KITS` env).
- Proxy: custom `nexus.*` permissions meant normal players could not use `/hub`. Now open to all.
- Maps: BedWars had no beds, 2 colours for 8 teams, and a lantern roof burying the "bed". Rebuilt with real coloured beds, per-team colours, flush generator pads and a waiting deck.
**My build**
- Bedwars: TNT damage ignored team rules, unlimited generator item buildup, empty teams' beds announced as destroyed, shop opened twice, no config validation, no build height cap.
- Lobby: builders were void-teleported; doors, chests and entities were interactable.
- Aim trainer: players could `/tp` or run commands mid-session.

## Added after the merge
- `ffa/` and `parkour/` plugins. The map pack's parkour course was unplayable (platforms rose 2-3 blocks across 4-5 block gaps; checkpoint pads were buried under platforms). Rebuilt: gaps 2-4, rise at most 1, visible checkpoints every 9 platforms. Jump feasibility is by design rules, not tested by a player.

## Not verified (be aware)
- Nothing was compiled against the Paper API here (no network). Syntax-level checks passed; expect a small fix on first `mvn package`, especially against Paper 1.21.11.
- Website and proxy were not run. `node --check` passes.
- Map metadata verified by script (`maps/tools/verify_maps.py`): spawns, beds, gens in free air over solid blocks.
- Not built: seasons, party system, anti-cheat.
- Bedwars/minigames rely on auto-restart after each game; a player who disconnects mid-game rejoins as spectator.
