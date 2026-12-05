# 03 — Workstream B: dispatch and delegation

Sections 1-3 are implemented in Phase 1. Sections 4-8 are the design for Phase 2.

## 1. Dispatcher (implemented, Phase 1 form)

Spec: a Dispatcher job at the Dispatch Office (Distribution Center level 2+). Phase 1 has no new buildings yet,
so:

- The **Dispatch Office** is represented by a Warehouse at level >= `dispatchOfficeMinWarehouseLevel` (default 2).
- The **Dispatcher** is a seat the player fills with any citizen: `/colonyfreight dispatcher candidates` lists
  the best by Intelligence + Adaptability, `/colonyfreight dispatcher set <id>` seats one. **The citizen keeps
  their current job in Phase 1** (deviation D1, docs/09 Q1). A real Dispatcher job arrives with the Dispatch
  Office building in Phase 3.
- Without a Dispatcher (or without the office, or in vanilla mode) nothing is reordered: couriers use
  MineColonies' own pick rule, which is close to first come, first served. The board and KPIs still update.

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
owning courier assignment, which is what Phase 2 does with Lodge couriers (section 6). It is stated in the PR and
in docs/07 R1.

## 4. Assignment score (Phase 2 design)

For each (courier c, batch b), higher is better, weights in config:

```
score = w_pri * P(b)/1000
      - w_travel * T(c, b)/100
      + w_fit * fit(c, b)
      + w_spec * spec(c, b)
      - w_load * queued(c)
      - w_fatigue * (1 - saturation(c)/20)
      + w_skill * (Agility(c) + Adaptability(c) + Strength(c)) / 297
      + w_pair * pairing(crew)
      + w_district * [c's district == b's district]
defaults: w_pri 1.0, w_travel 1.0, w_fit 0.5, w_spec 0.5, w_load 0.2, w_fatigue 0.3, w_skill 0.3, w_pair 0.1, w_district 0.3
```

- `P(b)` = sum of effective priorities in the batch. `T` = route cost in blocks (Colony Minds `RouteCostProvider`
  when installed: hazards and roads; else straight line) from courier to first pickup plus the loop.
- `fit` = 1 - |stacks(b) - capacity(c)| / capacity(c), clamped 0..1; 0 if the batch does not fit.
- `spec` = 1 for the matching specialization (Runner for Critical/High singles, Hauler for >= 8 stacks, Collector
  for pickup loops), 0.5 for Depot Keeper outside its district, 0 otherwise.
- `pairing` from Colony Relations: +1 friends/spouses, never pair rivals (score = -infinity).

Worked example: a High builder batch, P = 2 x 2050 = 4100, 6 stacks, route 180 blocks.
Hauler H (capacity 8 stacks, 1 queued task, saturation 18, skills 30/25/40, same district):
4.1 - 1.8 + 0.5(1 - 2/8 = 0.75 -> 0.375) + 0.5(1) - 0.2 - 0.3(0.1) + 0.3(95/297 = 0.32 -> 0.096) + 0 + 0.3 = **3.34**.
Runner R (capacity 3 stacks): batch does not fit, fit = 0: 4.1 - 1.2 (120 blocks) + 0 + 0 - 0 - 0.03 + 0.08 + 0 + 0 = 2.95,
and a non-fitting batch is only allowed if split (section 5). H wins.

Solver per interval: greedy (best score pair first) over at most `managed` couriers, then up to 2 passes of
pairwise swap improvement, stopped by the tick budget. Not an exact vehicle-routing solver (spec constraint).

## 5. Batching, backhaul, large-order waves (Phase 2)

- Group open tasks by target district, then by corridor (angle bucket of 45 degrees from the Distribution Center).
- Backhaul: a delivery batch to district D adds Low pickups from D whose huts are within 16 blocks of the route.
- Large orders: a request bigger than one Hauler load is split into waves of
  `wave = max(1 stack, builderConsumptionPerMinute * leadTimeMinutes * 1.5)`; the next wave is released when the
  builder's stock of that item falls below 50% of a wave. Example: builder places 120 glass/min, lead time 2 min
  -> wave = 360 glass (6 stacks); a 4000-glass order (63 stacks) goes out as 12 waves sized to what the builder actually uses, instead of all 63 stacks being queued at once.
- Commitments: a started batch is preempted only by Critical work; preempted items stay reserved and return to
  the Distribution Center, never deleted (GameTest planned, docs/08).

## 6. Specializations and the Courier Lodge (Phase 2)

Lodge couriers are an **addon job** registered in MineColonies' job registry, housed several per Courier Lodge
(new building, docs/05). Their tasks come from a Freight resolver at the Distribution Center with a higher
resolver priority than MineColonies' courier resolvers, so they own assignment. Native couriers and Courier's
Huts are untouched and keep taking whatever the Freight resolver does not claim.

| Specialization | Capacity (stacks) by Lodge level 1..5 | Speed modifier |
| --- | --- | --- |
| Runner | 2, 2, 3, 3, 4 | +20% |
| Hauler | 4, 6, 9, 12, 16 | -15% |
| Collector | 3, 4, 6, 8, 10 | 0 |
| Stocker | n/a (works inside the Distribution Center) | 0 |
| Depot Keeper | 3, 4, 5, 6, 8 | 0 |

No level is unlimited (spec default). Pack animals and carts: entity feasibility not verified (UNVERIFIED, docs/09).

## 7. Re-planning

Triggers: new Critical task, courier incapacitated (citizen sick/dead events), route blocked (Colony Minds hazard
report), raid start. Only batches touching the affected courier, district or route are re-planned.

## 8. Explanations

Every assignment stores a reason key plus arguments (e.g. "nearest Hauler with capacity; avoids flooded path near
the mine"). Phase 1 shows the classification reason on `/colonyfreight board`.
