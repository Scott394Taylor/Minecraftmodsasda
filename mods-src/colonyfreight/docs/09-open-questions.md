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
- **Q7** Pack animals and carts for Haulers. **Answer: research it.** Scheduled with the Freight Dock in Phase 5
  (docs/08); the research checks which entities the pack already has and whether a courier can lead one without
  patching MineColonies' courier AI.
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
- **D6** Large-order waves use a fixed in-flight cap per destination (`waveStacks`, 8) instead of the builder's
  consumption rate, which MineColonies does not expose.
- **D7** Preemption means "next after the current task": MineColonies' courier cannot be interrupted mid-task
  without patching its AI. Nothing is dropped or returned.
- **D10** Cycle counts are done by the server once per colony day for the whole Warehouse, not by a walking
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
