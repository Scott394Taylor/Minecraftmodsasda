# 08 — Roadmap, benchmark and tests

## Phases and exit criteria

| Phase | Scope | Exit criteria |
| --- | --- | --- |
| 0 | Ground truth (docs/00) | Done: every MineColonies class used is cited with a path; extension points ranked |
| **1 (this PR)** | Task board, Dispatcher seat, priority classes + aging, player rules, datapack defaults, vanilla toggle, KPIs (lead time), API v1 + events, commands | CI green (build + 32 JUnit tests). **Still open:** in-game check in Scott's world: board matches the Warehouse window's request list; `mode vanilla` stops reordering; removing the jar leaves the colony working; scan time < 200 microseconds |
| **2 (this PR)** | Dispatcher assigns batches to MineColonies' own couriers, courier roles (Runner, Hauler, Collector), batching, backhaul, pickup loops, large-order waves, assignment score + greedy/swap solver, Critical rush-in, hand-back for resting couriers and vanilla mode. Plus the **Dispatch tab in the Warehouse window** (Scott, Q2; pulled forward from Phase 6) | CI green (build + JUnit). **Still open:** in game, Critical work goes next regardless of distance; `mode vanilla` mid-batch hands back unstarted tasks and every request still resolves; no FAILED spike at night; the Dispatch tab shows the same tasks as the Warehouse's request tab and its buttons work |
| **3 (this PR)** | Stock reservations per rack (no two couriers sent for the same stack), rack zones (`/colonyfreight zone`), ABC velocity classes, storage advice (overflow, misplaced, fast movers, dead stock), movement ledger, daily cycle count with discrepancy events, Stock page in the Dispatch tab (no new buildings: Q2/Q8) | CI green (build + JUnit, incl. `ReservationBookTest`). **Still open:** in game, two deliveries from one rack never exceed its stock; a stack taken by hand shows up as "left without a courier task" the next day; the Stock page matches the racks |
| **4 (this PR)** | Districts (auto k-means + player boxes by command), Depot building with 5 generated blueprint levels, forward stock (player and automatic rules), replenishment through normal MineColonies requests, Depot tab, district/depot commands | CI green (build + JUnit + blueprint check). Benchmark: met **in a model** (`RunLengthModel`, docs/02 3.1): 300.3 -> 178.1 blocks per stack (41%) for neighbourhoods 150 blocks out, 61.7 -> 45.9 (26%) at 30 blocks. **Still open:** the Depot replenishment GameTest (needs a running game); in game, the build tool lists and places the Depot; a hut in a Depot's district is served from the Depot; a Depot below min orders exactly one restock |
| **5 (this PR)** | Freight Dock building (5 generated blueprint levels, staging, put-away through MineColonies pickups, Dock tab, `dock` commands, API `receiveFreight`); companion links over IMC (route costs, crew pairing with native spouse fallback, planned demand, `freight_dock` for caravans); pack animals / carts research (Q7: not built, docs/03 section 9) | CI green (build + JUnit + blueprint check). Each companion optional: met, Colony Freight runs with none (all links optional, `CompatDetector` only logs). **Still open:** caravan freight staged and put away **in game**: needs a companion to send caravans through `freight_dock` (docs/07) or a test with `/colonyfreight dock receive`; the build tool places the Dock; a Dock pickup is assigned and the Dock empties into the Warehouse |
| **6 (two PRs)** | **6a (this PR):** the rest of the Dispatch tab (board filter, pin, reassign, cancel, ETA; KPIs, Rules, Zones and Network Map pages), all 9 KPIs with 7-day history, the hut Deliveries tab, `/colonyfreight kpi`, balance review (docs/10). **6b (next PR):** benchmark harness and GameTests on GitHub Actions (Scott chose GitHub for long runs, 2026-12-05) | 6a: CI green (build + JUnit). 6b: benchmark report with real numbers |

## Benchmark harness (Phase 6, design)

- Fixed seed, superflat world, a colony placed from a saved Structurize scan: Town Hall, Warehouse L3, 8 Courier's
  Huts, 60 citizens, builder + 6 crafters + cook + farms + mines.
- Workload: builder upgrading a large building (includes a 2000+ block order), crafter chains, daily food.
- Run 10 in-game days with `mode vanilla`, then the same save with `mode dispatch`. Record: mean and p90 lead time
  (`KpiWindow`), courier distance per stack, stockouts (requests reaching the player), tick cost (scan nanos +
  server MSPT).
- Target: >= 30% lower mean lead time, no tick-cost increase beyond the 1 ms budget. Real numbers are reported
  even if the target is missed. Phase 1 alone is **not expected** to reach 30% (docs/03 3.1); Phase 2 is the first phase that could.

## GameTests (Phase 6b, running on GitHub Actions)

The in-game tests live in `src/gametest` (never shipped in the mod jar) and run on a NeoForge GameTest server with
MineColonies 1.1.1420 and its required libraries (`gradle runGameTestServer`, CI job "In-game tests"). Each test builds a
real colony from the Colonial style pack far from the test area: town hall, Warehouse, courier huts and consumer huts,
then citizens and couriers. A headless server has no players, so the harness registers a packet-dropping server player
as the colony's "important" player and force-loads the claim; MineColonies then keeps the colony ACTIVE
(Colony#updateState). Runs use `/tick sprint` speed.

Implemented so far: **vanilla toggle round trip** (`toggleRoundTrip`): 6 citizens, 2 couriers, 26 seeded orders over one
day in dispatch mode, switched to vanilla at +3000 ticks and back at +6000; passes when every order is delivered. First
green run: 26/26 delivered, none failed.


| Test | Phase |
| --- | --- |
| Reservations: two couriers, one stack, no double allocation | 3 |
| Preemption: Critical task interrupts a Hauler, items return to reserved, count unchanged | 2 |
| Vanilla toggle round trip: dispatch -> vanilla -> dispatch with open tasks; every request still resolves | 1/2 |
| Addon removal: save, remove jar, load; all items in racks or courier inventories, colony ticks | 1/2 |
| Depot replenishment: stock below reorder point creates exactly one replenishment task of the right size | 4 |
| Dock put-away: received freight creates one pickup, couriers move all of it to the Warehouse, ledger shows IN lines | 5 |
| KPI sampling: utilization and distance counters grow while couriers work; vanilla mode records them too | 6 |

JUnit tests cover all pure logic: Phase 1 `AgingModelTest`, `PriorityRulesTest`, `DispatcherProfileTest`,
`QueuePlannerTest` (including the native pick formula example), `TaskBoardTest`, `KpiWindowTest`; Phase 2
`BatcherTest`, `AssignmentScorerTest` (docs worked example), `SolverTest`; Phase 5 `CrewPairingTest`,
`RouteMetricTest`, `PlannedDemandTest`, `DockPlannerTest`; Phase 6 `KpiReportTest`, `BoardFilterTest`, `NetworkMapTest`.
