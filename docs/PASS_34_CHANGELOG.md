# NEXUS Pass 34 changelog

## Implemented
- Added explicit `--replace` import option for one map, category, or all enabled maps.
- Kept default import behavior non-destructive; unchanged imports continue to skip.
- Refuses replacement when the target world is loaded with players.
- Creates a timestamped ZIP backup before unloading/staging an existing target.
- Stages the previous world folder under a temporary quarantine path while importing the replacement.
- On a failed import, removes only the newly created partial world and attempts to restore the staged previous folder.
- Commits the new import fingerprint only after saving the new world.
- Logs quarantine cleanup failures after successful commit for manual cleanup.
- Added `scripts/validate_map_replacement.py` and wired it into CI.
- Updated importer usage/config/operations documentation.

## Validation boundaries
- Static source guardrails are checked by `scripts/validate_map_replacement.py`.
- This does not establish Java compilation, Paper API compatibility, WorldEdit paste success, filesystem behavior on the target host, or game-plugin world deregistration/re-registration.
- Maven and a live Paper/WorldEdit server were unavailable in the implementation environment; those checks remain open.
