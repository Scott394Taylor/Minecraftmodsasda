# 02 — Workstream A: network structure and storage (Phases 3-5)

Sections 1-3 (Depots, districts, forward stock) are implemented in Phase 4. Sections 4-8 (storage inside the
Distribution Center) are implemented in Phase 3. Section 9 (Freight Dock) is implemented in Phase 5.

## 1. Tiers

| Tier | Building | How it is built |
| --- | --- | --- |
| Central | Distribution Center | **The MineColonies Warehouse itself** (Scott, docs/09 Q2). It stays a MineColonies `BuildingWareHouse`; Colony Freight adds a "Dispatch" tab to its window and, in Phase 3, zone markers. No companion hut. Reason: replacing the Warehouse class would need Mixins, and every other addon (and MineColonies' own resolvers) looks for `IWareHouse`. |
| District | Depot | **Implemented (Phase 4).** New building `colonyfreight:depot` (hut block `colonyfreight:blockhutdepot`), registered in MineColonies' building registry, levels 1-5, blueprints in the "Colony Freight" style pack (docs/05). One active Depot per district |
| Building | Input/output buffers | MineColonies' existing hut inventories; Colony Freight only reads pickup thresholds |
| Edge | Freight Dock | **Implemented (Phase 5).** New building `colonyfreight:freightdock` (hut block `colonyfreight:blockhutfreightdock`), levels 1-5, 4 to 26 racks. Placed anywhere (no 32-block rule: MineColonies has no placement hook, docs/09 D15) |
| Player | Postbox | Unchanged |

### 1.1 How the Depot is built into MineColonies (implemented)

- **Not a Warehouse subclass.** MineColonies' Warehouse block entity type only accepts the Warehouse hut block and
  its resolver casts to `TileEntityWareHouse` (docs/00 section 11), so a second Warehouse-like class would need
  Mixins. The Depot is a plain `AbstractBuilding` with its own hut block and its own block entity type
  (`TileEntityColonyBuilding` has a public constructor that takes a type).
- **Racks are MineColonies racks.** Any rack inside the Depot's blueprint is registered as a container by
  MineColonies itself (`AbstractBuildingContainer#registerBlockPosition`), so couriers load and unload them natively.
- **No worker.** The spec's Depot Keeper is not built (docs/09 D13): couriers fill and empty the Depot.
- **Serving huts:** the Depot's module creates one request resolver, `DepotRequestResolver`. MineColonies'
  `RequestHandler` tries resolvers by priority; the Depot's is 151, one above the Warehouse's 150. It accepts a
  request only when all of these hold: the requester is in the Depot's district; the requester is not a Warehouse
  or a Depot; the Depot is built and is the district's active Depot; the request is a normal deliverable (not a
  "concrete" or "non-exhaustive" one, which stay with the Warehouse's special resolvers); and the Depot's racks hold
  the **whole** requested count. Then it creates one Delivery per rack stack from the Depot rack to the hut, exactly
  as the Warehouse resolver does. In every other case the Warehouse resolver gets the request as before.
- **Restocking:** the Depot asks for items with a normal MineColonies `Stack` request (section 3). The Warehouse
  resolver answers it and couriers deliver it. The Dispatcher shows these as "replenishment" tasks.
- **Removing the mod:** see docs/07 R19 (deconstruct Depots first).

## 2. Districts (implemented)

`network/DistrictPlanner` (pure Java, unit tested):

- Buildings inside a player box belong to that box's district.
- All other buildings are clustered with k-means on x/z: k = ceil(buildings / `hutsPerDistrict`) (default 12),
  seeds = buildings farthest apart, at most `kMeansIterations` (8) rounds.
- A position outside every box belongs to the nearest automatic district centre (or, when there are no automatic
  districts, the nearest player district).
- Automatic districts are called D1, D2, ... and keep their name while their centre moves less than
  `districtMatchRadius` (64) blocks between rebuilds, so a Depot's district does not change name when one hut is added.
- Rebuilt every `districtRecomputeTicks` (5 minutes) and at once after a player change. Player boxes and the
  automatic centres are saved with the colony's Colony Freight data.

The player draws districts with a command instead of a wand item (the mod still ships no tool item):
`/colonyfreight district set <name> <corner> <corner>` adds a box (two corners, like MineColonies' area tools; up to
16 boxes per district), `district remove <name>`, `district list`, `district here`, `district rebuild`.

Deviation from the first design: "one Depot per district" is not enforced at placement (MineColonies has no hook
there). Instead only one Depot per district is **active**: the highest level, ties to the lowest position. Any
other Depot in the district says so in its tab and neither serves nor restocks.

## 3. Forward stock and replenishment (implemented)

Per Depot, per item: min `m`, max `M`, district demand `d` and its spread `sigma_d` (items per day over the last
`demandDays` = 3 days of the ledger, deliveries to huts of the district from any source), lead time `L` in days
(measured per Depot, 0.25 until the first order has arrived), safety factor `z` = 1.0.

```
reorderPoint = d * L + z * sqrt(L) * sigma_d
trigger when onHand + inTransit <= max(m, reorderPoint)
orderQty     = M - (onHand + inTransit), rounded up to whole stacks
```

Worked example (unit test `ReplenishmentTest#docsWorkedExample`): planks at Depot East, d = 256/day,
sigma_d = 64, L = 0.25 day, m = 128, M = 640. reorderPoint = 64 + 1.0 * 0.5 * 64 = 96, so the trigger is
max(128, 96) = 128. With 100 on hand and nothing in transit: orderQty = 640 - 100 = 540, rounded up to 9 stacks =
576 (the Depot may end 36 over max; `depotRoundUp=false` rounds down to 512).

Rules as built:

- **One order per item.** While an order for an item is open, no second one is placed ("in transit" is that
  order). An order is one MineColonies request; the Warehouse splits it into one courier delivery per rack stack.
- **Never more than the Warehouses hold.** The order is capped at the Warehouses' stock of the item; with none
  there the Depot waits ("low, the Warehouse has none"). So a Depot does not make crafters craft or ask the player.
- **Priority:** replenishment deliveries are Low on the task board; Normal while the Depot holds less than half of
  `m` (reason "Depot restock, running low"). Player priority rules for the Depot still win.
- **Where rules come from:** the player's (`/colonyfreight depot stock <min> <max>` with the item in hand, while
  looking at the Depot) and automatic ones (`ForwardStockPlanner`): items the district received at least
  `depotMinDaily` (16) of per day, most demanded first; M = demand over `depotCoverDays` (0.5 day) rounded up to
  stacks, m = M / 2; added while their stacks fit in `depotFillLimit` (75%) of the Depot's slots, at most
  `depotMaxAutoItems` (12). Worked example (`ForwardStockPlannerTest`): planks 256/day -> M 128, m 64; bread
  40/day -> M 64, m 32; dirt 5/day is skipped. `depot unstock` removes an item and keeps it out of automatic
  stock, `depot include` allows it again, `depot auto on|off` switches automatic stock for that Depot.
