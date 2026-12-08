# 04 — Workstream C: player tools and UI

## Phase 2 (implemented): Dispatch tab in the Warehouse window

Scott's answer to Q2: the Dispatch Center is a function of the Warehouse window. The tab (header, Tasks,
Couriers and Dispatcher pages) is described in docs/03 section 1.1. It covers mode, Dispatcher seat, courier
roles, the task board, the lead-time summary and (Phase 3) a Stock page; Phase 6 adds KPIs, Rules, Zones and Map pages
(below).

## Phase 4 (implemented): Depot window

The Depot uses MineColonies' standard hut window (`EmptyView`) with one Colony Freight tab, "Depot"
(`ui/WindowDepot`, `gui/depot.xml`): district, whether this Depot is the active one, automatic stock on/off, lead
time, and one line per stocked item (min, max, on hand, in transit, state: stocked /
order placed / order on the way / low, the Warehouse has none; marked urgent when below half of min). It is
read-only and redraws every second from the building data MineColonies syncs; changes go through
`/colonyfreight depot ...`. The Dispatch tab's Stock page lists districts and Depots too.

## Phase 5 (implemented): Freight Dock window

The Freight Dock also uses the standard hut window with one tab, "Freight Dock" (`ui/WindowDock`, `gui/dock.xml`):
rack slots used of total (marked nearly full at `dockUrgentFill`), how many items are staged and whether a
put-away pickup is open, the staged items (largest first, up to 24 lines), and the last 8 arrivals (how long ago,
from where, how many items, how many did not fit). Read-only, redrawn every second.

## Phases 1-6 (implemented): commands

All commands act on the colony you stand in. Viewing needs MineColonies' ACCESS_HUTS permission; changing needs
MANAGE_HUTS.

| Command | What it does |
| --- | --- |
| `/colonyfreight status` | Mode, Dispatcher and what their skills buy, backlog by class, lead-time KPIs for 1 and 7 days, last scan cost |
| `/colonyfreight board [n]` | Top n tasks: class, type, item, destination, courier or "waiting", wait time, effective priority, reason |
| `/colonyfreight mode dispatch` / `mode vanilla` | Per-colony toggle back to native courier behaviour (keeps all data) |
| `/colonyfreight dispatcher candidates` / `set <citizenId>` / `clear` | Seat a Dispatcher |
| `/colonyfreight rule hut <x y z> <class or default>` | Priority rule for one hut |
| `/colonyfreight rule building <id> <class or default>` | e.g. `minecolonies:builder high` |
| `/colonyfreight rule item <id> <class or default>` | e.g. `minecraft:torch high` |
| `/colonyfreight rule list` | Show your rules |
| `/colonyfreight couriers` | Courier roster: role, tasks queued, deliveries per trip, working/resting/asleep (Phase 2) |
| `/colonyfreight courier <citizenId> runner/hauler/collector/generalist` | Set a courier's role (Phase 2) |
| `/colonyfreight zone <zone>` / `zone clear` / `zone list` | Tag the Warehouse rack you look at with a zone (Phase 3) |
| `/colonyfreight stock` | Fill, ABC counts, storage advice, over-reserved racks (Phase 3) |
| `/colonyfreight count` | Recent daily cycle-count findings (Phase 3) |
| `/colonyfreight ledger [n]` | Last n logged movements (Phase 3) |
| `/colonyfreight district list` / `here` / `rebuild` | Districts with their huts and active Depot; the district you stand in; rebuild now (Phase 4) |
| `/colonyfreight district set <name> <corner> <corner>` / `remove <name>` | Add a box to a player district / remove the district (Phase 4) |
| `/colonyfreight depot info` | The Depot you look at (or the nearest within 24 blocks): district, active or not, stock lines (Phase 4) |
| `/colonyfreight depot stock <min> <max>` / `unstock` / `include` | Stock rule for the item in your main hand; keep it out of / allow it back into automatic stock (Phase 4) |
| `/colonyfreight depot auto on` / `off` | Automatic forward stock for that Depot (Phase 4) |
| `/colonyfreight dock info` | Every Freight Dock of the colony: slots, staged items, put-away state, recent arrivals, and which companion links are live (Phase 5) |
| `/colonyfreight dock receive` | Hands the stack in your main hand to the Docks as inbound freight (source "player"), the same path a caravan uses; what does not fit stays in your hand. Needs hut-management permission (Phase 5) |
| `/colonyfreight kpi` | The KPI table: today's value and a 7-day bar chart per KPI (Phase 6) |

## Phase 6 (implemented): the rest of the Dispatch tab, KPIs and the hut Deliveries tab

All windows are BlockUI XML like MineColonies' own, with values computed on the server and sent with the
Dispatch tab's view payload (refreshed every 2 s while open). Every button is checked again on the server
against MANAGE_HUTS.

The Dispatch tab now has eight pages in two rows:

