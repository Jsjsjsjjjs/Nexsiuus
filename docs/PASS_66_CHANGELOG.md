# Pass 66 — Arena release eligibility guard

## Changes

- Hardened `ArenaSessionAllocator.release` in BedWars and Minigames.
- Release now refuses sessions with any registry-tracked participants, even if those players have already been teleported out of the arena world.
- Release now refuses `STARTING` and `PLAYING` sessions. Only empty `WAITING` or `ENDING` sessions are eligible for recycling.
- Preserved the existing checks for players still physically present in the Paper world, successful world unload, managed-folder deletion, and registry removal only after deletion succeeds.
- Added `scripts/test_arena_release_guards.py` to prevent regressions in both modules.

## Validation

The source-level release guard and allocator audits pass for both modules. The full Python test/audit suite, phase-0 validation, Python compilation, and ZIP integrity checks were run for this pass.

## Limitations

This closes an unsafe recycling path; it does not yet connect the allocator to live BedWars/Minigames queue and match creation. Both plugins still use their existing single-world gameplay handlers, so simultaneous isolated matches are not yet complete. Maven compilation and live Paper runtime tests were not performed in this pass.
