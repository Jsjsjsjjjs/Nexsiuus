# NEXUS continuous integration and build artifacts

The repository now has two separate GitHub Actions workflows:

- `ci.yml` runs on pushes to `main`/`master`, pull requests, and manual dispatch. It validates map metadata, project structure, lobby routes, Python/Node/shell syntax, YAML/POM parsing, then runs the complete eight-module single-server Maven reactor with `clean verify`.
- `build-single-server.yml` remains the single-server release packaging workflow. It runs manually or for version tags and stages the single-server deployment bundle.

## Getting a real Maven result

The local Phase 0 gate intentionally remains partial when Maven is unavailable. To obtain a real build result, push the repository to GitHub and open **Actions → NEXUS continuous integration → Run workflow** (or push a commit / open a pull request). Wait for the **Build and test complete Maven reactor** step to finish successfully. A successful workflow run is evidence of a Java 21 Maven build against the dependencies available at that commit; it is not evidence of live Paper, WorldEdit, BungeeCord, database, or gameplay acceptance.

After a successful run, download the `NEXUS-plugin-bundle-<commit>` artifact from that run. It contains the built plugin JARs, map assets, single-server sample configs, and build metadata. Do not deploy an artifact from a failed or incomplete run.

## Security and operational notes

The workflow uses read-only repository permissions and does not deploy to a server or access production secrets. Hosting credentials, database secrets, proxy forwarding secrets, ports, DNS, and provider-side deployment remain operator-controlled. The workflow does not bypass Aternos or other host restrictions.
