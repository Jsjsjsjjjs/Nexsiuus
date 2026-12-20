# NEXUS — Implementation Pack Index

The accompanying `NEXUS_PROJECT_LATEST.zip` is the complete latest source snapshot. It is not a compiled plugin release.

## Included implementation

| Area | Source location | Purpose |
|---|---|---|
| Lobby | `lobby/` | Shared lobby, spawn safety, menus, NPCs and routing |
| Practice | `practice/` | Practice queues, duels, arena config and database lifecycle |
| BedWars | `bedwars/` | Match state/controller, session registry, arena coordinator/runtime and Paper adapter |
| Minigames | `minigames/` | Minigame state, session registry, arena coordinator and Paper adapter |
| Aim Trainer | `aim-trainer/` | Aim training plugin |
| FFA | `ffa/` | FFA modes, configured maps and rotation |
| Parkour | `parkour/` | Explicit single-server Parkour flow |
| Map importer | `map-importer/` | WorldEdit-backed schematic import |
| Map assets | `maps/` | Manifest, metadata, schematics, blueprints and tools |
| Database | `database/` | Shared schema and migration foundation |
| Build/installer | `pom.xml`, `.github/`, `installer/` | Reactor, CI, checks and staging |
| Regression suite | `scripts/test_*.py` | 27 source-level regression tests |
| Structural audits | `scripts/validate_*.py` | Eight applicable validators plus generated-registry validator |
| Engineering docs | `docs/` | Roadmap, architecture, acceptance, bugfix and pass history |

## Build commands (on a suitable host)

```bash
java -version                 # JDK 21
mvn -version                  # Maven 3.9+
python3 installer/acceptance.py
python3 -m compileall -q scripts maps/tools
for f in scripts/test_*.py; do python3 "$f" || exit 1; done
for f in scripts/validate_*.py; do
  case "$f" in *validate_backend_registry.py) continue;; esac
  python3 "$f" || exit 1
done
mvn clean verify
```

`mvn clean verify` is the required full build gate. It was not run for this snapshot because Maven was unavailable in the source-authoring environment.

## Archive boundaries

- The source archive includes source, resources, maps, scripts, tests, docs, and CI.
- It excludes generated `target/`, build outputs, Python bytecode caches, and `.git` metadata.
- It is not a `.jar` release and must not be deployed as though it were compiled.
