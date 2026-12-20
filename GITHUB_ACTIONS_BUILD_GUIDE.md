# NEXUS GitHub Actions build guide

This repository uses the default **single Paper server** Maven reactor. It builds eight plugin JARs with Java 21. The optional `multi-server` proxy profile is not built by default.

## 1. Put the source tree in GitHub

The repository root must contain these paths directly:

- `pom.xml`
- `lobby/`, `practice/`, `bedwars/`, `minigames/`
- `aim-trainer/`, `ffa/`, `parkour/`, `map-importer/`
- `.github/workflows/ci.yml`

Do not leave an extra wrapper directory between the repository root and `pom.xml`. Do not upload only the ZIP; GitHub Actions needs the extracted project files.

If replacing an earlier incomplete upload, update the repository with the contents of this source pack and commit the changes to `main`.

## 2. Start the build

1. Open the repository on GitHub.
2. Open the **Actions** tab.
3. Select **NEXUS continuous integration** from the workflow list.
4. If the workflow has not started automatically after the commit, select **Run workflow**, choose branch `main`, and confirm.
5. Open the newest run and wait for the job **Validate and build NEXUS single-server edition** to finish.

A push to `main`/`master` and pull requests also trigger CI automatically.

## 3. Confirm the correct result

A successful run must show a green check for **Build and test default single-server Maven reactor**. Earlier Python/static checks passing is not enough; this Java/Maven step must pass too.

After the job succeeds:

1. Open the run's **Summary** page.
2. Scroll to **Artifacts**.
3. Download `NEXUS-single-server-bundle-<commit>`.
4. Extract the downloaded bundle. The eight plugin JARs are in `NEXUS-plugin-bundle/plugins/`.

Expected JAR modules: Lobby, Practice, BedWars, Minigames, Aim Trainer, FFA, Parkour, and Map Importer.

## 4. If the build fails

1. Open the failed job and expand the first red step.
2. If **Build and test default single-server Maven reactor** fails, expand it and copy the first `COMPILATION ERROR`, `ERROR`, or dependency-resolution message, including the module and file/line.
3. Do not treat a failed build as a usable release. Fix the source, push a new commit, and let CI run again.
4. If a workflow validation step fails before Maven, fix that specific contract/configuration failure first.

## 5. Build locally (optional)

Install JDK 21 and Maven 3.9+, then run from the repository root:

```bash
mvn --batch-mode --no-transfer-progress clean verify
```

The plugin JARs are generated under each module's `target/` directory.

## Release cautions

- The BedWars and Minigames plugin adapters still use one active match/world per plugin module. Their allocator/session/coordinator foundations are present, but full concurrent live matches are not implemented.
- FFA spawn points have passed schematic-level free-air/solid-floor checks, but still require in-game inspection before opening maps to players. Voidlands needs particular inspection.
- The Map Importer backup/restore code is implemented, but test it on a staging server and retain independent backups before production replacement.
- A green CI build proves compilation and the automated repository checks, not live Paper gameplay correctness.