- **Reservations** (section 6) cover Depot racks too.
- Items are matched by item id (no enchantments or other components): forward stock is for bulk goods.

Limits, stated plainly:

- A new Depot has no automatic stock until the ledger has seen deliveries into its district (the ledger only logs
  deliveries Colony Freight has observed, docs/09 D12), so the first hours rely on player rules.
- Two requests arriving in the same moment can both be accepted against the same Depot stack, as with the
  Warehouse. The second courier then fails at the rack and MineColonies asks again; the Dispatcher's reservation
  hold (section 6) reduces this when a Dispatcher is seated.
- Lead time is measured from when the Depot first sees its order until the order is no longer open, in steps of
  `depotTicks` (10 s), and restarts after a server restart.

### 3.1 Benchmark model (Phase 4 exit check)

`network/RunLengthModel` + `RunLengthModelTest` compare blocks walked per delivered stack with and without
Depots. It is a model, not a game run (the in-game benchmark is Phase 6). Assumptions: a busy courier walks
from one drop straight to the next pickup, so a delivery from pickup P to hut H costs about 2 * dist(P, H);
70% of a district's stacks are in forward stock; deliveries into a district share the trip out in batches of 4;
one replenishment trip carries 9 stacks (a level 4 courier, docs/00).

| Layout (48 huts, 4 neighbourhoods of 12, each ~20 blocks across) | Warehouse only | With Depots | Saving |
| --- | --- | --- | --- |
| Neighbourhoods 150 blocks from the Warehouse | 300.3 blocks/stack | 178.1 blocks/stack | 41% |
| Neighbourhoods 30 blocks from the Warehouse | 61.7 blocks/stack | 45.9 blocks/stack | 26% (16 blocks) |

