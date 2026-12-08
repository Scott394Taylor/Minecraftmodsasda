# 09 — Open questions and deviations

## Open decisions from the spec (defaults used)

| Decision | Default used |
| --- | --- |
| Distribution Center: Warehouse upgrade or new building | The MineColonies Warehouse itself, with a Dispatch tab in its window (Q2) |
| Districts | Auto clustering with manual override (Phase 4: k-means plus player boxes drawn by command) |
| Courier capacity | Native MineColonies capacity (roles change routing only); the Courier Lodge was dropped (Q8) |
| Dispatcher required | Optional; without one, native first-come behaviour |

## Questions for Scott

All answered on 2026-12-05.

- **Q1** Dispatcher as a seat for any citizen, who keeps their job. **Answer: OK.** The seat stays; no separate
  Dispatcher job is planned.
- **Q2** Where the Dispatch Center lives. **Answer: inside the Warehouse window, as a new function.** There is no
  separate Dispatch Office hut. Colony Freight adds a "Dispatch" tab to the MineColonies Warehouse window through
  MineColonies' own building-module system (docs/03 section 1.1). The Warehouse level gate
  (renamed `dispatchMinWarehouseLevel`, default 2) stays and means "Warehouse level needed for dispatching".
- **Q3** Answered earlier: Scott chose to start Phase 2 before installing. Phase 2 assigns directly.
- **Q4** Player rules beat built-in Critical conditions (you can demote a hospital). **Answer: keep.**
- **Q5** How blueprints get made. **Answer: Claude decides.** Decision: with the Dispatch Office and Courier Lodge
  gone, only the Depot (Phase 4) and Freight Dock (Phase 5) need blueprints. A small generator script will write
  Structurize `.blueprint` files from the specs in docs/05; if Structurize refuses the generated files, Scott
  scans one copy in game with the Scan Tool instead (docs/05 "How blueprints are made").
- **Q6** Name "Colony Freight" (`colonyfreight`). **Answer: keep.**
- **Q7** Pack animals and carts for Haulers. **Answer: research it.** Done in Phase 5 (docs/03 section 9): the
  pack has no cart mod, and MineColonies' courier only counts its own inventory, so extra capacity from an animal
  or cart would need a patch to its courier AI. Not built; bulk freight goes through the Freight Dock instead.
- **Q8** Courier Lodge. **Answer: no longer needed.** Dropped. Native Courier's Huts plus the routing roles from
  Phase 2 cover it.

## Deviations from the spec

- **D1** Dispatcher is a seat, not a job (Q1, accepted).
- **D2** "Guard equipment during a raid" = any delivery to a guard building during a raid; "food to a starving
  citizen" = any food delivery while any citizen is starving. MineColonies requests carry no equipment flag and
  deliveries go to buildings, not citizens.
- **D3** No UI windows in Phases 1-2; commands instead. The Warehouse Dispatch tab (Q2) is pulled forward from
  Phase 6; the other windows (Network Map, KPI trends) stay in Phase 6.
- **D4** No GameTests in Phase 1; pure logic is JUnit-tested and GameTests are planned per phase (docs/08).
- **D5** Wiki courier capacity (L3 4, L4 5 stacks) differs from source (L3 5, L4 9); the design uses the source.
- **D6** Large-order waves use a fixed in-flight cap per destination (`waveStacks`, 16; 8 before the Phase 6
  benchmark) instead of the builder's consumption rate, which MineColonies does not expose.
- **D7** Preemption means "next after the current task": MineColonies' courier cannot be interrupted mid-task
  without patching its AI. Nothing is dropped or returned.
- **D10** Cycle counts are done by the server once per day (by the sun since 0.6.2, D34) for the whole Warehouse, not by a walking
  Stocker one zone per day: MineColonies has no Stocker job and Colony Freight adds no courier AI (Q8).
- **D11** Zones and ABC slotting give advice instead of moving items: MineColonies chooses the rack at put-away
  and Colony Freight cannot create its own courier task types (consolidation, re-slot) without patching it.
- **D12** The ledger logs finished deliveries and count adjustments only. Pickups have no item list in
  MineColonies, so their items appear in the count as "arrived".
- **D8** Specializations are routing roles; they do not change native carry capacity or speed. Stocker and Depot
  Keeper wait for Phases 3-4. The Courier Lodge was dropped (Q8).
- **D13** No Depot Keeper. Couriers fill the Depot and deliver from it, like the Warehouse. A Depot worker would
  need an addon job and AI for work MineColonies' couriers already do.
- **D14** Districts are drawn with `/colonyfreight district set <name> <corner> <corner>` instead of a zone tool
  item; the mod still adds no tools.
- **D15** "One Depot per district" is not blocked at placement (MineColonies has no hook there); only one Depot
  per district is active (highest level, then lowest position).
- **D16** The Phase 4 benchmark is a model (`RunLengthModel`), not a game run; the Depot GameTest is still open
  (docs/08).
- **D17** Replenishment never asks for more than the Warehouses hold, so a Depot never makes crafters craft or
  asks the player; it waits instead.
