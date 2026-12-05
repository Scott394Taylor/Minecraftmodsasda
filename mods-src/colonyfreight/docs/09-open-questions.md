# 09 — Open questions and deviations

## Open decisions from the spec (defaults used)

| Decision | Default used |
| --- | --- |
| Distribution Center: Warehouse upgrade or new building | Upgrade path of the Warehouse (docs/02 section 1) |
| Districts | Auto clustering with manual override |
| Courier capacity | Scales with specialization and Lodge level; never unlimited (docs/03 section 6) |
| Dispatcher required | Optional; without one, native first-come behaviour |

## Questions for Scott (not guessed)

- **Q1** Phase 1 Dispatcher is a seat for any citizen, who keeps their job. OK until the Dispatch Office building
  (Phase 3), or should the Dispatch Office and a real Dispatcher job move up to Phase 2?
- **Q2** Confirm the Distribution Center stays a MineColonies Warehouse plus a separate Dispatch Office hut
  (a true replacement would need Mixins).
- **Q3** Phase 1's limit (docs/03 3.1): far Critical tasks in short queues can still lose to nearby routine work.
  Acceptable as a first step, or skip straight to Phase 2 Lodge couriers before installing?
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