Reading: Depots pay off for neighbourhoods far from the Warehouse. Close to it the saving is a few blocks per
stack, which is unlikely to be worth a Depot.

## 4. Storage zones inside the Distribution Center (implemented)

Zones: Bulk, Pick, Tools and Equipment, Food, Crafting Intermediates, Overflow. The player looks at a Warehouse
rack and runs `/colonyfreight zone <zone>` (both halves of a double rack are tagged; `zone clear`, `zone list`).
A command instead of a wand item, so the mod ships no item or texture. Categories come from item tags in a
datapack (`data/<ns>/colonyfreight/zone_categories/*.json`); defaults: Food = `c:foods`, Tools = `c:tools` +
`c:armors`, Intermediates = `c:ingots`, `c:nuggets`, `c:dusts`, `c:gems`, `c:rods`.

**Limit (D11):** MineColonies chooses the rack when a courier puts items away (`dumpInventoryIntoWareHouse`) and
offers no hook, so zones cannot steer put-away without patching it. Zones therefore drive **advice** on the Stock
page: "N items sit outside the Food zone", "fast mover: move X into a Pick rack", "racks 90% full", "dead stock".
The player moves items, or uses MineColonies' own sort button (Warehouse level 3).

## 5. Slotting by velocity (ABC) (implemented as advice)

Picks per item over a rolling 3-day window; sort items by picks, descending. As the spec says: A = top 20% of
items, B = next 30%, C = the rest (by item count, rounded up, at least one item in A when any item was picked).

Worked example, 10 items with picks 400, 250, 120, 80, 50, 40, 30, 15, 10, 5 (total 1000): top 20% of items =
2 items = 650 picks (65%) -> A = {1, 2}; next 30% = items 3-5 = 250 picks -> B; items 6-10 -> C. A picks is one
finished delivery out of a Warehouse rack in the last `abcWindowDays` (3) days, from the ledger. A items with
nothing in a Pick-zone rack get a "move into a Pick rack" advice line (only once the player has tagged a Pick
rack). Automatic re-slot tasks are not possible without new courier task types (D11).

## 6. Reservations (implemented)

`available = onHand - reserved`, per (rack, item). Every Dispatcher pass rebuilds the reservations from the
deliveries already in **any** courier's queue (Dispatcher-assigned or picked natively) that start at a Warehouse
rack and are not being gathered yet. Items are matched with MineColonies' `ItemStorage`, the same check the
courier AI makes at the rack, and `onHand` is that rack's `getCount`.

- Planning: Warehouse deliveries are checked most urgent first; one is handed to a courier only if
  `available >= qty` after every earlier reservation. A short one stays in the Warehouse queue, shows "waiting for
  stock" on the board, and is sorted behind other work for `shortHoldTicks` (1200 = 1 minute, the rack may
  refill). After that it is left to MineColonies: a courier that picks it natively finds the rack short, the
  request fails and the Warehouse is asked again (docs/00 section 3). Colony Freight itself never sends two
  couriers for the same stack.
- Invariant: `reserved <= onHand` per rack and item. A break (couriers already sent for more than a rack holds,
  for example by native picks or a citizen taking items) is listed on the Stock page; nothing is deleted or
  moved to fix it.
- Released automatically: a finished, failed or handed-back delivery is no longer in a courier queue at the next
  pass.

Worked example: rack R holds 64 cobblestone. Courier Ana already has a queued delivery of 48 from R. A Critical
delivery of 32 from R: available = 64 - 48 = 16 < 32, so it is short and held. A Normal delivery of 16 from R:
16 <= 16, assigned. (JUnit `ReservationBookTest`.)

## 7. Overflow and dead stock (implemented as advice)

fill = used slots / total slots of the Warehouse racks. When fill > `overflowFill` (85%) the Stock page warns.
Dead stock = items in the racks with no picks in `deadStockDays` (7) in-game days; it is only reported once the
ledger has run that long. Consolidation tasks and disposal rules (designated chest, external storage, Colony
Nations trade export) need courier task types Colony Freight cannot create yet (D11). Nothing is ever voided.

## 8. Ledger and cycle counts (implemented)

