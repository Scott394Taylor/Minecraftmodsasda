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
| Modernization update (courier capacity config) | Changes native courier capacity only; Lodge couriers use Colony Freight's capacity table |
| Transit Networks | Couriers can ride trains; Phase 2 route cost should prefer transit when the provider says so |

## Risk register

| # | Risk | Likelihood | Impact | Mitigation |
| --- | --- | --- | --- | --- |
| R1 | Phase 1 reordering is too weak: native pick formula subtracts sqrt(distance), so far Critical tasks in short queues still lose (docs/03 3.2) | High | Medium | Critical boost; documented; real fix is Phase 2 Lodge couriers with their own resolver |
| R2 | MineColonies changes `WarehouseRequestQueueModule`, `CourierAssignmentModule` or `JobDeliveryman` (core, not API) | Medium | Medium | All use isolated in `DispatchService`; CI compiles against the exact jar; pin version range when MineColonies updates |
| R3 | Reordering the queue while a courier is mid-pick | Low | Low | Everything runs on the server thread; MineColonies picks in the same thread, so no concurrent modification |
| R4 | One huge colony scan overruns the 1 ms budget | Low | Low | Scan is linear and runs every 22-200 ticks; measured in `/colonyfreight status`; can be split per Warehouse if needed |
| R5 | Critical boost raises native priority permanently for that request | Certain (by design) | Low | Same field and cap (14) MineColonies' own aging uses; config `boostCritical=false` turns it off |
| R6 | Dispatcher citizen keeps their job in Phase 1, which may feel odd | Medium | Low | Open question Q1; real job comes with the Dispatch Office |
| R7 | Mod ids of overlapping addons wrong | Medium | Low | Only used for a log line in Phase 1 |
| R8 | Blueprint authoring for 4 new buildings x 5 levels is large | High | Medium | Specs in docs/05; first style in Phase 3; open question Q5 |
| R9 | Lodge courier AI (Phase 2) duplicates a lot of MineColonies' courier AI | High | High | Extend MineColonies' worker AI base class `core/entity/ai/workers/AbstractEntityAIInteract` (a core class, same fragility as R2) as addon jobs do; keep native couriers as fallback |
| R10 | Starving detection uses citizen saturation, threshold 2.0 chosen without play data | Medium | Low | Config `starvingSaturation` |
