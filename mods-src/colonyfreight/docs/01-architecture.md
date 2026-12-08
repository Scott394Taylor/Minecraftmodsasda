# 01 — Architecture

Colony Freight (mod id `colonyfreight`) is an addon. It was not named "Colony Logistics" because a third-party
addon called "Create: Colony Logistics" already exists and the names would be easy to confuse.

## 1. Principles

1. **MineColonies owns every request and every item.** Colony Freight observes, classifies and orders; in later
   phases it adds its own buildings and couriers that resolve requests through MineColonies' resolver API.
2. **No Mixins, no reflection** (MineColonies AGENTS.md). Every MineColonies call is listed in docs/00 section 10.
3. **Server-authoritative.** All logic runs on the server thread inside a tick budget.
4. **Reversible.** Per-colony "vanilla" mode, global config switch, and removing the jar all leave a working colony.

## 2. Data flow (Phase 1)

```mermaid
flowchart LR
    subgraph MineColonies
      R[Citizen / builder / crafter request] --> RM[Request manager]
      RM -->|resolver ranking| WR[Warehouse item resolver]
      WR -->|follow-up Delivery| DR[DeliverymenRequestResolver]
      H[Hut output] -->|Pickup| DR
      DR -->|append token| Q[(Warehouse request queue)]
      Q -->|idle courier scores queue| C[Courier own queue]
      C --> D[Deliver / pick up]
    end
    subgraph Colony Freight
      S[Scheduler: tick budget] --> SC[DispatchService.scan]
      Q -. read .-> SC
      C -. read .-> SC
      SC --> CL[PriorityRules.classify]
      CL --> AG[AgingModel]
      AG --> B[TaskBoard + KPIs]
      AG --> P[QueuePlanner]
      P -->|reorder head, boost Critical| Q
      B --> EV[NeoForge events / API / commands]
    end
```

## 3. Data flow with Phase 2 assignment, and the target for Phases 3-5

```mermaid
flowchart LR
    Q[(Warehouse request queue)] --> B[Batcher: same destination, backhaul, loops, waves]
    B --> S[Solver: greedy + swaps over the assignment score]
    S -->|move tokens| CQ[Each courier's own MineColonies queue]
    CQ --> AI[MineColonies courier AI, unchanged]
    S -->|rest, Phase 1 order| Q
    CQ -->|resting courier / vanilla mode: unstarted tasks| Q
    DC[Distribution Center zones, Phase 3] -->|replenishment Stack request| DP[Depot forward stock, Phase 4]
    DP -->|DepotRequestResolver, priority 151| HUTS[Huts in the same district]
    FD[Freight Dock, Phase 5] -->|put-away| DC
    NAT[Nations caravans] --> FD
```

Phase 2 keeps every task inside MineColonies' request system: it only moves tokens between the Warehouse queue
and couriers' own queues, as MineColonies itself does. Vanilla toggle: the next scan hands every task the
Dispatcher queued and the courier has not started back to the Warehouse queue; started tasks finish normally.
Removing the jar: couriers simply work through the tasks already in their queues.

## 4. Packages