Ledger: one entry per finished delivery (tick, item, qty, from, to, task id, courier id); `OUT` when it started at
a Warehouse rack, `MOVE` otherwise; plus `COUNT` adjustments. Ring buffer per colony, `ledgerMaxEntries` (5000)
and `ledgerMaxDays` (7), saved with the world. Pickups carry no item list in MineColonies, so they are not
logged; what they bring shows up in the count as "arrived" (D12). `/colonyfreight ledger [n]` lists entries.

Cycle count (D10): once per day (days follow the sun, D34) the server reads every Warehouse rack (no Stocker walks, so it needs all
racks loaded; otherwise it waits for the next stock read). Stock = rack contents + items couriers are carrying out
of the Warehouse right now (their ongoing deliveries), so a trip in progress never looks like a loss.

```
unexplained(item) = stockToday - stockYesterday + deliveredOut(item since yesterday's count)
```

Negative = items left the Warehouse without a courier task (a citizen or player took them); reported on the Stock
page and `/colonyfreight count`, logged as a `COUNT` entry and posted as `FreightStockEvent.Discrepancy`.
Positive = arrived without a logged task (pickups, crafters, players), listed for information. The starting point
is then reset to the counted stock; no items are added or removed.

Worked example: yesterday 1280 cobblestone, no logged deliveries, today 1216 -> -64 (one stack). With a logged
delivery of 64 in between -> 0. (JUnit `StockFlowTest`.)

## 9. Freight Dock (implemented, Phase 5)

The Dock is where freight from outside the colony lands: caravans from companion mods, items a player or another
mod hands over, or whatever hoppers and Create funnels push into its racks. It works like a big MineColonies Stash
with racks.

**Building.** Same pattern as the Depot (section 1.1): own hut block, own block entity type on
`TileEntityColonyBuilding`, `BuildingFreightDock` extends `AbstractBuilding`, no worker (docs/09 D18), one module
(`DockModule`, producer `colonyfreight_dock`) that is saved with the building and ticks with the colony.

**Receiving** (`core.DockService#receive`, server thread only):
1. Copies the cargo (the caller's stacks are never changed).
2. Orders the colony's Docks with `DockPlanner.receivingOrder`: built (level 1+) Docks with slots only, highest level
   first, then most free slots, then lowest position.
3. Inserts each stack rack by rack (`ItemHandlerHelper.insertItemStacked`, racks in loaded chunks only).
4. Writes one ledger line of kind `IN` per item and Dock (source = "colonytrade", a nation id, "player", ...). `IN`
   lines are not demand: districts and ABC ignore them.
5. Notes the arrival on the Dock (last 8 kept) and re-checks its put-away at once.
6. Returns what did not fit, or everything when there is no built Dock, `docksReceive` is off, or the call is not on
   the server thread. The caller keeps its own fallback (Colony Trade today puts caravan goods into the Warehouse
   and drops overflow at the town hall).

**Put-away** (`DockModule#update`, every `dockTicks` = 100 ticks):
1. Reads every rack and the hut (`getContainers()`): used slots, total slots, staged items per item.
2. Once per Dock (saved), raises its MineColonies pickup priority by 10, which clamps it to the maximum of 10, so
   pickups are due the same day (docs/00 section 12: at the default 5 a pickup of under 80 items waits up to 5
   days). The player can lower it again in the hut's settings; the Dock will not raise it a second time.
3. When items are staged and no pickup is open, calls `createPickupRequest(stagedItems, dockForcePickup)` like the
   Stash. A courier then empties the Dock into the Warehouse, as many trips as it takes.
4. The Dispatcher shows these pickups as **put away** (Normal) or **Dock full** (High, once `dockUrgentFill` = 75% of
   the Dock's slots are used), and assigns them like other pickups (pickup loops, backhaul).

**Outbound staging** (spec: "inbound and outbound caravan freight") is not built: no caravan mod in this repo asks
for staged outbound freight yet (docs/09 D19).

**Trade-contract quantities as planned demand.** A companion can send planned demand (item id to items per day,
docs/07). `storage.PlannedDemand#withPlanned` adds `ceil(perDay x days / 64)` picks (at least 1) per item to the
ledger's pick counts before ABC classes and dead-stock advice are computed, with `days` = the ABC window
(`abcWindowDays`) or the dead-stock window. 64 = one stack per pick, an assumption, not measured.
