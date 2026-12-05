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
| R6 | Dispatcher citizen keeps their job, which may feel odd | Medium | Low | Accepted by Scott (docs/09 Q1); no separate job planned |
| R7 | Mod ids of overlapping addons wrong | Medium | Low | Only used for a log line in Phase 1 |
| R8 | Blueprint authoring for 2 new buildings (Depot, Freight Dock) x 5 levels | Medium | Medium | Specs in docs/05; generator script first, in-game scan as fallback (docs/05, docs/09 Q5) |
| R9 | Courier Lodge would need an addon courier job and AI | Removed | n/a | Lodge dropped (docs/09 Q8); Phase 2 assigns to native couriers instead |
| R11 | Phase 2 reads a courier's data-store token from `JobDeliveryman#serializeNBT` (key `DataStoreToken`) | Medium | Medium | Key is an API constant; if it ever disappears `CourierQueues` returns null and the Dispatcher falls back to Phase 1 reordering for that courier |
| R12 | Moving tokens between queues races the courier AI | Low | Medium | Same server thread; the Dispatcher never touches index 0 of a courier queue or tokens in its ongoing-deliveries set |
| R13 | Deeper courier queues mean more tasks failed if a courier stops working | Medium | Low | `pullBackResting` hands unstarted work back as soon as the courier is asleep or not working, before MineColonies' 600-update inactivity limit |
| R14 | Dispatch tab appends a view-only module to the Warehouse's `getModuleProducers()` list; MineColonies does not document this as an extension point and could make the list immutable | Low | Low | Nothing is saved in the building, so removal is clean. If the list ever becomes immutable, `DispatchModules` logs and skips the tab, and commands keep working; fallback is a `ScreenEvent.Init.Post` tab button (proven in Colony Relations) |
| R15 | Module runtime ids are handed out in construction order; Colony Freight builds its producer in common setup on both sides | Low | Low | Single player shares one JVM. On a dedicated server, client and server run the same mod list through the same lifecycle; the view-only module itself is never synced, so its id cannot mismatch |
| R16 | Reservations read rack counts with `AbstractTileEntityRack#getCount(ItemStorage)` (API) and rely on deliveries starting at the rack (core resolver behaviour, docs/00 section 3) | Low | Medium | If MineColonies changes where deliveries start, no delivery matches a rack and the Dispatcher simply stops reserving (no wrong holds) |
| R17 | The stock read touches every rack slot of every Warehouse | Low | Low | Once per `stockScanTicks` (1 minute) per colony; time shown as last stock read; racks in unloaded chunks are skipped and the daily count waits |
| R10 | Starving detection uses citizen saturation, threshold 2.0 chosen without play data | Medium | Low | Config `starvingSaturation` |
| R18 | The Depot resolver factory's serialization id (31401) clashes with another addon's | Low | Medium | MineColonies throws on a duplicate id (docs/00 section 11); Colony Freight catches it, logs it, and Depots then create no resolver (they still restock and show stock; huts are served by the Warehouse as before) |
| R19 | Removing the mod while Depots exist | Medium | Medium | MineColonies skips the unknown building on load and runs its request-system reset steps once (docs/00 section 11); the hut blocks (and items inside the hut block itself) disappear with the mod, the racks and their items stay in the world. Safer: deconstruct Depots (or move their items) before removing the jar |
| R20 | Generated blueprints are not loaded in game yet | Medium | Medium | Format checked against Structurize source and re-decoded (docs/05); CI checks they match the generator. Fallback if the build tool rejects them: scan one copy in game (docs/05 step 3) |
| R21 | The Depot uses core classes: `AbstractBuilding`, `TileEntityColonyBuilding`, `EmptyView`, `AbstractModuleWindow` | Medium | Medium | Same classes every MineColonies building uses; CI compiles against the exact jar, so a change fails the build. Isolated in the `building` package |
| R22 | Two requests accepted against the same Depot stack in one moment | Low | Low | Same as the Warehouse: the second courier fails at the rack and MineColonies asks again; reservations (Phase 3) reduce it when a Dispatcher is seated |
