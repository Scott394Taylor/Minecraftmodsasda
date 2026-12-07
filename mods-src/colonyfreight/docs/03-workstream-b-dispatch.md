# 03 — Workstream B: dispatch and delegation

Sections 1-3 were implemented in Phase 1, sections 4-7 in Phase 2. Section 8 is partly done.

## 1. Dispatcher (implemented)

Spec: a Dispatcher job at the Dispatch Office (Distribution Center level 2+). Scott's answers (docs/09 Q1, Q2):
the Dispatcher stays a seat and the Dispatch Center is a function of the Warehouse window, not a separate hut.

- Dispatching works from a Warehouse at level >= `dispatchMinWarehouseLevel` (default 2).
- The **Dispatcher** is a seat the player fills with any citizen, from the Warehouse's Dispatch tab (section 1.1)
  or with `/colonyfreight dispatcher candidates` and `/colonyfreight dispatcher set <id>`. Candidates are ranked by
  Intelligence + Adaptability. **The citizen keeps their current job** (deviation D1, accepted).
- Without a Dispatcher (or with the Warehouse below the level, or in vanilla mode) nothing is reordered:
  couriers use MineColonies' own pick rule, which is close to first come, first served. The board and KPIs
  still update.

### 1.1 The Dispatch tab in the Warehouse window

