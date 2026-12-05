# 07 — Compatibility notes and risk register

## Companion addons (in this repo)

| Addon | Phase 1 | Later (narrow interface in `integration`) |
| --- | --- | --- |
| Colony Minds (`colonyminds`) | Detected and logged only | `RouteCostProvider`: hazard and road costs for travel in the assignment score; Dispatcher avoids hazard zones; courier specialization requests through the autonomy layer; assignment reasons shown in Colony Minds' explanation UI |
| Colony Relations (`colonyrelations`) | Detected and logged only | `CrewAffinityProvider`: friends/spouses pairing bonus, rivals never paired; Loyalty affects reliability at night/raids; logistics can raise relationship events ("blame for a lost shipment") |
| Colony Nations (`colonynations`) | Detected and logged only | `PlannedDemandSource`: trade-contract and joint-project quantities as planned demand; caravans staged at the Freight Dock |

All three are `optional` in `neoforge.mods.toml`. Colony Freight works with none of them.

## Overlapping third-party addons

None is in the pack (docs/00 section 8); their mod ids in `CompatDetector` are UNVERIFIED.

| Addon | Expected coexistence |
| --- | --- |
| Create: Colony Logistics | Uses MineColonies' request API. Phase 1 only reorders the Warehouse queue, so its requests still resolve. Phase 2+: if both register courier-type resolvers, MineColonies' resolver ranking decides; Colony Freight will step back (its resolver returns false) when this mod is found, until tested together |
| Supply Lines, Create: MineColonies Link | Fulfil requests from Create stock; couriers still deliver. No conflict: those deliveries show up on the board like any other |
| Compatibility addon (Network Storage tab) | Couriers insert/extract to AE2/RS/SSN through the Warehouse; no conflict. Phase 3 reservations must count network stock through an external storage provider, not assume racks only |
| ColonyLink | Routes builder materials through the Warehouse; more tasks on the board, no conflict |
| Modernization update (courier capacity config) | Changes native courier capacity; Phase 2 reads `getMaxParallelDeliveries` live, so it adapts |
| Transit Networks | Couriers can ride trains; Phase 2 route cost should prefer transit when the provider says so |

## Risk register

| # | Risk | Likelihood | Impact | Mitigation |
| --- | --- | --- | --- | --- |
| R1 | Phase 1 reordering is too weak: native pick formula subtracts sqrt(distance), so far Critical tasks in short queues still lose (docs/03 3.2) | High | Medium | Fixed in Phase 2: the Dispatcher assigns directly and rushes Critical work in next |
| R2 | MineColonies changes `WarehouseRequestQueueModule`, `CourierAssignmentModule` or `JobDeliveryman` (core, not API) | Medium | Medium | All use isolated in `DispatchService`; CI compiles against the exact jar; pin version range when MineColonies updates |
| R3 | Reordering the queue while a courier is mid-pick | Low | Low | Everything runs on the server thread; MineColonies picks in the same thread, so no concurrent modification |
| R4 | One huge colony scan overruns the 1 ms budget | Low | Low | Scan is linear and runs every 22-200 ticks; measured in `/colonyfreight status`; can be split per Warehouse if needed |
| R5 | Critical boost raises native priority permanently for that request | Certain (by design) | Low | Same field and cap (14) MineColonies' own aging uses; config `boostCritical=false` turns it off |
| R6 | Dispatcher citizen keeps their job in Phase 1, which may feel odd | Medium | Low | Open question Q1; real job comes with the Dispatch Office |
| R7 | Mod ids of overlapping addons wrong | Medium | Low | Only used for a log line in Phase 1 |
| R8 | Blueprint authoring for 4 new buildings x 5 levels is large | High | Medium | Specs in docs/05; first style in Phase 3; open question Q5 |
| R9 | Courier Lodge (Phase 3) needs an addon courier job and AI | High | High | Phase 2 avoided it by assigning to native couriers; if the Lodge goes ahead, extend `core/entity/ai/workers/AbstractEntityAIInteract` (core class, same fragility as R2) and keep native couriers as fallback |
| R11 | Phase 2 reads a courier's data-store token from `JobDeliveryman#serializeNBT` (key `DataStoreToken`) | Medium | Medium | Key is an API constant; if it ever disappears `CourierQueues` returns null and the Dispatcher falls back to Phase 1 reordering for that courier |
| R12 | Moving tokens between queues races the courier AI | Low | Medium | Same server thread; the Dispatcher never touches index 0 of a courier queue or tokens in its ongoing-deliveries set |
| R13 | Deeper courier queues mean more tasks failed if a courier stops working | Medium | Low | `pullBackResting` hands unstarted work back as soon as the courier is asleep or not working, before MineColonies' 600-update inactivity limit |
| R10 | Starving detection uses citizen saturation, threshold 2.0 chosen without play data | Medium | Low | Config `starvingSaturation` |
