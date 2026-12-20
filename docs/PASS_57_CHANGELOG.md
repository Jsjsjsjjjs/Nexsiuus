# Pass 57 changelog

## Minigame disconnect lifecycle correction
- Fixed the active-match quit path so a departing player is eliminated from the alive set without first being removed from the match participant set.
- Waiting/countdown departures still call `leave`, removing the player from both participant and alive sets and allowing the existing minimum-player countdown cancellation logic to run.
- Added a regression assertion to `scripts/test_gameplay_state_integration.py` for the active disconnect ordering and participant-history preservation.

## Scope and limitations
- This is a lifecycle correctness fix within the existing single configured minigame match. It does not add simultaneous arena instances or claim full multi-match support.
- Maven/Paper runtime compilation and live server tests were not performed in this environment.
