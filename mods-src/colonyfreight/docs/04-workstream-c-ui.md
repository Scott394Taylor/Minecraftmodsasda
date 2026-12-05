# 04 — Workstream C: player tools and UI

## Phase 2 (implemented): Dispatch tab in the Warehouse window

Scott's answer to Q2: the Dispatch Center is a function of the Warehouse window. The tab (header, Tasks,
Couriers and Dispatcher pages) is described in docs/03 section 1.1. It covers mode, Dispatcher seat, courier
roles, the task board, the lead-time summary and (Phase 3) a Stock page; priority rules stay command-only until the Priority Rules
editor (Phase 6).

## Phases 1-2 (implemented): commands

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

## Phase 6 (design): more BlockUI windows

Built with BlockUI XML like the native windows, reached from the Warehouse's Dispatch tab.

- **Dispatch tab additions**: filters, ETA, manual reassign, pin (+500 effective priority), cancel (cancels the
  MineColonies request through `updateRequestState`); Couriers page adds current batch, utilization and distance
  today.
- **Network Map**: districts, depots, Distribution Center, dock, route heat lines; hazard overlay from Colony Minds.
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
