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
| **6 (two PRs)** | **6a (this PR):** the rest of the Dispatch tab (board filter, pin, reassign, cancel, ETA; KPIs, Rules, Zones and Network Map pages), all 9 KPIs with 7-day history, the hut Deliveries tab, `/colonyfreight kpi`, balance review (docs/10). **6b (second PR):** benchmark harness and GameTests on GitHub Actions (Scott chose GitHub for long runs, 2026-12-05) | 6a: CI green (build + JUnit). 6b: benchmark report with real numbers: **done, target missed** (below); 5 GameTests green |

## Benchmark (Phase 6b): harness and results

### How it runs

GitHub Actions workflow `colonyfreight-bench.yml` (push with `[bench]`, `[bench-short]` = 1 day or `[bench-N]` = N days
in the commit message, or run it by hand). It runs four GameTest servers in parallel: vanilla and dispatch mode, each at
a normal and a heavy load, then `tools/bench_compare.py` writes one table per load. Reports are
`run/benchmark/bench-<mode>-<load>.json` and are also printed to the job log.

- Colony: built by the GameTest harness (`TestColony`), not from a saved scan (D28): town hall, Warehouse level 4
  (93 racks), 8 courier huts (level 1, so a courier carries 2 stacks per trip), 12 consumer huts (builder, bakery,
  blacksmith, sawmill, cookery, fletcher, dyer, glassblower, mechanic, composter, library, stonemason), 62 citizens.
  In dispatch mode the citizen with the best Intelligence + Adaptability is seated as Dispatcher.
- Workload (`Workload.java`, seed 6060, the same orders in both modes): Poisson arrivals per consumer hut between ticks
  1000 and 10000 of each day, random item out of 16 and size 8/16/32/64; on days 1, 4 and 7 the builder also orders
  30 stacks at once. **Normal load** 3 orders per hut per day (458 orders in 10 days), **heavy load** 6 (805 orders).
  Orders are MineColonies `Stack` requests that the hut's own inventory may not answer, so a courier always delivers.
- Fairness: the Warehouse is topped up to 6 stacks of every item each dawn; every citizen is fed every 2400 ticks;
  a hut empties its inventory when an order completes; sick citizens are cured at once (D29). Both modes get the same
  treatment. The run lasts 10 days plus 1 day with no new orders so late orders can finish.
- Measures: lead time = order created to COMPLETED (polled every 20 ticks), mean / median / p90, builder orders
  separately; courier distance (sampled every 20 ticks) per stack delivered; requests that reached the player
  (stockouts); server tick time and Colony Freight's own time per tick (`FreightScheduler.cost()`).
