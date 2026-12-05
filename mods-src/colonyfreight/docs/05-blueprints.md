# 05 — Blueprint specs

Structurize blueprints are binary `.blueprint` files normally made with Structurize's in-game Scan Tool. After
Scott's answers (docs/09 Q2, Q8) only two new buildings need blueprints: the **Depot** (Phase 4) and the
**Freight Dock** (Phase 5). The Distribution Center is the MineColonies Warehouse (any style's warehouse blueprints
work) with a Dispatch tab in its window; the Dispatch Office hut and the Courier Lodge were dropped.

## How blueprints are made (Q5, decided by Claude)

1. A small generator script (`tools/blueprints/`, Phase 4) writes each level from the tables below as a
   Structurize `.blueprint` file (compressed NBT: size, block palette, block array, hut block entity). One style
   first: "Colony Freight Timber" (oak, spruce, cobblestone; fits the default MineColonies look).
2. Before relying on it, the format is checked against the Structurize source the pack uses (1.0.840) and one
   generated file is loaded in Scott's test world with the build tool. Until then this is **UNVERIFIED**.
3. If Structurize rejects generated files, fallback: Scott builds level 1 of each building once in a test world
   from the tables and saves it with the Scan Tool; the script then only adds the per-level differences.

Generated blueprints use only vanilla and MineColonies blocks, so there are no third-party assets to license.

Rules shared by every building, so style-pack authors can add their own:
- Hut block placed at the marked position, facing the front door; the building must contain it.
- Footprints are outer bounds including walls; height includes the roof.
- "Racks" = MineColonies racks (`minecolonies:blockminecoloniesrack`), the containers the Warehouse indexes.
- Each level's blueprint must contain everything from the level below (MineColonies upgrades in place).

## Depot

| Level | Footprint | Required blocks | Capacity |
| --- | --- | --- | --- |
| 1 | 7 x 7 x 5 | hut block, 2 racks | 2 racks, 1 Depot Keeper |
| 2 | 7 x 9 x 5 | + 2 racks | 4 racks |
| 3 | 9 x 9 x 6 | + 2 racks, 1 barrel | 6 racks, 2 Depot Keepers |
| 4 | 9 x 11 x 6 | + 4 racks | 10 racks |
| 5 | 11 x 11 x 7 | + 4 racks | 14 racks, 3 Depot Keepers |

## Freight Dock

| Level | Footprint | Required blocks | Capacity |
| --- | --- | --- | --- |
| 1 | 9 x 9 x 6 | hut block, 4 racks, 1 open loading bay (3 wide, air) | 4 racks, 1 Stocker |
| 2 | 9 x 13 x 6 | + 4 racks | caravan staging |
| 3 | 11 x 13 x 7 | + 4 racks, 1 rail or Create train station block (optional, detected) | train cargo |
| 4 | 13 x 15 x 8 | + 6 racks | 2 Stockers |
| 5 | 15 x 17 x 9 | + 8 racks | bulk freight waves |
