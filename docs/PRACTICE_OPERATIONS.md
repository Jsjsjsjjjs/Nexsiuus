# NEXUS Practice operations

## Player commands

- `/queue [kit]` — open the unranked kit selector or join a named kit queue.
- `/ranked` — open the ranked kit selector.
- `/ranked queue <kit>` — join a ranked queue.
- `/ranked stats [kit]` and `/ranked top <kit>` — inspect ranked progress and ladder.
- `/duel <player> [kit]` — send a direct challenge.
- `/accept` — accept the pending direct challenge.
- `/leave` — leave matchmaking, or surrender once an active duel has started.

A player cannot join matchmaking while in a duel, and direct challenges are rejected while either player is queued. A player can have only one outstanding outgoing direct challenge; sending another replaces their previous outgoing request. Incoming requests expire after 30 seconds.

## Arena setup

1. Import the map using the map-importer, or otherwise make sure its world is loaded by Paper.
2. Stand at the first player's spawn and run `/pvp arena <name> 1`.
3. Stand at the second player's spawn and run `/pvp arena <name> 2`.
4. Run `/pvp reload` and check the console for invalid or unloaded arena warnings.
5. Test one unranked duel before enabling ranked play.

Arena names accept lowercase letters, digits, `_` and `-`, up to 32 characters. Each configured arena is allocated to at most one duel at a time. This is still a same-server arena pool: it does not clone worlds or create independent server processes.

## Operational limitations

- Ranked settlement depends on the configured MySQL database and is not a substitute for backups.
- `/leave` cannot cancel the countdown; it becomes a surrender command after the duel starts.
- Practice arena spawn coordinates and map suitability must be verified in-game by an administrator.
- This plugin has not been compiled or exercised on a live Paper server as part of this source-only pass.