- **D18** No Stocker at the Freight Dock (spec table: 1-2 Stockers). The Dock asks for MineColonies pickups and the
  colony's own couriers put freight away, so no new job or AI is needed (same reason as D13).
- **D19** Outbound caravan staging is not built. No caravan mod in this repo asks for staged outbound freight yet;
  it can be added to the protocol when one does.
- **D20** Crew pairing is a preference in the assignment score, not a speed or capacity bonus: courier speed and
  capacity live inside MineColonies' courier AI (docs/03 4.3).
- **D21** The companion links need code in each companion (docs/07 table). Colony Freight's side is done; until the
  companions send or read their messages, only the native spouse pairing and `/colonyfreight dock receive` work.
- **D22** No rail or train-station block in the level 3 Dock blueprint; Create stations or rails can be placed by
  the player next to the loading bay.
- **D23** Manual reassign moves a task to the next courier of its Warehouse (by citizen id) on each click instead of
  opening a courier picker: one button per row fits the 190-pixel window; three clicks reach the fourth courier.
- **D24** No hazard overlay on the Network Map: Colony Minds has no hazard API yet (docs/07).
- **D25** In the window, Depot stock rules can be raised, lowered by 16 or removed, and an item priority rule can be
  added for the held item; new Depot rules, hut and building rules and zones are still set by command (they need a
  position or an item, which commands get from where the player looks or what they hold).
- **D26** "Accept/apply slotting suggestions" is not possible: MineColonies chooses the rack at put-away (D11), so
  the Zones page shows zones and ABC classes as advice only.
- **D27** Per-courier "today" numbers (utilization, blocks) are kept in memory and start over after a server restart;
  the colony-wide KPI history is saved.
- **D28** The benchmark colony is built by the GameTest harness (pasted Colonial blueprints, Warehouse level 4,
  level 1 courier huts, consumer huts without workers) instead of a saved Structurize scan with a working builder and
  crafter chains; the harness places the orders itself (seeded `Workload`), so both modes get exactly the same work.
- **D29** The benchmark cures sick citizens at once, in both modes. Without it every courier was ill by day 4 (no
  hospital) and the runs measured illness, not logistics. A real colony with a hospital will lose some courier time
  to illness in either mode.
- **D30** The addon removal GameTest switches Colony Freight off at runtime instead of removing the jar and loading
  the save again; it does not cover a save with Depots or Freight Docks loaded without the mod (docs/07 R19).
- **D31** No GameTests yet for Dock put-away and KPI sampling (docs/08 listed them as wanted, they are not in the spec's
  test list).
- **D32** The Phase 6 benchmark target (at least 30% lower mean lead time) is missed. First results: +75% at
  normal load, no difference at heavy load. Causes found: queue imbalance from filling courier queues ahead, work
  left in queues at night, and large-order waves throttling builder orders. After the follow-up fix (`fillAhead`
  false, `waveStacks` 16; 3 runs per mode): -1.0% at normal load (within run-to-run variation) and 5.4% more orders
  completed at heavy load (docs/08). The tick budget: see D33.
- **D33** The 1 ms tick budget is held per step, not per instruction: since 0.6.1 a Dispatcher pass is spread over
  ticks in steps (docs/06), but a step always runs once started, so 1-6% of busy ticks in the benchmark still pass
  1 ms (99th percentile about 1.2 ms), and a few single steps per run took 5-15 ms (cause not confirmed).
- **D34** Days follow the sun (since 0.6.2; single-player audit SP-3, Scott's answer to Q-L1 on 2026-12-08: "a slept
  night is a day"). `dispatch/FreightClock` turns the overworld's time of day into one day count: a slept night or
  `/time add` starts the next day at once, the days stand still while `doDaylightCycle` is false, and `/time set`
  backwards is ignored (the same rules as Colony Nations' days). Per-day KPIs, 7-day trends, the daily cycle count,
  ledger retention, ABC and dead-stock windows, district demand per day and a Depot's lead days count these days.
  Durations stay in game ticks (lead time, wait, aging, ETA, intervals), so a slept night never makes a task look
  late. The pickup "due" check keeps MineColonies' own colony day, because MineColonies sets a pickup's day from it.
  After the update the KPI history from older builds may start over once (its days were counted from game time).
- **D35** Spec wording proposals from the single-player audit (CR-LOG-1 to 4, Ledger `audit-specs-evidence.md`
  section 4.4) are Scott's to accept; the build already behaves as proposed, except where Q-L1 changed CR-LOG-2.
  CR-LOG-1: the 1 ms budget is per server tick on a mid-range PC running client and integrated server together
  (0.6.1 splits a colony's pass across ticks, SP-7). CR-LOG-2 as built after Q-L1: wait time, lead time, ETA and
  solver intervals count game ticks (pausing freezes them); per-day KPIs, 7-day trends and the dead-stock window
  count days by the sun (D34). CR-LOG-3: the scoring weights live in the server config today; they move to the Realm
  Ledger's world settings when that page exists (spec 09). CR-LOG-4: edits are checked on the integrated server
  against MineColonies' colony permissions, which with one player means the colony owner.
