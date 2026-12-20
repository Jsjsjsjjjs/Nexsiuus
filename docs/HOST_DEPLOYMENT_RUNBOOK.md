# NEXUS host deployment runbook

NEXUS is built offline and deployed as Java plugin JARs. A production Paper host does **not** need Python, Maven, Node.js, Git, or the repository's regression scripts.

## Build workstation / CI requirements

- Java 21 JDK.
- Maven (use the repository Maven wrapper if one is added; this archive currently expects a system Maven installation).
- GitHub Actions may be used to run the full Maven reactor and produce the versioned plugin-bundle artifact.
- Run `python scripts/test_*.py` (or the CI workflow) before accepting a source change. These scripts validate source/configuration and are not copied to the server.

## Server requirements

- A host that explicitly permits custom plugin JAR uploads and server-side plugin dependencies.
- Paper on the Java version supported by the NEXUS build (currently Java 21).
- Sufficient storage for the server, world copies, imported maps, and backups.
- A backup/restore mechanism before map import or arena reset testing.

## Deployment sequence

1. Run the complete CI workflow and wait for the Maven reactor to succeed. Do not deploy a partial build.
2. Download the plugin-bundle artifact from that exact successful commit.
3. Read the bundle manifest and install only the plugin modules intended for this single-server deployment into `plugins/`.
4. Install required third-party dependencies listed by each plugin's `plugin.yml` / release manifest. Do not assume optional plugins are present.
5. Start the server once to generate default configuration files, then stop it cleanly.
6. Configure the shared-server mode, local lobby world, map registry, world/template names, and module settings. Keep secrets out of tracked configuration files.
7. Place/import map assets using the documented map-import workflow. Confirm every map is verified and enabled in the runtime registry before enabling a game that references it.
8. Start the server and inspect each plugin's startup log. A plugin that reports a missing dependency, invalid map, or failed world provisioning must be fixed before player testing.
9. Test lobby routing, explicit game entry/exit, arena allocation, match start/end, player disconnect, server restart, and world cleanup with a small private test group.
10. Back up the working configuration and worlds before opening the server to players.

## What is and is not copied to the host

| Artifact | Host? | Reason |
|---|---:|---|
| Built NEXUS `.jar` files | Yes | Paper loads these plugins. |
| Required third-party plugin `.jar` files | Yes | Runtime dependencies only. |
| `config.yml` and other runtime YAML | Yes | Plugin configuration. |
| Approved map assets / schematics | Yes | Runtime map provisioning/import. |
| Python regression scripts | No | Development-time validation only. |
| Maven / Java source tree | No | Build-time inputs, not runtime requirements. |
| CI reports and test harnesses | No | Evidence for the release, not server components. |

## Release acceptance boundary

A successful Python test run or Maven build does not prove live gameplay correctness. Release acceptance requires a successful full Java build plus live Paper testing on the actual host, including the host's upload/dependency restrictions. The current implementation still has known incomplete per-match gameplay migration in BedWars and Minigames; do not describe multi-match gameplay as production-ready until that work is complete and tested.