- A snapshot every quarter day (colony state, Warehouse queue, each courier's AI state, queue, inventory, illness)
  is kept in the report's `timeline`; it is how the illness stall and the queue imbalance below were found.

### Results (run 47591340961, commit a7b1adf, 2026-12-06)

| 10 in-game days, 62 citizens, 8 couriers | Normal: vanilla | Normal: dispatch | Heavy: vanilla | Heavy: dispatch |
| --- | --- | --- | --- | --- |
| Orders created / completed | 458 / 458 | 458 / 458 | 805 / 679 | 805 / 647 |
| Mean lead time | 248.6 s | 435.2 s (+75.1%) | 2,415.8 s | 2,435.3 s (+0.8%) |
| Median lead time | 136 s | 182.7 s (+34.3%) | 2,568.5 s | 2,499 s (-2.7%) |
| 90th percentile lead time | 875.3 s | 1,175.9 s (+34.3%) | 3,478 s | 3,921.4 s (+12.7%) |
| Builder order mean lead time | 157.4 s | 558.4 s (+254.8%) | 2,040.3 s | 2,245.1 s (+10.0%) |
| Courier blocks per stack | 270.2 | 278.9 (+3.2%) | 229.2 | 245.2 (+7.0%) |
| Stockouts (requests to the player) | 0 | 0 | 0 | 0 |
| Server tick, mean | 0.837 ms | 0.847 ms | 0.743 ms | 1.059 ms |
| Colony Freight per tick, mean / slowest | 0 / 2.0 ms | 0.005 / 13.1 ms | 0 / 2.0 ms | 0.008 / 19.3 ms |
| Ticks where Colony Freight passed its 1 ms budget | 2 | 136 | 2 | 636 |

Percentages are (dispatch - vanilla) / vanilla. Each mode ran on its own GitHub runner, so small tick-time
differences can come from the machine; the heavy-load server tick difference (+42.5%) is much larger than Colony
Freight's own measured time (0.008 ms per tick) and I cannot confirm its cause. A second heavy-load pair (run
47590171684) gave the same picture: 664 vs 638 orders completed, mean 2,732.8 s vs 2,736.8 s. Two earlier 1-day
trials gave dispatch -7.1% and +3.4% mean lead time against vanilla, so differences of a few percent are within
run-to-run noise (MineColonies' citizen AI is not deterministic even with the same orders).

**Verdict: the target (at least 30% lower mean lead time) is missed.** At normal load the Dispatcher makes mean lead
time 75% longer. At heavy load 8 level-1 couriers finish about 65 orders a day in either mode, below the 80 a day
that arrive, so both runs end with over 120 orders open and lead time is mostly backlog; `bench_compare.py` gives no
verdict when fewer than 95% of orders complete. The tick-cost target (stay within the 1 ms budget) is also missed on
single ticks (docs/06), though the mean stays far below it.

What the snapshots show (the first three are addressed in the follow-up below, the tick budget is not):
- **Queue imbalance.** The Dispatcher fills a courier's own queue up to `2 * maxParallel + backhaulMax` (6 here). One
  courier often holds 4-6 tasks while others hold 0-2 or stand idle, and a task in a busy courier's queue cannot move
  to an idle one. In vanilla mode a courier takes one trip's worth (up to 2 same-destination tasks) only when it is
  free, which is close to ideal for waiting time when couriers have spare capacity.
- **Work left in queues at night.** At dusk on day 5 (no builder order) 11 orders were open in dispatch mode, all in
  courier queues, against 2 in vanilla; they waited until morning.
- **Large orders are throttled.** Large-order waves keep at most 8 stacks of one order in flight, while vanilla lets
  all 8 couriers carry it; builder orders waited 3.5 times longer.
- **Tick budget.** The 1 ms budget is checked between colonies, so one Dispatcher pass can take longer (up to 19 ms
  here, docs/06).

### After the follow-up fix (run 47595006568, commit bc4274a, 3 runs per mode and load)

Changes: `assignment.fillAhead` false (a courier gets a new trip only when nothing waits in its own queue, docs/03
section 4) and `waveStacks` 8 to 16 (docs/10). The same code with the addon off gave mean lead times from 248.6 s to
353.4 s across three single runs at normal load, so each mode and load now runs 3 times (`[bench-x3]`) and the table shows the mean
of the 3 runs.

| 10 in-game days, 3 runs each | Normal: vanilla | Normal: dispatch | Heavy: vanilla | Heavy: dispatch |
| --- | --- | --- | --- | --- |
| Orders completed per run | 458, 458, 458 | 458, 458, 458 | 676, 654, 645 | 715, 684, 682 |
| Mean lead time, each run | 297.4, 215.5, 292.4 s | 298.6, 237.3, 261.6 s | 2,305.6, 2,659.9, 2,545.8 s | 2,363.0, 2,611.5, 2,726.6 s |
| Mean lead time, mean of runs | 268.4 s | 265.8 s (-1.0%) | 2,503.8 s | 2,567.0 s (+2.5%) |
| Median lead time | 144.8 s | 137.5 s (-5.0%) | 2,695.7 s | 2,515.7 s (-6.7%) |
| 90th percentile lead time | 882.6 s | 892.8 s (+1.2%) | 3,599.4 s | 4,409.1 s (+22.5%) |
| Builder order mean lead time | 184.3 s | 241.7 s (+31.2%) | 2,291.4 s | 977.9 s (-57.3%) |
| Courier blocks per stack | 271.8 | 269.4 (-0.9%) | 235.3 | 228.8 (-2.7%) |
| Colony Freight slowest tick, worst run | 3.1 ms | 13.9 ms | 2.0 ms | 40.8 ms |
| Ticks over the 1 ms budget, mean per run | 1.3 | 136.3 | 0.7 | 763.3 |

What changed against the first results:
- **Normal load:** dispatch went from 75% slower than vanilla (one run each) to level with it: -1.0% on the mean of 3
  runs, and the runs of the two modes overlap (215.5-297.4 s against 237.3-298.6 s), so there is no measurable
  difference either way. Builder orders are still slower in dispatch mode (+31.2%, against +254.8% before).
- **Heavy load:** every dispatch run completed more orders than every vanilla run (682-715 against 645-676, +5.4% on
  the means), and builder orders took less than half as long. Mean lead time has no verdict (under 95% of orders
  complete in both modes), and the 90th percentile is 22.5% worse: with more orders finished, the slowest ones wait
  longer.
- **Target (at least 30% lower mean lead time): still missed.** My reading, not measured: at normal load 8 couriers
  have spare time, and MineColonies' own couriers already take a task as soon as one is free, so most of the lead
  time is the walk itself, which assignment cannot shorten; gains would have to come from fewer trips (batching,
  backhaul) or from heavier load, where the Dispatcher does finish more work.
- **Tick budget: worse, still open (R4).** The slowest single Colony Freight tick reached 40.8 ms at heavy load. A
  Dispatcher pass is not split across ticks (docs/06); this is the next fix. (Done in 0.6.1, see below.)

### Tick budget, 0.6.1 (2026-12-07)

A Dispatcher pass is now spread over ticks in steps within the 1 ms budget (docs/06 has the design and the per-run
numbers). In short, with the final code (split plus step clock, 3 runs per load): 94-99% of ticks in which Colony
Freight works stay within 1 ms, the 99th percentile is 1.07-1.36 ms (1.42-1.75 ms before), and the slowest tick per
run was 4.9-15.0 ms (6.6-40.8 ms in the 4 runs before). Some single steps still take 5-15 ms once in a while (D33).

Lead time did not get worse: with the split (run 47889956825, 3 runs per mode) normal load was 270.6 s in dispatch
mode against 329.8 s with the addon off (-18.0%, but the runs overlap: 242.8-316.3 s against 263.4-408.6 s), and
heavy load completed 691.7 orders against 670.3 (+3.2%). The dispatch-only runs with the step clock (run 47891220244)
gave 246.8-336.9 s at normal load and 684-713 orders at heavy load, inside the earlier ranges.

### Earlier runs that were not valid

- Days 3-10 delivered nothing in either mode (run 47587762338): MineColonies lets citizens fall ill once a colony has
  more citizens than its starting size, there was no hospital, and all 8 couriers were ill by day 4. The harness now
  cures illness (D29); that run's "56.9% lower" comparison covered only 19-28% of orders and is void.

## GameTests (Phase 6b, running on GitHub Actions)

The in-game tests live in `src/gametest` (never shipped in the mod jar) and run on a NeoForge GameTest server with
MineColonies 1.1.1420 and its required libraries (`gradle runGameTestServer`, CI job "In-game tests"). Each test builds a
real colony from the Colonial style pack far from the test area: town hall, Warehouse, courier huts and consumer huts,
then citizens and couriers. A headless server has no players, so the harness registers a packet-dropping server player
as the colony's "important" player and force-loads the claim; MineColonies then keeps the colony ACTIVE
(Colony#updateState). Runs use `/tick sprint` speed and start at dawn (couriers sleep at night).

All five pass (run 47591340130, commit a7b1adf):

| Test | Phase | What it checks | Result |
| --- | --- | --- | --- |
| `reservations` | 3 | 64 cobblestone, couriers kept busy with plank orders, then two orders of 64. Whenever Colony Freight puts a cobblestone delivery in a queue, everything couriers are already sent for (its own and what they took by themselves) fits the Warehouse stock, the rule of its reservation book; Colony Freight assigned one; exactly one order delivered; count stays 64. A courier taking stock by itself after Colony Freight's pass is not counted (docs/02 section 6) | Pass: worst allocation 0 over stock, 1/2 delivered. Later an idle courier took the second delivery by itself (64), which Colony Freight does not control (docs/02 section 6) |
| `preemption` | 2 | 30 normal orders, then 6 Critical bread orders at once (more than the free queue slots); at least one is slotted into a busy courier's queue; all delivered, no item lost | Pass: 36/36 delivered, 4 preemptions. With a single Critical order no preemption happens: it simply takes the next free slot |
| `toggleRoundTrip` | 1/2 | One day of orders in dispatch mode, switched to vanilla at +3000 ticks and back at +6000 | Pass: 26/26 delivered, none failed |
| `addonRemoval` | 1/2 | Colony Freight assigns orders into couriers' queues, then its master switch goes off; MineColonies alone delivers everything | Pass: 10/10 delivered, no item lost. Simulated in one run (D30) |
| `sunDays` | 0.6.2 | A jump to the next morning (sleeping) starts a new Colony Freight day; with the daylight cycle off the day clock stands still; `/time set` backwards never takes the day back (D34) | New in 0.6.2 |
| `depotReplenishment` | 4 | Depot rule 64..160 cobblestone, empty rack: exactly one restock order of 192 (rounded up to whole stacks), none while it is open | Pass: 1 order of 192 |

Not built (D31): Dock put-away and KPI sampling GameTests.

JUnit tests cover all pure logic: Phase 1 `AgingModelTest`, `PriorityRulesTest`, `DispatcherProfileTest`,
`QueuePlannerTest` (including the native pick formula example), `TaskBoardTest`, `KpiWindowTest`; Phase 2
`BatcherTest`, `AssignmentScorerTest` (docs worked example), `SolverTest`; Phase 5 `CrewPairingTest`,
`RouteMetricTest`, `PlannedDemandTest`, `DockPlannerTest`; Phase 6 `KpiReportTest`, `BoardFilterTest`, `NetworkMapTest`;
0.6.1 `PassProfileTest`, `StepClockTest`; 0.6.2 `FreightClockTest` (slept night, stopped sun, `/time set` backwards,
save and load).
