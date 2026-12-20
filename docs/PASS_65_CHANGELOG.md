# NEXUS Pass 65 — Safe arena recycling

- Added explicit deletion of unloaded, NEXUS-owned arena world folders in BedWars and Minigames.
- Release now refuses to proceed while a world is loaded with players, unloads the world first, deletes its validated world folder, and only then closes/removes the session registry entry.
- Release can resume after a prior unload succeeded but folder deletion failed; it detects an already-unloaded world and retries deletion.
- Folder deletion is constrained to the server world-container root, requires the expected NEXUS module prefix and a valid `level.dat`, and rejects symbolic links.
- Failed `WorldCreator` loads attempt to clean up the newly copied arena folder.
- Added `scripts/test_arena_recycling.py` source-level checks.

## Limitations

This improves lifecycle safety for an allocated arena, but the current gameplay classes still maintain plugin-wide state and do not yet route live gameplay into multiple simultaneous sessions. No Maven build or live Paper test is claimed.