A "Dispatch" tab (MineColonies' map icon) sits in the Warehouse window's sidebar next to MineColonies' own tabs.
It is a view-only building module (docs/00 section 7, risk R14), so nothing is stored in the Warehouse.

| Area | Shows | Buttons (need MANAGE_HUTS) |
| --- | --- | --- |
| Header | Status (dispatching, vanilla mode, no Dispatcher, Warehouse level too low, off in server config), the Dispatcher with planning interval and couriers managed, backlog by class, today's completed tasks and lead time (mean, 90th percentile) | Switch to vanilla / Switch to dispatch; Clear seat |
| Tasks page | The task board, most urgent first (up to 40): class (coloured), kind, items, destination building, who has it (with the Dispatcher's reason, e.g. "Mara (Hauler, 3 stops, 182 blocks)"), wait time, why it has its class | none |
| Couriers page | This Warehouse's couriers: role, tasks queued, deliveries per trip, working / resting / asleep | Role button cycles Generalist, Runner, Hauler, Collector |
| Dispatcher page | The 8 best candidates (plus the seated one): Intelligence, Adaptability, resulting interval and couriers managed | Seat |

Mode, Dispatcher and roles are colony-wide (a colony with two Warehouses shows the same settings in both). The
tab asks the server for fresh data when it opens and every 2 seconds while it is open
(`RequestDispatchViewPayload`); buttons send `DispatchActionPayload`, the server re-checks permissions and
applies them through `core/FreightActions` (the same code the commands use) and answers with a new view.

Skills to dispatch quality (`DispatcherProfile`):

```
q             = (Intelligence + Adaptability) / 2        (skills clamped to 0..99)
intervalTicks = clamp(round(200 - 1.8 q), 20, 200)
managed       = 2 + floor(q / 10)
lookahead     = 4 * managed
```

Worked example: Intelligence 12, Adaptability 8: q = 10, interval = 200 - 18 = 182 ticks (9.1 s), managed = 3,
lookahead = 12. Intelligence 60, Adaptability 40: q = 50, interval 110 ticks (5.5 s), managed 7, lookahead 28.
In Phase 1 "managed" only sizes the lookahead; in Phase 2 it caps how many couriers the solver assigns per pass,
and Depot Keepers take the rest (spec B1 delegation).

## 2. Priority classes and aging (implemented)

Classification order (`PriorityRules`), first match wins:

1. Player rule for this hut, 2. for this item, 3. for this building type (`/colonyfreight rule ...`)
4. Rules registered by other mods (API)
5. Critical: delivery to a guard building (guardtower, barracks, barrackstower, archery, combatacademy, plus
   datapack additions) **during a raid**; any food delivery while at least one citizen is at or below
   `starvingSaturation` (default 2.0); deliveries to the hospital
6. High: MineColonies player action (native priority 15, the "pick up now" button)
7. Datapack default for the building type (`data/colonyfreight/colonyfreight/priority_rules/default.json`:
   builder High, hospital Critical, cook Normal, postbox Normal)
8. Pickups Low, everything else Normal

Player rules come first on purpose: a player can demote a hut even below a built-in Critical condition. Spec B3
"guard equipment during a raid" is implemented by building type because MineColonies requests carry no "this is
equipment" flag; "food to a starving citizen" is implemented colony-wide because deliveries go to buildings,
not citizens (deviation D2).

Effective priority (`AgingModel`):

```
effective = base(class) + min(cap, floor(waitTicks / stepTicks) * perStep)
base: Critical 3000, High 2000, Normal 1000, Low 0
defaults: stepTicks 600 (30 s), perStep 50, cap 1500
```

Worked example at the same moment: a Low pickup waiting 7 min (8400 ticks, 14 steps) = 0 + 700 = 700; a Normal
delivery waiting 2.5 min (3000 ticks, 5 steps) = 1000 + 250 = 1250; a High builder delivery that just arrived =
2000. Order: High, Normal, Low. After 10 minutes a Low task reaches 1000 and ties a fresh Normal task (ties go to
the one waiting longer), so nothing starves. The cap keeps every aged Normal task (max 2500) below any Critical
task (3000).

## 3. Queue planner (implemented)

Every `intervalTicks` the planner takes the `lookahead` tasks with the highest effective priority in each
Warehouse queue (ties: longest waiting, then MineColonies' order), puts them at the front in that order and keeps
everything else behind them in MineColonies' order. It only reorders tokens already in the queue, so nothing
can be lost, duplicated or held back.

### 3.1 What reordering can and cannot do

MineColonies' courier still chooses (docs/00 section 2):
`score = nativePriority + (N - index) - floor(sqrt(manhattanDistance))`.
Reordering changes only the `(N - index)` term, worth at most N - 1 points.

### 3.2 Critical boost

With `boostCritical = true` (default) a Critical task also has its native priority raised to 14 (MineColonies'
aging maximum) through MineColonies' own public `incrementPriorityDueToAging()`. Worked example (unit test
`QueuePlannerTest#reorderPlusBoostMakesCriticalWinUnderNativeFormula`): queue of 6, five routine deliveries at
Manhattan distance 25..81 and one Critical at 400.

| Situation | Critical score | Best routine score | Courier takes |
| --- | --- | --- | --- |
| Native order (Critical last) | 13 + 1 - 20 = -6 | r1: 13 + 6 - 5 = 14 | r1 |
| Reordered to front | 13 + 6 - 20 = -1 | r1 at index 1: 13 + 5 - 5 = 13 | r1 |
| Reordered + boosted | 14 + 6 - 20 = 0 | 13 | r1 |
| Same, Critical at distance 25 | 14 + 6 - 5 = 15 | 13 | **Critical** |

So in Phase 1 the Dispatcher wins for nearby and mid-range work and for long queues, but **a far Critical task in
a short queue can still lose to nearby routine work**. This is the main Phase 1 limit; it is not fixable without
owning courier assignment, which is what Phase 2 does (section 4). It is stated in the PR and
in docs/07 R1.

## 4. Assignment (implemented, Phase 2)

How work reaches a courier without patching MineColonies: an idle MineColonies courier only looks at the
Warehouse queue when its own queue is empty. The Dispatcher therefore moves tokens from the Warehouse queue into a
courier's own queue, exactly as MineColonies' `getCurrentTask` does (docs/00 section 10, rank 6b). Couriers then run
MineColonies' own AI on those tasks. Whatever the Dispatcher does not assign stays in the Warehouse queue in Phase 1
order, so the colony never depends on the Dispatcher.

How far ahead a courier is filled is the config `assignment.fillAhead`:
- **false (default since the Phase 6 benchmark):** a courier gets a new trip only when no task waits in its own
  queue (the one it is carrying out does not count). Everything else stays in the shared Warehouse queue, where
  the next free courier, sent by the Dispatcher or picking by itself, takes it. Critical work is still slotted in
  after a busy courier's current task when no courier is free (section 4.3).
- **true (Phase 2 behaviour):** each working courier's queue is filled up to `2 * maxParallel + backhaulMax` tasks
  (the trip in progress plus one planned trip). The Phase 6 benchmark showed why this is not the default: the
  Dispatcher filled one courier's queue to 6 while other couriers stood idle, and work planned for a courier waited
  in its queue through the night while it slept (docs/08, causes).

Per Warehouse, every Dispatcher interval:
1. Clean dead tokens out of courier queues (fixes the native "loiter forever" case, docs/00 section 2).
2. Couriers that are asleep or not working hand back every task after the first that is not being gathered
   (`pullBackResting`): MineColonies would otherwise fail them all after the inactivity limit.
3. Batch the Warehouse queue (section 5), score every (working courier, batch), solve, move tokens.
4. Reorder what is left (Phase 1).

### 4.1 Score

For each (courier c, batch b), higher is better, weights in config `assignment.scoreWeights`:

```
score = w_pri * P/1000 - w_travel * T/100 + w_fit * fit + w_spec * spec - w_load * queued
      - w_fatigue * (1 - saturation/20) + w_skill * (Agility + Adaptability + Strength) / 297
defaults: w_pri 1.0, w_travel 1.0, w_fit 0.5, w_spec 0.5, w_load 0.2, w_fatigue 0.3, w_skill 0.3
```

- What the courier takes: for a delivery batch, up to `min(free slots, maxParallel)` deliveries (MineColonies'
  `1 + Adaptability/5`), then backhaul pickups while slots remain; for a pickup loop, as many stops as fit.
- `P` = sum of effective priorities of the tasks it takes.
- `T` = route in blocks, straight lines: start (where the courier stands if its queue is empty, else the Warehouse,
  where couriers return between trips), to the Warehouse racks (deliveries), to each stop, back to the Warehouse.
- `fit` = tasks taken / tasks in the batch.
- `spec`: Runner 1 for Critical/High deliveries of at most 2 tasks; Hauler 1 for 3+ deliveries, 0.5 for other
  deliveries; Collector 1 for pickup loops, 0.5 for deliveries with backhaul; Generalist 0.5 always; otherwise 0.
- Phase 5 adds a pairing term `+ wPair x pair` and lets a companion change how `T` is measured (section 4.3).

Worked example (unit test `AssignmentScorerTest#docsWorkedExample`): Warehouse at (0, 64, 0), builder at
(100, 64, 0), a batch of 3 High builder deliveries with effective priority 2050 each.

| | Hauler H | Runner R |
| --- | --- | --- |
| Stands at | Warehouse, queue empty | (0, 64, 50), queue empty |
| maxParallel (Adaptability) | 4 (15) | 2 (5) |
| Takes | 3 tasks, P = 6150 | 2 tasks, P = 4100 |
| Route | 0 + 100 + 100 = 200 | 50 + 100 + 100 = 250 |
| Priority | +6.150 | +4.100 |
| Travel | -2.000 | -2.500 |
| Fit | +0.5 x 3/3 = +0.500 | +0.5 x 2/3 = +0.333 |
| Role | +0.5 x 1 = +0.500 | +0.5 x 0 = 0 |
| Load | 0 | 0 |
| Fatigue (saturation 18 / 20) | -0.3 x 0.1 = -0.030 | 0 |
| Skill (30+15+40 / 40+5+10) | +0.3 x 85/297 = +0.086 | +0.3 x 55/297 = +0.056 |
| **Score** | **5.206** | **1.989** |

### 4.2 Solver

1. Batches in urgency order (highest effective priority first). Each goes to the free courier with the best score.
   One batch per courier per pass; at most `managed` batches per pass (the Dispatcher's skill).
2. Up to `swapPasses` (2) passes of pairwise swaps: two assignments trade couriers when the sum of their scores rises.
3. Critical rush-in: a Critical task that found no courier (all queues full) goes to the best-scoring working
   courier anyway, inserted **right after the task it is doing now**. MineColonies' courier cannot be interrupted
   mid-task without patching its AI, so "preemption" means "next", never "drop what you carry"; nothing is ever
   returned or lost (deviation D7).

Greedy + swaps is not an exact vehicle-routing solver (spec constraint).

### 4.3 Route costs and crew pairing (implemented, Phase 5)

**Route metric.** `T` (section 4.1) is the sum of leg costs from a `RouteMetric`. Default: straight lines. When a
companion sends `route_cost` over IMC (docs/07; meant for Colony Minds' hazard and road costs) and `routeCosts` is
on, each leg costs what the companion says, kept between the straight line and `routeCostMaxFactor` (4) times it,
and memoized for one planning pass. NaN, infinity or an exception falls back to the straight line; a companion that
throws is switched off until restart.

**Crew pairing.** For a delivery batch, `pair` = the mean affinity (each clamped to -1..1) between the courier and
every *other* courier already working one of the batch's destinations (from their queued deliveries, plus
assignments made earlier in the same pass). Pickup loops and destinations nobody else works give 0. A rival
(affinity negative infinity) makes the whole score negative infinity, so rivals are never sent to the same
destination. Affinity comes from:
1. a companion's `crew_affinity` (Colony Relations: Friends and spouses positive, Rivals negative infinity), else
2. MineColonies' own partner link: spouses get `nativePartnerAffinity` (0.5), everyone else 0, else
3. neutral (0), or when `crewAffinity` is off.

Example (unit test `CrewPairingTest#solverPrefersTheSpouseAndNeverSendsTheRival`): courier 1 has a builder
delivery queued; couriers 2 (spouse of 1, affinity 0.8 in the test) and 3 (rival of 1) are otherwise identical.
A new builder delivery goes to courier 2 (`+0.3 x 0.8 = +0.24`). If courier 1's queue is full and only courier 3 is
free, nobody gets it and the task waits for the next pass; with courier 1 not working the builder at all, courier 3
may take it.

The spec asks for "a small efficiency bonus when paired". MineColonies computes courier speed and capacity inside
its courier AI, so Colony Freight cannot make a pair walk faster or carry more without patching it. Pairing is a
**preference** in the assignment score instead (docs/09 D20).

## 5. Batching, backhaul, large-order waves (implemented, Phase 2)

`Batcher`, in this order:
1. Sort the Warehouse queue by effective priority.
2. **Waves:** per destination, at most `waveStacks` (16; 8 before the Phase 6 benchmark) deliveries may be in
   couriers' queues at once. Critical deliveries are never held, but count toward the wave. Example (unit test,
   with a cap of 8): 13 deliveries for one builder, 5 already on their way: 3 may go now (the Critical one + 2
   High), 10 wait in the Warehouse queue.
   MineColonies' Warehouse turns a big request into one Delivery per stack it finds, so a 4000-glass builder order
   becomes about 63 deliveries; with waves, at most 16 stacks are in flight and the rest stay free for other work.
   With 8, builder orders in the benchmark waited about twice as long as with plain MineColonies (docs/08).
   (Spec asked for waves matched to the builder's consumption rate; MineColonies exposes no consumption rate, so a
   fixed in-flight cap is used: deviation D6.)
3. **Same-destination groups**, `batchCap` per batch (the largest `maxParallel` of the working couriers).
4. **Backhaul:** each delivery batch takes up to `backhaulMax` (2) pickups within `backhaulRadius` (16) blocks of
   its destination, nearest first. Pickups MineColonies has scheduled for a later day may ride along this way.
5. **Pickup loops:** remaining due pickups, most urgent first, then the nearest unused stop within `loopRadius`
   (24) of the last one, up to `loopMax` (3) stops.

Districts and corridors (spec) come with Districts in Phase 4.

## 6. Specializations (implemented as roles)

Phase 2 found a safer route than the planned addon courier job: the Dispatcher assigns work to MineColonies'
**own** couriers (section 4), so no new AI, job or building was needed. Specializations are therefore **routing
roles**: `/colonyfreight courier <citizenId> runner|hauler|collector|generalist`. The role changes which work the
Dispatcher prefers to give that courier (the `spec` term). The Couriers page of the Dispatch tab sets them too. It does not change carry capacity or speed, which
MineColonies computes inside its courier AI (deviation D8). Stocker and Depot Keeper need the Distribution Center
zones and Depots (Phases 3-4).

The Courier Lodge (several couriers per building, with its own capacity and speed table) was dropped by Scott
(docs/09 Q8): native Courier's Huts plus routing roles cover it, and it would have needed an addon courier AI.
Native carry capacity stays (`2^(L-1)+1` stacks by Courier's Hut level). Pack animals and carts for Haulers were
researched in Phase 5 (section 9): not built.

## 7. Re-planning

Implemented: every Dispatcher interval re-plans the Warehouse queue; resting/asleep couriers hand back unstarted
work; Critical work is rushed in; a courier that leaves the job loses its queue the native way. Started trips are
never re-planned (commitments). Planned: route blocked (Colony Minds hazard reports) and raid start as immediate
triggers instead of waiting for the next interval.

## 8. Explanations

`/colonyfreight board` shows why a task has its class (e.g. "food while citizens are starving") and, for
Dispatcher assignments, who got it and why in short form: "Mara (Hauler, 3 stops, 182 blocks)" or "rushed in
next". Hazard-aware explanations ("avoids flooded path near the mine") come with the Colony Minds integration.

## 9. Pack animals and carts (research, Q7)

Question (docs/09 Q7): can a Hauler lead a pack animal or pull a cart for more capacity, without patching
MineColonies' courier AI?

What the pack has (`pack/manifest.json` on branch `chore/repo-scaffold`, 390 files, searched by name):
- No cart mod (no Astikor Carts or similar).
- Vanilla donkeys, mules, llamas and camels; Alex's Mobs; Create 6.0.10 (trains), Create Aeronautics, Small Ships.

What MineColonies does (1.1.1420): a courier stops picking up when `cannotHoldMoreItems()` is true, which counts
its own citizen inventory against the limit from its Courier's Hut level (docs/00 section 2). Nothing in the
courier AI looks at a leashed animal or a nearby container, and the API has no hook to add carrying capacity.

Result: real extra capacity from an animal or cart needs changes inside MineColonies' courier AI (a Mixin), which
this addon does not use (docs/00 section 10). A cosmetic animal that only follows a Hauler would be possible but
adds pathing and despawn risks for no gain. **Not built.** Bulk freight is served instead by the Freight Dock plus
the player's own automation (a Create train or funnels unloading into the Dock's racks). How leads work on
citizens in MC 1.21.1 was not tested; I cannot confirm whether a citizen can hold a lead at all.
