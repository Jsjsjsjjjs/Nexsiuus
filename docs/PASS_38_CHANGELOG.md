# NEXUS Pass 38 — Match heartbeat reliability

## Implemented
- BedWars and Minigames heartbeat payloads now JSON-escape string values before serialization.
- Match `startedAt` is captured once when a round enters PLAYING, rather than changing on every heartbeat.
- The timestamp is cleared when the match returns to WAITING, so the next round receives its own start time.
- Added `scripts/validate_match_heartbeat.py` and wired it into GitHub Actions CI.

## Validation
- Heartbeat contract checks: 10/10 passed.
- Phase 0 structural audit: 23/23 passed.
- Existing map, registry, lobby and replacement checks are retained.
- Maven compilation and live Paper/BungeeCord tests were not run in this environment.

## Scope note
This improves reporting correctness for the existing single-match-per-server BedWars and Minigames plugins. It does not implement simultaneous matches or a multi-instance allocator; those require a larger runtime architecture and deployment-level integration.