| Package | Phase 1 content |
| --- | --- |
| `api` | `IColonyFreightApi` (v1), `IPriorityRule`, `FreightTaskView`, events `FreightTaskEvent.Created/Assigned/Completed/Failed` |
| `dispatch` | Pure Java, unit tested: `KpiDays`, `KpiReport`, `BoardFilter` (Phase 6), `RouteMetric` (Phase 5), `PriorityClass`, `AgingModel`, `PriorityRules`, `DispatcherProfile`, `QueuePlanner`, `TaskBoard`, `KpiWindow`, `NativePickModel` |
| `core` | `DispatchService` (the only class touching MineColonies queues), `FreightScheduler`, `FreightState`, `FreightActions` (player changes shared by commands and the tab), `FreightText` |
| `data` | `FreightSavedData` (versioned, migrations), `ColonyFreightData`, `PriorityRulesLoader` (datapack) |
| `config` | `FreightConfig` (server config) |
| `command` | `/colonyfreight` |
| `integration` | `CompatDetector`; Phase 5 `Companions` (IMC links, docs/07 "Companion protocol") and the pure `CrewAffinityProvider` |
| `courier` | `Specialization` (roles), `CourierQueues` (Phase 2) |
| `ui`, `net` | Warehouse Dispatch tab: `DispatchModules` (adds the view-only module), `DispatchModuleView`, `WindowDispatch`; payloads and `DispatchViewService` (Phase 2, docs/09 Q2). Phase 6: `NetworkMapPane`, `FreightViews` (KPI, Rules, Zones, Map pages; ETA), `RuleActions`; hut Deliveries tab `HutDeliveriesModules`, `HutDeliveriesModuleView`, `WindowHutDeliveries`, `HutViewService` and its payloads |
| `storage` | Phase 3, pure Java: `PlannedDemand` (Phase 5), `Zone`, `ReservationBook`, `Ledger`, `Abc`, `StockFlow`, `StockAdvice`; MineColonies side in `core.StockService` |
| `network` | Phase 4-6, pure Java: `TrafficMap`, `MapProjection` (Phase 6), `DockPlanner` (Phase 5), `Box`, `DistrictPlanner` (boxes + k-means), `DemandStats`, `Replenishment`, `ForwardStockPlanner`, `RunLengthModel` (benchmark model); MineColonies side in `core.DistrictService`, `core.DepotService` |
| `building` | Phase 4 Depot: `FreightBuildings` (registries), `BlockHutDepot`, `BuildingDepot`, `DepotModules`, `DepotModule` (forward stock, orders, resolver), `DepotRequestResolver` + factory; window `ui.WindowDepot` / `ui.DepotModuleView`; commands `command.NetworkCommands`. Phase 5 Freight Dock: `BlockHutFreightDock`, `BuildingFreightDock`, `DockModules`, `DockModule` (staging + put-away); `core.DockService` (receiving); window `ui.WindowDock` / `ui.DockModuleView`; commands `command.DockCommands` |
| `mixin` | Intentionally empty |

## 5. Persistence

`<world>/data/colonyfreight.dat`, `{schema, colonies: {"<dim>|<id>": {...}}}`. Per colony: vanilla toggle,
Dispatcher citizen id, player priority rules (hut/item/building), board records (id, first seen, kind, class,
reason) so aging survives restarts, KPI samples, and (Phase 4) player district boxes and automatic district
centres. Each Depot's own settings (stock rules, excluded items, auto on/off, measured lead time) are saved in
the Depot building by MineColonies, through its module (`DepotModule#serializeNBT`). `FreightSavedData.migrate` upgrades step by step; unknown or
broken colony entries are reset with a log line, never crash the load. Since 0.6.2 the file also holds `clock`, the
sun clock all days are counted on (`dispatch/FreightClock`, D34); an older save starts a new one, older builds ignore it.

## 6. Public API roadmap

v1 (now): priority rules, board view, dispatch state, task events. Added later without breaking v1: task type
registry, scoring terms, storage zone categories, external storage providers (Create/AE2/RS bridges), network
stock query (on-hand / reserved / available), stockout, overflow and discrepancy events.

## 7. Phase 5 data flow

- **Inbound freight**: a caravan mod (over IMC), the API (`IColonyFreightApi#receiveFreight`) or
  `/colonyfreight dock receive` calls `DockService.receive(colony, cargo, source)`. It fills the colony's Docks
  (`DockPlanner.receivingOrder`), logs `IN` ledger lines, notes the arrival on the Dock and returns what did not fit;
  the caller keeps its own fallback for that.
- **Put-away**: `DockModule` (a ticking building module) sees staged items and asks MineColonies for a pickup.
  `DispatchService` shows that pickup on the board as `PUT_AWAY` (High when the Dock is `dockUrgentFill` full)
  and assigns it like any other pickup.
- **Scoring**: `DispatchService` builds the `AssignmentScorer` with `Companions.routeMetric(colony)` and
  `Companions.crew(colony)`; `StockService` adds `Companions.plannedDemand(colony)` to ABC and dead-stock counts.

## 8. Phase 6 data flow

- Every scan (both modes) `DispatchService.sampleKpis` adds courier awake/busy ticks and distance, the backlog
  snapshot and new stockouts to `ColonyFreightData.kpiDays`; finished deliveries add stacks; `StockService` adds
  Warehouse fill and count discrepancies. `kpiDays` (8 days) and pinned task ids are saved with the colony.
- The Dispatch tab's view payload carries every page; `FreightViews` builds the KPI, Rules, Zones and Map pages.
  Buttons come back as `DispatchActionPayload` actions (pin, cancel, reassign, rule and zone actions).
- A hut's Deliveries tab sends `RequestHutViewPayload`; `HutViewService` answers with `HutViewPayload` lines.
