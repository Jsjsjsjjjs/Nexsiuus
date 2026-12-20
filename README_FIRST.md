# NEXUS plugin-only pack

This archive contains only the eight Paper plugin source modules, their Maven reactor POM, the single-server plugin configs, and the implementation handoff/reference documents. Website, map assets, installer, proxy, backend fleet tools and unrelated project materials are intentionally excluded.

Start with `KODARI_PLUGIN_IMPLEMENTATION_HANDOFF.md`. Build the default eight-plugin reactor from this directory with `mvn -U clean verify` on JDK 21 / Maven 3.9+ after implementing and fixing the source. The default reactor is the one-Paper-server edition.
