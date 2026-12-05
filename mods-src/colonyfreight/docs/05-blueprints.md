# 05 — Blueprint specs

Structurize blueprints are binary `.blueprint` files normally made with Structurize's in-game Scan Tool. None
are made in Phase 1 (no new buildings yet). The first complete style ("Colony Freight Timber", oak + spruce +
cobblestone, fits the default MineColonies look) is a Phase 3 deliverable and needs either in-game scanning or a
generator script that writes Structurize's NBT format (UNVERIFIED which is practical; docs/09 Q5).

Rules shared by every building, so style-pack authors can add their own:
- Hut block placed at the marked position, facing the front door; the building must contain it.
- Footprints are outer bounds including walls; height includes the roof.
- "Racks" = MineColonies racks (`minecolonies:blockminecoloniesrack`), the containers the Warehouse indexes.
- Each level's blueprint must contain everything from the level below (MineColonies upgrades in place).

## Distribution Center (Warehouse upgrade path) + Dispatch Office

The Distribution Center is the MineColonies Warehouse itself (any style's warehouse blueprints work). Colony
Freight adds the **Dispatch Office**, a separate small hut within 24 blocks of the Warehouse.

| Level | Footprint (W x D x H) | Required blocks | Unlocks |
| --- | --- | --- | --- |
| 1 | 7 x 7 x 6 | hut block, 1 lectern, 1 crafting table (desk), 1 chest | Dispatcher seat (real job) |
| 2 | 7 x 9 x 6 | + 1 lectern, 2 item frames (board), 1 bell | Task board windows, interval -10% |
| 3 | 9 x 9 x 7 | + cartography table | Network Map, districts |
| 4 | 9 x 11 x 8 | + 2 lecterns | Second Dispatcher assistant (manages +3 couriers) |
| 5 | 11 x 11 x 9 | + banner, + 1 bell | KPI trends, priority rules per item |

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

## Courier Lodge

| Level | Footprint | Required blocks | Couriers housed |
| --- | --- | --- | --- |
| 1 | 7 x 9 x 6 | hut block, 2 beds | 2 |
| 2 | 9 x 9 x 7 | + 2 beds | 4 |
| 3 | 9 x 11 x 8 | + 2 beds, 1 smoker | 6 |
| 4 | 11 x 11 x 9 | + 2 beds | 8 |
| 5 | 11 x 13 x 10 | + 2 beds | 10 |

Native Courier's Huts stay available; a player can mix both.
