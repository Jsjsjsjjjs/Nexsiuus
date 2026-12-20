# NEXUS FFA Map Pack

Eight original free-for-all arena schematics for Paper 1.21.x + WorldEdit (Sponge Schematic v2).

| File | Map | Theme | Bounds | Suggested spawn pads (relative X,Z) |
|---|---|---|---|---|
| `ffa_colosseum.schem` | Colosseum | Roman sandstone arena | 121×52×121 | (60,60), (60,25), (95,60), (60,95), (25,60), (42,42), (78,42), (42,78), (78,78) |
| `ffa_ashen_kingdom.schem` | Ashen Kingdom | Ruined dark-fantasy keep | 121×52×121 | (60,60), (30,30), (90,30), (30,90), (90,90), (60,25), (25,60), (95,60), (60,95) |
| `ffa_voidlands.schem` | Voidlands | Floating End islands | 121×58×121 | (60,60), (60,21), (94,41), (94,79), (60,99), (26,79), (26,41) |
| `ffa_neon_district.schem` | Neon District | Cyberpunk city grid | 121×52×121 | (60,60), (28,28), (92,28), (28,92), (92,92), (60,24), (24,60), (96,60), (60,96) |
| `ffa_desert_outpost.schem` | Desert Outpost | Desert fortress/oasis | 121×52×121 | (60,60), (30,30), (90,30), (30,90), (90,90), (60,25), (25,60), (95,60), (60,95) |
| `ffa_frostfall.schem` | Frostfall | Frozen citadel | 121×52×121 | (60,60), (26,26), (94,26), (26,94), (94,94), (60,26), (26,60), (94,60), (60,94) |
| `ffa_netherforge.schem` | Netherforge | Basalt/nether fortress | 121×52×121 | (60,60), (85,60), (35,60), (60,85), (60,35), (85,85), (35,35), (85,35), (35,85) |
| `ffa_sakura_garden.schem` | Sakura Garden | Japanese cherry garden | 121×52×121 | (60,60), (32,32), (88,32), (32,88), (88,88), (60,25), (25,60), (95,60), (60,95) |

## Install
1. Install WorldEdit on a staging Paper server.
2. Copy the `.schem` files to `plugins/WorldEdit/schematics/`.
3. Run `//schem load ffa_colosseum` and `//paste -a` from the desired lower-corner paste location.
4. Repeat for each map in its own clean world or separated build area.
5. Set your FFA plugin's arena bounds, spawn pads, spectator spawn, and world border. Spawn coordinates above are relative to the schematic's lower X/Z corner; the recommended standing Y is around 11 (inspect Voidlands separately due to its raised islands).
6. Add your server's FFA rules: keep inventory, no block placement/breaking, void handling, combat tagging, spawn protection, arena reset, and anti-boosting rules.

## Important
These are block-layout schematics, not preconfigured game instances. They do not include plugin-specific spawn metadata, NPCs, world folders, or screenshots. Import and inspect each on your actual Paper/WorldEdit build before opening it to players. The procedural source is `tools/build_ffa_maps.py`; regenerate with `python tools/build_ffa_maps.py`.
