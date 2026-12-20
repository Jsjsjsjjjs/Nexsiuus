# Pass 72 — Map verifier compatibility fix

## Problem
`maps/tools/verify_maps.py` assumed every metadata JSON contained the legacy `type` field. The eight newer FFA metadata files use `schema-version`, `map-id`, and `operator-verification-required` instead, causing `KeyError: 'type'` in CI after the manifest validator passed.

## Changes
- Added a narrow FFA type fallback based on the stable `ffa_` metadata filename prefix.
- Preserved explicit `type` values for legacy BedWars, Parkour, Spleef, TNT Run, and duel metadata.
- FFA spawn coordinates marked `operator-verification-required: true` are now reported as deferred rather than treated as certified standing positions by the static schematic verifier. These candidates still require in-game/operator verification.
- Unknown non-FFA metadata without a supported type remains a hard validation failure.

## Validation
- `python maps/tools/validate_manifest.py` — PASS (15 maps, unique IDs/worlds).
- `python maps/tools/verify_maps.py` — PASS (0 failures); legacy map coordinates checked, 8 FFA maps explicitly deferred pending operator verification.

This does not certify FFA spawn positions in a live Paper server.
