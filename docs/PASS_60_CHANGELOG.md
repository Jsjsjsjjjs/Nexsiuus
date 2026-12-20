# NEXUS Pass 60 — Safe arena world provisioning

## Implemented

- Added a dependency-free `WorldTemplateCopier` to BedWars and Minigames.
- Replaced each plugin's direct template-to-world copy loop with the shared safety contract.
- Copies into a temporary sibling directory and moves the completed world into place only after `level.dat` verification.
- Refuses invalid world names, same-name source/destination, missing templates, symbolic links, unsupported filesystem entries, and path escapes.
- Excludes `uid.dat` and `session.lock` so the copied world receives fresh runtime identity/locking data.
- Never requests replacement of an existing destination. If a destination already exists, the caller preserves and loads it as before.
- Cleans up the temporary staging directory after a failed copy.
- Added a Java compile-and-run regression harness for both modules.

## Validation

- `scripts/test_world_template_copier.py` — PASS (2/2 Java harnesses).
- `scripts/test_match_session_registry.py` — PASS (2/2).
- `scripts/test_match_state_models.py` — PASS (2/2).
- `scripts/test_gameplay_state_integration.py` — PASS.
- `scripts/test_ffa_modes.py` — PASS.
- `scripts/test_backend_registry.py` — PASS (4/4).
- `scripts/test_backend_fleet.py` — PASS (4/4).
- `scripts/test_single_server_match_isolation_audit.py` — PASS (3/3).
- `scripts/validate_single_server.py` — PASS.
- `scripts/validate_phase0.py` — PASS (26/26).

## Remaining limitations

This improves first-time world provisioning only. It does not yet clone, load, route players into, unload, or recycle multiple arena worlds at runtime. Existing destinations are deliberately preserved rather than automatically reset. Maven compilation and live Paper/WorldEdit testing were not available in this pass.
