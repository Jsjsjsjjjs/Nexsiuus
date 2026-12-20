# NEXUS Original Map Pack

These are **real Minecraft block-layout schematics**, converted from the seven YAML map concepts. They are Sponge Schematic v2 (`.schem`) files and can be pasted into a Minecraft world with WorldEdit. They are not screenshots or pre-generated Anvil world folders.

## Maps

| Schematic | Map | Mode | Size (X × Y × Z) |
|---|---|---|---:|
| `aether_ring.schem` | Aether Ring | Practice duel | 65 × 20 × 65 |
| `astral_divide_solo.schem` | Astral Divide | BedWars 8 teams / solo | 161 × 54 × 161 |
| `orbit_8_doubles.schem` | Orbit 8 | BedWars 8 teams / doubles | 181 × 54 × 181 |
| `event_horizon_quads.schem` | Event Horizon | BedWars 4 teams / quads | 161 × 54 × 161 |
| `skyline_circuit.schem` | Skyline Circuit | Parkour | 101 × 55 × 61 |
| `frostbite.schem` | Frostbite | Spleef | 101 × 32 × 101 |
| `fusefall.schem` | Fusefall | TNT Run | 101 × 50 × 101 |

## Import with WorldEdit

1. Install a WorldEdit build compatible with your Paper version on a staging server.
2. Copy the `.schem` files into `plugins/WorldEdit/schematics/` (create the folder if needed).
3. Restart or reload WorldEdit as required by that build.
4. Stand at the intended lower-corner paste location in a test world.
5. Run `//schem load aether_ring` (replace with the schematic name, without `.schem`).
6. Run `//paste -a` to paste non-air blocks only.
7. Set spawn points and add mode-specific gameplay objects (NPCs, generators, beds, checkpoints, etc.) separately.

**Important:** Paste into a disposable test world first. These layouts are original procedural starter maps, not final competitive-certified maps. BedWars still needs actual bed blocks, shop/generator entities, team spawn configuration, border/void handling and playtesting. The practice arena needs separate kit spawn points and arena reset integration. Parkour needs checkpoint triggers. Spleef needs block-break rules. TNT Run needs timed floor decay.

## Rebuild

The source generator is `tools/build_schematics.py`. Run with Python 3.10+:

```bash
python tools/build_schematics.py
```

It deterministically recreates all seven `.schem` files. Sponge schematic `DataVersion` is set to a broadly compatible 1.21-era value; if your WorldEdit build warns about data-version conversion, let WorldEdit convert the schematic on import and inspect it in a staging world.


## Compiled map registry

`generated/map-registry.json` is the deterministic compiled index of the versioned manifest. Run `python maps/tools/compile_registry.py` after changing `manifest.yml`, a schematic, or metadata; CI runs `python maps/tools/compile_registry.py --check` to reject stale output. Each entry carries its stable ID, category, backend, world, optional queue/game, source SHA-256 values, and a metadata status. `operator_data_required` means the map exists but must not be treated as having verified spawn/objective coordinates. Use `--strict-metadata` when a deployment gate requires complete metadata.
