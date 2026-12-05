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

## 3. Target data flow (Phases 2-5)

```mermaid
flowchart LR
    REQ[MineColonies request] --> RM[Request manager]
    RM -->|higher-priority resolver when enabled| FR[Freight resolver at Distribution Center]
    RM -->|otherwise| NAT[Native Warehouse + couriers]
    FR --> TB[Task board]
    TB --> DS[Dispatcher solver: greedy + local improvement]
    DS --> BT[Batches by district and corridor, backhaul]
    BT --> LC[Lodge couriers: Runner / Hauler / Collector / Stocker]
    BT --> DK[Depot Keeper: local runs]
    DC[Distribution Center zones] -->|replenishment| DP[Depot forward stock]
    DP --> DK
    FD[Freight Dock] -->|put-away| DC
    NAT2[Nations caravans] --> FD
```

Vanilla toggle in Phases 2+: the Freight resolver's `canResolveRequest` returns false and its open requests are
handed back with `reassignRequest`, so MineColonies' own resolvers take them; items held by Lodge couriers are
dumped into the Distribution Center (which is still a MineColonies Warehouse). Native Courier's Huts keep working
throughout.

## 4. Packages

| Package | Phase 1 content |
| --- | --- |
| `api` | `IColonyFreightApi` (v1), `IPriorityRule`, `FreightTaskView`, events `FreightTaskEvent.Created/Assigned/Completed/Failed` |
| `dispatch` | Pure Java, unit tested: `PriorityClass`, `AgingModel`, `PriorityRules`, `DispatcherProfile`, `QueuePlanner`, `TaskBoard`, `KpiWindow`, `NativePickModel` |
| `core` | `DispatchService` (the only class touching MineColonies queues), `FreightScheduler`, `FreightState` |
| `data` | `FreightSavedData` (versioned, migrations), `ColonyFreightData`, `PriorityRulesLoader` (datapack) |
| `config` | `FreightConfig` (server config) |
| `command` | `/colonyfreight` |
| `integration` | `CompatDetector`, narrow companion interfaces `RouteCostProvider`, `CrewAffinityProvider`, `PlannedDemandSource` |
| `network`, `storage`, `courier`, `building`, `ui`, `net` | Package docs only; filled in Phases 2-6 |
| `mixin` | Intentionally empty |

## 5. Persistence

`<world>/data/colonyfreight.dat`, `{schema, colonies: {"<dim>|<id>": {...}}}`. Per colony: vanilla toggle,
Dispatcher citizen id, player priority rules (hut/item/building), board records (id, first seen, kind, class,
reason) so aging survives restarts, KPI samples. `FreightSavedData.migrate` upgrades step by step; unknown or
broken colony entries are reset with a log line, never crash the load.

## 6. Public API roadmap

v1 (now): priority rules, board view, dispatch state, task events. Added later without breaking v1: task type
registry, scoring terms, storage zone categories, external storage providers (Create/AE2/RS bridges), network
stock query (on-hand / reserved / available), stockout, overflow and discrepancy events.