| Page | What it shows and does |
| --- | --- |
| Tasks | Filter button (all, Critical, High, Normal, Low, deliveries, pickups). Each task shows who has it, how long it waited and an **ETA**: the median lead time of finished tasks of its class in the last 7 days (in its district when the district has 5 or more), minus the wait so far. Buttons: **+ pin** (+`pinBonus` 500 effective priority until the task is done; `*` = pinned), **> reassign** (moves a task nobody started to the next courier of that Warehouse, by citizen id, right behind its current task; dispatch mode only), **x cancel** (two clicks within 3 s; cancels the hut's request the task belongs to, like MineColonies' clipboard cancel, which only allows top-level requests) |
| Couriers | As before, plus today's utilization (busy ticks / awake ticks) and blocks walked |
| Dispatcher, Stock | Unchanged |
| KPIs | The KPI table below: today's value and a 7-day bar chart drawn with text bars |
| Rules | Player priority rules (the first button cycles Critical, High, Normal, Low; x removes) and Depot stock rules (-16 / +16 change min and max; x removes the player's rule). "Add High rule for held item" adds an item rule. Hut and building rules are still added by command |
| Zones | Racks with a zone (x clears it) and the ABC speed class of every item the stock read saw. Zones are still set by looking at a rack (`/colonyfreight zone`) |
| Map | Network Map: player district boxes, huts as dots in their district colour, the Warehouse (black), Depots (blue), Freight Docks (brown), and the 40 busiest delivery routes of the last 7 days from the ledger (red, 1-3 px by traffic) |

KPI definitions (`dispatch/KpiReport`, `dispatch/KpiDays`; days follow the sun, so a slept night starts a new day, D34):

| KPI | Definition |
| --- | --- |
| Lead time mean / p90 | Ticks from the board first seeing a task to it finishing, over tasks finished that day; p90 nearest-rank |
| On time | Finished tasks with lead time at or under the class target / finished tasks. Targets `onTimeTargetSeconds`: Critical 30 s, High 120 s, Normal 300 s, Low 1200 s |
| Backlog | Open tasks, last snapshot of the day |
| Courier utilization | Ticks couriers had work queued / ticks they were awake, sampled every scan |
| Blocks per stack | Courier distance / delivered stacks. Distance is the straight line between position samples (one per scan), so it undercounts winding paths; a jump faster than `courierMaxBlocksPerTick` (0.6) is a teleport and ignored |
| Stockouts | Requests newly handed to MineColonies' player resolver (the red "you must provide this" requests) |
| Warehouse fill | Used / total Warehouse rack slots at the last stock read of the day |
| Count discrepancies | Sum of absolute unexplained changes found by the daily count |

Worked example (unit test `KpiReportTest#leadTimesAndOnTimeRatePerDay`): three tasks finish today with lead times
2000, 3000 and 4000 ticks (High, High, Normal). Mean = 3000 ticks = 150 s; p90 = sorted[ceil(0.9 x 3) - 1] =
4000 ticks = 200 s; on time = 2 of 3 (2000 <= 2400 for High, 3000 > 2400 late, 4000 <= 6000 for Normal) = 66.7%.

`/colonyfreight kpi` prints the same table in chat.

**Hut window addition: the Deliveries tab.** Every building type except the Warehouse gets a view-only
"Deliveries" tab (same pattern as the Dispatch tab, one shared module producer, nothing saved). It shows the
hut's district, the expected wait for a new request of each class (median lead time of the last 7 days in its
district, colony-wide when the district has fewer than 5), and its open courier tasks with wait, ETA and courier.

Not done in Phase 6 (docs/09 D23-D27): hazard overlay on the map (Colony Minds has no hazard API yet), picking a
specific courier when reassigning, editing hut or building rules and zones in the window, and 7-day history per
courier.

## Phase 6 design (kept for reference)

Built with BlockUI XML like the native windows, reached from the Warehouse's Dispatch tab.

- **Dispatch tab additions**: filters, ETA, manual reassign, pin (+500 effective priority), cancel (cancels the
  MineColonies request through `updateRequestState`); Couriers page adds current batch, utilization and distance
  today.
- **Network Map**: districts, depots, Distribution Center, Freight Docks, route heat lines; hazard overlay from Colony Minds.
- **Stock Rules**, **Zones and Slotting**, **Priority Rules editor**.
- **KPI panel** with 7-day trends:

| KPI | Definition |
| --- | --- |
| Mean / p90 lead time | Ticks from task first seen to finished; p90 nearest-rank (`KpiWindow`). Implemented |
| On-time rate | Share finished within target per class (defaults Critical 30 s, High 120 s, Normal 300 s, Low 1200 s) |
| Backlog by class | Open tasks per class. Implemented |
| Courier utilization | Ticks with a non-empty task queue / ticks awake |
| Distance per delivered stack | Blocks walked by couriers / stacks delivered |
| Stockouts per day | Requests that fell to the player (red gear) per in-game day |
| Warehouse fill % | Used slots / total slots |
| Cycle count discrepancies | Sum of absolute discrepancies per day |

- **Hut window addition**: expected lead time for the hut's open requests = p50 lead time of its district and class.

Network: one request/response payload per window plus incremental updates while it is open; every edit is checked
server-side against colony permissions before it is applied.
