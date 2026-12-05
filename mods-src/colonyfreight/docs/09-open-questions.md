# 09 — Open questions and deviations

## Open decisions from the spec (defaults used)

| Decision | Default used |
| --- | --- |
| Distribution Center: Warehouse upgrade or new building | Upgrade path of the Warehouse (docs/02 section 1) |
| Districts | Auto clustering with manual override |
| Courier capacity | Native MineColonies capacity in Phase 2 (roles change routing only); the Lodge capacity table applies if the Lodge is built in Phase 3 |
| Dispatcher required | Optional; without one, native first-come behaviour |

## Questions for Scott (not guessed)

- **Q1** Phase 1 Dispatcher is a seat for any citizen, who keeps their job. OK until the Dispatch Office building
  (Phase 3), or should the Dispatch Office and a real Dispatcher job move up to Phase 2?
- **Q2** Confirm the Distribution Center stays a MineColonies Warehouse plus a separate Dispatch Office hut
  (a true replacement would need Mixins).
- **Q3** (answered 2026-12-05: Scott chose to start Phase 2 before installing.) Phase 2 now assigns directly.
- **Q8** Phase 2 assigns work to MineColonies' own couriers instead of new Lodge couriers. Do you still want the
  Courier Lodge (several couriers in one building, bigger Hauler loads) in Phase 3, or are native Courier's Huts
  plus roles enough?
- **Q4** Player rules beat built-in Critical conditions (you can demote a hospital). Keep, or make
  raid/starving/hospital un-overridable?
- **Q5** Blueprints: are you willing to scan the first style in game with Structurize's Scan Tool from the specs in
  docs/05, or should I try writing a generator for `.blueprint` files (unverified feasibility)?
- **Q6** Name: "Colony Freight" (mod id `colonyfreight`) was chosen to avoid confusion with "Create: Colony
  Logistics". Keep it?
- **Q7** Pack animals / carts for Haulers: entity feasibility not checked. Worth researching, or drop?

## Deviations from the spec

- **D1** Dispatcher is a seat, not a job, in Phase 1 (Q1).
- **D2** "Guard equipment during a raid" = any delivery to a guard building during a raid; "food to a starving
  citizen" = any food delivery while any citizen is starving. MineColonies requests carry no equipment flag and
  deliveries go to buildings, not citizens.
- **D3** No UI windows in Phase 1; commands instead (UI is Phase 6 in the spec's roadmap).
- **D4** No GameTests in Phase 1; pure logic is JUnit-tested and GameTests are planned per phase (docs/08).
- **D5** Wiki courier capacity (L3 4, L4 5 stacks) differs from source (L3 5, L4 9); the design uses the source.
- **D6** Large-order waves use a fixed in-flight cap per destination (`waveStacks`, 8) instead of the builder's
  consumption rate, which MineColonies does not expose.
- **D7** Preemption means "next after the current task": MineColonies' courier cannot be interrupted mid-task
  without patching its AI. Nothing is dropped or returned.
- **D8** Specializations are routing roles; they do not change native carry capacity or speed. Stocker and Depot
  Keeper wait for Phases 3-4. The Courier Lodge moved to Phase 3.
