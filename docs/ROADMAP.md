# NEXUS — original plugin concepts

These are distinct products for the network, not generic cosmetic filler. The first two foundations already present in the repository are NEXUS Core and Ranked PvP. The concepts below are planned extensions, not claimed as implemented features.

## 1. NEXUS Rivalries

A persistent rivalry system that detects repeat opponents and tracks head-to-head records, longest win streaks, last encounter, and rivalry rating. Players can pin one rival to their profile. A rivalry card appears after a duel, and the website can show the network's most active rivalries.

## 2. NEXUS Contracts

Rotating daily and weekly skill contracts: win without leaving the arena, land a comeback, complete a clean streak, win with a selected kit, or play a set number of matches. Rewards are cosmetic tokens and profile badges; no pay-to-win stat boosts. Contract generation is seeded per day to keep all players on the same objectives.

## 3. NEXUS Replay Vault

A lightweight match timeline that records combat events, positions at a configurable interval, inventory snapshots and match metadata. Players can review a private replay, share a replay code, or submit a match for moderation. Retention and storage limits are configurable.

## 4. NEXUS BedWars Draft

Pre-game map voting plus a rotating weekly map pool, team balancing, party-aware assignment, team-color spawn selection, and a post-game performance report. A map quality score uses average match duration, void deaths, bed breaks and player feedback to identify stale maps.

## 5. NEXUS Event Director

Scheduled mini-events that can run across backends: king-of-the-hill, bounty target, double-points hour (cosmetic progression only), parkour time trial and sudden-death duel brackets. Proxy broadcasts coordinate announcements and transfers.

## 6. NEXUS Guilds & Scrims

Small competitive crews with roster, role permissions, internal rating, scrim challenges, match history and seasonal crew standings. Scrims use private arena instances and never alter solo ranked rating.

## 7. NEXUS Match Integrity

A network-wide moderation and integrity service: staff review queue, suspicious-match flags, combat telemetry summaries, punishment sync, appeal references and immutable audit logs. It should complement—not replace—an established anti-cheat and human review.

## 8. NEXUS Profile Studio

A unified player identity across modes: selectable title, banner, badge, featured kit, career milestones and public profile URL. All cosmetics are earned through play or transparent events and do not affect combat.

## Ninth-pass operational notes

Before deploying, confirm BedWars has at least two configured dye-color teams, valid spawn/bed coordinates, and a `min-players` value no greater than `teams × team-size`. For Minigames, use only `spleef` or `tntrun`, set `min-players >= 2`, ensure `max-players >= min-players`, and provide valid `floor-blocks`. These checks intentionally fail closed rather than starting a broken match.


## Fifteenth-pass arena scaling foundation

The new provisioner creates isolated backend roots from a validated world template. Next steps are orchestration (container/process lifecycle and unique port allocation), health-aware proxy registration, draining/retiring backends, and automated world cleanup after confirming no players remain. Multi-arena-per-process support is not claimed; horizontal backend isolation is the supported scaling path today.


## Single-server testing track

The new `single-server/` profile provides local world routing and opt-in BedWars/Minigames joins on one Paper server. Next priorities are safe match reset/reinitialization, then separate arena instances and matchmaking. The existing multi-backend roadmap remains valid for production behind Velocity.

## Nineteenth-pass GUI-first single-server track

The hub navigation now follows Main Lobby → Practice / BedWars / Minigames sub-lobby → NPC or inventory queue entry. The hotbar compass opens the main selector in each hub world. The top-down lobby blueprint and NPC placement steps are in `single-server/NEXUS_LOBBY_MAP.svg` and `.md`. Next work should focus on a genuine queue/match lifecycle and safe reusable match resets, rather than adding more backend scripts to the Aternos profile.
