# NEXUS single-server installer

The default build and installer target **one Paper server**. There is no proxy deployment, remote backend fleet, or BungeeCord requirement.

Linux: `./installer/install.sh --check`, `./installer/install.sh --dry-run`, then `./installer/install.sh`.

Windows PowerShell: `./installer/install.ps1 --check`, `./installer/install.ps1 --dry-run`, then `./installer/install.ps1`.

Requirements: Java 21+, Maven 3.9+, Python 3. The installer runs the default Paper-only Maven reactor and stages eight NEXUS Paper plugin JARs, map assets, and single-server configs under `deploy/single-server/`. Install those plugin JARs into the `plugins/` folder of the one Paper server. WorldEdit is required by NexusMapImporter.

The old BungeeCord proxy module remains in the repository for reference but is excluded from the default build. It can be built explicitly with `mvn -Pmulti-server clean verify`; it is not part of this deployment.

The installer does not upload files to Aternos, bypass provider restrictions, import map geometry automatically without WorldEdit, or configure operator-owned secrets.
