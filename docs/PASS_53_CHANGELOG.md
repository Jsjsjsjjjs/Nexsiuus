# Pass 53 changelog

## Scope
Hardened the BedWars and Minigames dependency-free match-session registries. This is registry infrastructure work; it does not claim that the existing gameplay handlers have been converted to multi-match operation.

## Changes
- Added a normalized world-to-session index for constant-time world routing.
- Made session ID lookup and uniqueness checks case-insensitive.
- Made world-name uniqueness and lookup case-insensitive and whitespace-tolerant.
- Ensured player-to-session indexes always store the canonical session ID.
- Updated leave, close, get, and player lookup paths to use normalized keys.
- Extended the Java harness to cover case-variant IDs and whitespace-tolerant world lookup.

## Validation
- `python scripts/test_match_session_registry.py`: 2/2 Java harnesses passed.
- `python scripts/validate_single_server.py`: passed.
- `python scripts/validate_phase0.py`: 26/26 passed.
- `python scripts/test_single_server_match_isolation_audit.py`: 3/3 passed.
- Maven build and live Paper tests were not run in this environment.

## Remaining limitation
BedWars and Minigames gameplay still use plugin-wide state in their main classes. The registry improvements do not by themselves provide simultaneous isolated matches. Full gameplay state extraction and event routing remain required.
