# NEXUS Phase 0 — Baseline Audit (24th pass)

**Audit basis:** `NEXUS_automated_setup_twenty_third_pass.zip` and the authoritative
`NEXUS_FINAL_CLAUDE_IMPLEMENTATION_SPEC.md` supplied by the operator.
**Scope:** repository inventory, source/configuration review, baseline validation and
implementation sequencing. This pass does not claim a successful Maven build or live
Minecraft test.

## 1. Repository inventory

The root reactor is `dev.nexus:nexus-network:2.0.0`, packaging `pom`, Java release
21, with Paper API property `1.21.11-R0.1-SNAPSHOT`. Current modules:

| Module | Role |
|---|---|
| `proxy` | BungeeCord plugin |
| `lobby` | Paper lobby/navigation |
| `practice` | Paper duels, kits, ranked/DB |
| `bedwars` | BedWars game |
| `minigames` | Spleef and TNT Run |
| `aim-trainer` | Aim Trainer |
| `ffa` | FFA |
| `parkour` | Parkour |
| `map-importer` | WorldEdit-backed schematic importer |

`website/` is an Express application and is not in the Maven reactor.
`database/` contains the MySQL schema. `maps/` contains source schematics,
metadata, blueprints, generated snippets and Python tooling. `single-server/`
and `scripts/` provide an additional single-Paper testing/provisioning track.

## 2. Architecture baseline

The repository's established production proxy implementation is BungeeCord:
`proxy/pom.xml` depends on `net.md-5:bungeecord-api:1.21-R0.4`, and
`scripts/bungeecord-config-example.yml` defines BungeeCord backend entries.
No Velocity module was found in the reactor. The BungeeCord model must remain
the production baseline for this implementation; the single-server profile is
an optional test/development path and must not silently replace proxy routing.

The lobby config currently contains the single-server world-routing profile.
The BungeeCord example separately defines `lobby`, `practice`, `bedwars`,
`minigames`, `aim`, `ffa`, and `parkour` destinations. A future proxy-mode
preflight must validate the actual configured lobby destination names against
the BungeeCord registry rather than assume the single-server world aliases
are proxy server IDs.

The original `pvp` versus `practice` mismatch described in the specification
is not present as a literal current `games.pvp.server` setting in the lobby
config inspected in this pass; the current config instead has single-server
destination aliases. Re-check all proxy-mode destination call sites before
making a rename.

## 3. Map baseline

`maps/manifest.yml` declares 15 unique map IDs and 15 unique destination worlds.
The manifest includes metadata paths for the seven non-FFA maps. The eight FFA
entries currently have no `metadata:` property, although the repository contains
eight FFA schematics and the FFA generated YAML files. Therefore the manifest is
not yet a complete metadata-linked source of truth for all 15 maps.

The catalogue describes all 15 schematics as Sponge Schematic v2. Existing
metadata files are present for Aether Ring, three BedWars maps, Skyline Circuit,
Frostbite and Fusefall. FFA metadata JSON files were not present in
`maps/metadata/` during this audit. Do not invent missing metadata or infer
unsupported mode compatibility. The FFA map import/registration design must
either add validated FFA metadata from authoritative source data or explicitly
represent the current lack of metadata.

The current importer is a Paper plugin using the WorldEdit Bukkit API dependency
`7.3.19` with `provided` scope. Its README states that imports are synchronous,
existing world folders are skipped, and import does not automatically register
maps with game plugins or configure proxy routing. It does not yet satisfy the
full specification for persistent hash-based idempotency, backups, restore,
registration, or complete post-import verification.

## 4. Configuration and data observations

- `practice` POM declares MySQL Connector/J `9.2.0` as `provided`; the schema
  contains `ranked_stats`, `ranked_matches`, `ranked_rivalries`,
  `network_seasons`, and `live_matches`.
- Practice's current database default and detailed kit/arena behavior still
  require a source-level audit before changing schema or gameplay.
- `database/schema.sql` contains placeholder account passwords and grants
  access from `%`; deployment must restrict network access and replace secrets
  with operator-supplied values. No real credentials should be generated.
- Root `.env.example`, `website/.env.example`, and `docker-compose.yml` use
  different scopes: root compose config passes `WEB_DB_PASSWORD`, while the
  website sample uses `DB_PASSWORD`. This is not inherently a conflict, but
  installer documentation must explain the mapping and validate it.
- `docs/AUDIT.md` records that BedWars and Minigames previously relied on
  restart-based resets; this must be confirmed against current source before
  designing instance lifecycle changes.
- `docs/ROADMAP.md` contains planned concepts and must not be treated as
  implemented functionality.

## 5. Baseline validation performed

| Check | Result |
|---|---|
| `python3 maps/tools/validate_manifest.py` | PASS — 15 maps, unique IDs and worlds |
| `python3 maps/tools/verify_maps.py` | PASS — 7 metadata-backed map files, 0 reported failures |
| Maven reactor build | NOT RUN — Maven is not installed in this environment |
| Java compilation against Paper/WorldEdit | NOT VERIFIED |
| Live Paper/BungeeCord/WorldEdit tests | NOT RUN |
| Website runtime/database integration | NOT RUN |

The map verifier's seven-map coverage is not proof that all 15 maps have
metadata; the eight FFA maps are the explicit gap recorded above.

## 6. Phase 0 exit status

**Partially complete.** Repository/module inventory, architecture baseline,
configuration observations and available map validation are documented.
A clean baseline Maven build could not be attempted because Maven is absent.
No dependency was upgraded and no proxy migration was made.

Before Phase 1, the next engineering work should:
1. Obtain a Maven-capable Java 21 environment and run `mvn clean verify`.
2. Record actual compile failures module by module before making source changes.
3. Complete a source-level audit of every plugin's `plugin.yml`, configuration,
   lifecycle and command/event handling.
4. Resolve the eight FFA metadata gaps using source assets/generator data, not
   guessed coordinates.
5. Verify the exact Paper/WorldEdit compatibility and licensing from official
   project release documentation before changing dependency pins.
6. Define a BungeeCord server registry validation path while keeping the
   single-server profile separate.

## 7. Explicit non-claims

This pass does not claim:
- a successful Maven build or Java compilation;
- a successful live schematic paste;
- all 15 maps fully imported or game-registered;
- simultaneous BedWars/minigame instances;
- a complete multi-mode FFA catalogue;
- a tested BungeeCord production deployment.
