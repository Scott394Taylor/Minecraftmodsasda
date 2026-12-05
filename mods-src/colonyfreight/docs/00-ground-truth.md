# 00 — Phase 0 Ground Truth report

Researched against **MineColonies 1.1.1420 for 1.21.1**, git tag `v1.21.1-1.1.1420` of
github.com/ldtteam/minecolonies (the exact jar in the pack, CurseForge file 9624268). All paths below are
relative to `src/main/java/com/minecolonies/` in that tag. Anything not read in source is marked **UNVERIFIED**.

MineColonies' `AGENTS.md` (repo root) says addons that modify internals through Mixins, bytecode
transformation or invasive reflection are not supported, and asks AI assistants to tell the user so. Colony
Freight therefore uses **no Mixins and no reflection** (see section 10).

## 1. Request system

| Piece | Where | Notes |
| --- | --- | --- |
| Request manager | `api/colony/requestsystem/manager/IRequestManager.java`, impl `core/colony/requestsystem/management/manager/StandardRequestManager.java` | `createRequest`, `assignRequest`, `reassignRequest`, `getRequestForToken` (returns null for unknown tokens), `updateRequestState`, `onProviderAddedToColony(IRequestResolverProvider)`, `onColonyUpdate(Predicate)` |
| Request states | `api/colony/requestsystem/request/RequestState.java` | CREATED, REPORTED, ASSIGNING, ASSIGNED, IN_PROGRESS, RESOLVED, FOLLOWUP_IN_PROGRESS, COMPLETED, OVERRULED, CANCELLED, RECEIVED, FINALIZING, FAILED |
| Tokens | `api/colony/requestsystem/token/IToken.java`, `StandardToken.java` (UUID identifier) | Colony Freight uses `token.toString()` as the task id |
| Resolver contract | `api/colony/requestsystem/resolver/IRequestResolver.java` | `canResolveRequest`, `attemptResolveRequest`, `resolveRequest`, `getSuitabilityMetric`, `getPriority`, cancel callbacks |
| Resolver ranking | `core/colony/requestsystem/management/handlers/RequestHandler.java` lines ~158-205 | Resolvers sorted by `getPriority()` descending; within the same priority the lowest `getSuitabilityMetric` wins |
| How a building adds resolvers | `IRequestResolverProvider#getResolvers`; buildings override `createResolvers()` (e.g. `core/colony/buildings/workerbuildings/BuildingWareHouse.java` line 139) | An addon building gets resolvers the same way; a non-building provider can be added with `onProviderAddedToColony` |
| Courier request types | `api/colony/requestsystem/requestable/deliveryman/Delivery.java`, `Pickup.java`, base `AbstractDeliverymanRequestable.java` | Priority constants: building max 10, default delivery 13, aging max 14, player action 15. `incrementPriorityDueToAging()` is public |
| Courier resolvers | `core/colony/requestsystem/resolvers/DeliverymenRequestResolver.java` (+ `DeliveryRequestResolver`, `PickupRequestResolver`) | `resolveRequest` appends the token to the Warehouse's `WarehouseRequestQueueModule`. Suitability = `max(distance/10, 1) + queue size` |
| Warehouse item resolvers | `core/colony/requestsystem/resolvers/core/AbstractWarehouseRequestResolver.java`, `WarehouseRequestResolver`, `WarehouseConcreteRequestResolver` | On completion they create a `Delivery` follow-up at `getDefaultDeliveryPriority` (13) |
| Events | `api/eventbus/events/**` | Colony, citizen and building events only. **No request-system events exist**, so Colony Freight polls the queues on an interval |

## 2. Courier job and AI

| Piece | Where |
| --- | --- |
| Job | `core/colony/jobs/JobDeliveryman.java` |
| AI state machine | `core/entity/ai/workers/service/EntityAIWorkDeliveryman.java` (states START_WORKING, PREPARE_DELIVERY, DELIVERY, PICKUP, DUMPING, decide()) |
| Courier hut | `core/colony/buildings/workerbuildings/BuildingDeliveryman.java`, module `COURIER_WORK` in `core/colony/buildings/modules/BuildingModules.java` line 388 |

**How a courier picks its next task** (`JobDeliveryman#getCurrentTask`, lines ~215-320): if its own queue is
empty it scores every token in its Warehouse's queue with `getRequestPriority`:

```
score = nativePriority + (queueSize - index) - (int) sqrt(manhattan(source, target))
        - 1000 if the target chunk is unloaded
        - 100  if it is a pickup scheduled for a later colony day
```

It takes the best one, then also takes up to `getMaxParallelDeliveries() - 1` other tasks **with the same
target**, removes them from the Warehouse queue and puts them in its own queue (a data store reachable only
through private fields; `getTaskQueue()` returns an immutable copy). Tasks it skipped that were ahead of the
chosen one get `incrementPriorityDueToAging()` (+1, max 14).

**Capacity and skill formulas (verified):**

- Primary skill Agility (speed bonus on level up), secondary Adaptability (`BuildingModules.COURIER_WORK`).
- `getMaxParallelDeliveries() = 1 + Adaptability / 5` (integer division), `JobDeliveryman` line ~513.
- Pickup carry limit (`EntityAIWorkDeliveryman#cannotHoldMoreItems`, line 268): unlimited at max hut level,
  otherwise `stacks >= 2^(level-1) + 1` triggers a dump. That is **L1 2, L2 3, L3 5, L4 9, L5 unlimited**.
  The wiki's "L3: 4, L4: 5" does **not** match the 1.1.1420 source.
- The "huts visited before returning" description of Adaptability on the wiki matches the parallel-delivery
  limit above, which only batches tasks with the **same target**.

**Courier queue facts used by Phase 2** (verified): a courier never looks at the Warehouse queue while its own
queue is non-empty; `getTaskListWithSameDestination` groups same-destination deliveries from anywhere in its
queue (up to `getMaxParallelDeliveries` per trip); `decide()` handles a delivery or pickup at the head of the queue
in order. When a courier is not working for `getInactivityLimit()` (600) citizen updates,
`JobDeliveryman#triggerActivityChangeAction(false)` marks **every** task in its queue FAILED
(`CitizenData` line ~1681). A dead token (request gone) at the head of a courier's queue makes `decide()` loiter
forever, because only `finishRequest` removes it.

## 3. Warehouse

| Piece | Where |
| --- | --- |
| Building | `core/colony/buildings/workerbuildings/BuildingWareHouse.java` (max level 5, `canSort()` at level >= `DEFAULT_REQUIRED_SORT_LEVEL` = 3, `MAX_STORAGE_UPGRADE = 3`) |
| Tile entity / rack index | `api/tileentities/AbstractTileEntityWareHouse.java`, `core/tileentities/TileEntityWareHouse.java` (`hasMatchingItemStackInWarehouse` overloads) |
| Request queue | `core/colony/buildings/modules/WarehouseRequestQueueModule.java`: a plain `ArrayList<IToken<?>>` exposed by **public** `getMutableRequestList()` and persisted by the module |
| Courier assignment | `core/colony/buildings/modules/CourierAssignmentModule.java` (`getAssignedCitizen()`; auto-hire of couriers that have no Warehouse) |
| Couriers per level | `WAREHOUSE_COURIERS` module; the per-level maximum was not traced to a constant (**UNVERIFIED**, wiki: 2 per level) |
| Minimum stock | `core/colony/buildings/modules/MinimumStockModule.java` |
| Where Warehouse deliveries start (Phase 3) | `AbstractWarehouseRequestResolver#getFollowupRequestForCompletion` creates one `Delivery` per matching stack, with **start = the rack position** (`TileEntityWareHouse#getMatchingItemStacksInWarehouse` returns stack + container pos) and the stack copy as quantity. Nothing is reserved: two requests resolved close together can both point at the same stack |
| What a courier does at the rack | `EntityAIWorkDeliveryman#prepareDelivery` walks to `Delivery#getStart()`, calls `addConcurrentDelivery` and `gatherIfInTileEntity`, which only takes items when `rack.getCount(new ItemStorage(stack)) >= stack.getCount()` (per rack half). Otherwise `JobDeliveryman#finishRequest(false)` sets the request FAILED, which `StandardRequestManager` handles like a cancel (`onRequestCancelled`) |
| Rack API | `api/tileentities/AbstractTileEntityRack`: `getCount(ItemStorage)`, `getFreeSlots()`, `getInventory()`, `getOtherChest()`. Each half of a double rack has its own inventory and is its own entry in `getContainers()` |
| Put-away | `TileEntityWareHouse#dumpInventoryIntoWareHouse` chooses the rack; there is no hook to choose it from outside, so zones and slotting can only advise (docs/02 section 4) |
| Multiple warehouses | `IRegisteredStructureManager#getWareHouses()` returns a list; couriers only use the Warehouse they are assigned to (`JobDeliveryman#findWareHouse`). The config switch that allows more than one was **not found** in `ServerConfiguration` (**UNVERIFIED**) |

## 4. Postbox and Stash

- `core/colony/buildings/workerbuildings/PostBox.java`: no resolvers of its own (`createResolvers()` returns an
  empty list), max level forced to 1 for its minimum-stock feature. Player orders are ordinary requests
  delivered by couriers; Colony Freight detects them by the target building type `minecolonies:postbox`.
- `core/colony/buildings/workerbuildings/Stash.java`, `core/tileentities/TileEntityStash.java`: a building that
  only creates pickups.

## 5. Building inventory and pickups

`core/colony/buildings/AbstractBuilding.java#createPickupRequest` (line ~1532): priority = the hut's pickup
priority (or 10 when forced), and `pickUpDay = colony day + max(0, (10 - priority) - qty / 16)`. Low-priority
huts therefore wait days; the courier subtracts 100 from pickups that are not due yet.

## 6. Crafting chains

`core/colony/requestsystem/resolvers/core/AbstractCraftingProductionResolver.java`,
`PublicWorkerCraftingRequestResolver`, `PrivateWorkerCraftingRequestResolver` and the production variants;
recipe storage in `core/colony/buildings/modules/CraftingWorkerBuildingModule.java`. Ingredients are child
requests of the crafting request; finished goods are picked up through the Pickup path. Phase 1 does not touch
crafting. (Ingredient reservation internals were not traced: **UNVERIFIED**, needed for Phase 3 reservations.)

## 7. Modules and windows

- Registry: `api/colony/buildings/registry/BuildingEntry.java` with `ModuleProducer`; MineColonies' registries
  are created in `apiimp/CommonMinecoloniesAPIImpl.java` (`minecolonies:buildings`, jobs, ...). Addons can register
  **new** buildings and jobs into these registries.
- Adding a tab to an existing building: `BuildingEntry#getModuleProducers()` is public and returns the entry's
  own `ArrayList` (built in `BuildingEntry.Builder`), and both `produceBuilding` and `produceBuildingView` read
  that list each time a building or view is created. A `ModuleProducer` may have a `null` server module; MineColonies
  itself does this for view-only tabs (`BuildingModules.WORKORDER_VIEW` "workorderlist", `UNIVERSITY_RESEARCH` "university_research",
  "craft_task_view"). A view-only module is never written to the building's NBT and never synced, so a save
  without Colony Freight loads unchanged (`AbstractBuilding` only reads module keys it knows). The phase 0 draft
  ruled this out as "not a supported extension point"; Scott's answer to Q2 (Dispatch inside the Warehouse
  window) made it the best option. It is not documented as an extension point by MineColonies (risk R14).
- Module tabs: `AbstractBuildingWindow` adds one sidebar tab per module view whose `isPageVisible()` is true,
  with `getIconResourceLocation()` and `getDesc()`; the tab opens `getWindow()`. Module windows extend
  `core/client/gui/AbstractModuleWindow` (core class).
- Warehouse modules: `ModBuildingsInitializer` registers `warehouse` with `WAREHOUSE_COURIERS`, `WAREHOUSE_OPTIONS`,
  `MIN_STOCK`, `WAREHOUSE_REQUEST_QUEUE`; `ModBuildings.wareHouse` is a `DeferredHolder<BuildingEntry, BuildingEntry>`.
- Building ids: `api/colony/buildings/ModBuildings.java` (`builder`, `guardtower`, `barracks`, `barrackstower`,
  `archery`, `combatacademy`, `cook`, `hospital`, `postbox`, `warehouse`, `deliveryman`, `stash`, ...).
- Window tab injection without Mixins was proven in Colony Relations (`ScreenEvent.Init.Post` + BlockUI Loader).

## 8. Overlapping addons

None of Create: Colony Logistics, Supply Lines, Create: MineColonies Link, the MineColonies Compatibility addon,
ColonyLink, the Modernization update or Transit Networks is in the Arcanus Ex Machina pack (checked
`pack/manifest.json` on `chore/repo-scaffold`; Create 6.0.10, AE2 19.2.20 and Refined Storage 2.0.9 are). Their
mod ids and the classes they Mixin could not be checked against a jar: **UNVERIFIED**. Colony Freight's
Phase 1 coexistence argument does not depend on them: it never takes a request away from MineColonies, so any
addon that resolves requests through MineColonies' API keeps working (docs/07).

## 9. Existing formulas used by the design

Courier pick score (section 2), parallel deliveries `1 + Adaptability/5`, carry stacks `2^(L-1)+1`, pickup day
`(10 - priority) - qty/16`, native priorities 10/13/14/15, resolver suitability `max(d/10,1) + queue`.

## 10. Extension points, safest first

| Rank | Extension point | Kind | Used in |
| --- | --- | --- | --- |
| 1 | `IColonyManager.getAllColonies`, `IColony.getRequestManager/getCitizenManager/getRaiderManager().isRaided()/getServerBuildingManager().getWareHouses()/getBuilding(pos)` | public API | Phase 1 |
| 2 | `IRequestManager.getRequestForToken`, `IRequest.getState/getRequest/getRequester`, `Delivery/Pickup` getters, `AbstractDeliverymanRequestable.getPriority/getMaxAgingPriority` | public API | Phase 1 |
| 3 | NeoForge events (`ServerTickEvent.Post`, `RegisterCommandsEvent`, `AddReloadListenerEvent`), SavedData | loader API | Phase 1 |
| 4 | Register new buildings/jobs in MineColonies registries; building `createResolvers()`; `onProviderAddedToColony` | public API, supported addon path | Phase 2-5 |
| 5 | `AbstractDeliverymanRequestable.incrementPriorityDueToAging()` | public method, writes MineColonies data (same write MineColonies' aging makes) | Phase 1, config `boostCritical` |
| 6 | `WarehouseRequestQueueModule.getMutableRequestList()` reorder + `markDirty()`; `CourierAssignmentModule.getAssignedCitizen()`; `JobDeliveryman.getTaskQueue()` | public methods on **core** (non-API) classes | Phase 1 |
| 6b | A courier's own task queue: token read from `JobDeliveryman#serializeNBT` (public) under `NbtTagConstants.TAG_RS_DMANJOB_DATASTORE`, store fetched with `IRequestManager#getDataStoreManager().get(token, TypeConstants.REQUEST_SYSTEM_DELIVERY_MAN_JOB_DATA_STORE)` (API types), then `IRequestSystemDeliveryManJobDataStore#getQueue()` | public API types, but relies on an NBT key of a core class | Phase 2 |
| 7 | View-only module appended to the Warehouse's `BuildingEntry#getModuleProducers()` list (public getter on an API class, mutable list; not a documented extension point) | public API, undocumented use | Dispatch tab (Q2) |
| 7b | BlockUI window/tab injection via `ScreenEvent.Init.Post` | client event | fallback for rank 7; other windows in Phase 6 |
| 4a | Own building in `minecolonies:buildings` (`BuildingEntry.Builder`), own hut block (`AbstractBlockHut`), own block entity type built on `TileEntityColonyBuilding` | public API + public constructor of a core class | Phase 4 Depot (section 11) |
| 4b | Module implementing `ICreatesResolversModule`; resolver factory registered with `StandardFactoryController#registerNewFactory` | public API | Phase 4 Depot resolver (section 11) |
| 4c | Building-level `Stack` request (`IBuilding#createRequest`) | public API | Phase 4 replenishment |
| 4d | Style pack inside the mod jar (`blueprints/colonyfreight/freight/`) | Structurize loader feature | Phase 4 Depot blueprints |
| 8 | Changing courier AI, carry capacity or speed formulas | would need reflection or Mixin | **not used** |

Ranks 6 and 6b are the fragile ones: core classes can change between MineColonies versions. It is isolated in
`core/DispatchService.java`, and the CI build compiles against the exact MineColonies jar, so a signature change
fails the build instead of the game.

## 11. Phase 4 verified facts (Depot building)

Checked against MineColonies 1.1.1420 (tag `v1.21.1-1.1.1420`) and Structurize 1.0.840 (tag `v1.21.1-1.0.840`,
the pack's file 9680037). Paths are relative to each repository's `src/main/java`.

**Registering a building**
- The building registry key is `minecolonies:buildings` (`com/minecolonies/apiimp/CommonMinecoloniesAPIImpl.java`,
  constant `BUILDINGS`); MineColonies itself fills it with a `DeferredRegister<BuildingEntry>`. An addon can use its
  own `DeferredRegister` on the same key.
- `com/minecolonies/api/colony/buildings/registry/BuildingEntry.java`: `Builder#setBuildingBlock`,
  `setBuildingProducer(BiFunction<IColony, BlockPos, IBuilding>)`, `setBuildingViewProducer(Supplier<BiFunction<IColonyView, BlockPos, IBuildingView>>)`,
  `setRegistryName`, `addBuildingModuleProducer`, `createBuildingEntry()`. The display name key is
  `com.<namespace>.building.<path>`.
- `com/minecolonies/api/tileentities/MinecoloniesTileEntities.java`: the shared `colonybuilding` block entity type
  accepts only MineColonies' own huts (`ModBlocks.getHuts()`), so an addon hut needs its own type.
  `com/minecolonies/core/tileentities/TileEntityColonyBuilding.java` has a public constructor that takes the type,
  and its `registryName` field is public. `com/minecolonies/api/blocks/AbstractBlockHut.java#getRegistryName` is
  overridable; `com/minecolonies/core/event/ClientEventHandler.java#getFullBuildingName` reads the hut's namespace
  for the mod name, so addon huts are anticipated.
- `AbstractBlockHut#setup` places the hut and takes the level from the blueprint name (`<name><level>.blueprint`).
- Unknown building type on load (mod removed): `com/minecolonies/core/colony/buildings/registry/BuildingDataManager.java`
  logs "Unknown building type" and skips that building; the colony loads.
- Racks inside a building become its containers (`com/minecolonies/core/colony/buildings/AbstractBuildingContainer.java#registerBlockPosition`);
  `getContainers()` includes the hut itself (the hut block entity extends `TileEntityRack`).
- A building with no worker can use `com/minecolonies/core/colony/buildings/views/EmptyView.java`, whose window
  (`com/minecolonies/core/client/gui/WindowHutMinPlaceholder.java`) shows module tabs.

**How a request finds its resolver**
- `com/minecolonies/core/colony/requestsystem/management/handlers/RequestHandler.java` sorts resolvers by
  `-getPriority()` and stops at the first priority level that resolves. Constants in
  `com/minecolonies/api/util/constant/RSConstants.java`: default 100, building 200, Warehouse 150, crafting 125,
  retrying 50.
- `com/minecolonies/core/colony/requestsystem/resolvers/WarehouseRequestResolver.java` returns an empty list
  (nothing to wait for) when the Warehouse holds enough, then creates one `Delivery` per rack stack (start = rack)
  in `getFollowupRequestForCompletion`. It casts to `TileEntityWareHouse`, which is why a Depot cannot reuse it.
- Buildings get resolvers from modules implementing `ICreatesResolversModule`
  (`com/minecolonies/api/colony/buildings/modules/ICreatesResolversModule.java`).
- Factories: `com/minecolonies/api/colony/requestsystem/StandardFactoryController.java#registerNewFactory` throws
  `IllegalArgumentException` "Cannot register two factories with the same serialization id!" on a clash.
  MineColonies' own ids run from 1 to 60; the Depot resolver factory uses 31401.
- A resolver whose factory is missing on load (mod removed): `StandardRequestManager#executeDeserializationStepOrMarkForUpdate`
  sets the manager's version to -1, and `UpdateHandler` runs MineColonies' reset steps (`ResetRSTo...`) on that load.
- Building-level requests: `IBuilding#createRequest(requested, false)` stores them under citizen id -1;
  `Stack` has a public 7-argument constructor (stack, matchDamage, matchNBT, result, count, minCount, canBeResolvedByBuilding).

**Blueprints and style packs (Structurize)**
- `com/ldtteam/structurize/storage/ServerStructurePackLoader.java` and `ClientStructurePackLoader.java` list
  `blueprints/<modid>/` inside every mod jar and load each folder with a `pack.json` as an immutable pack
  (`StructurePacks#discoverPackAtPath`). `pack.json` keys (`StructurePackMeta.java`): name, icon, authors, desc,
  mods, version, pack-format (1).
- Blueprint file (`com/ldtteam/structurize/blueprints/v1/BlueprintUtil.java`): gzip-compressed NBT with version
  (byte 1), size_x/size_y/size_z (short), palette (block states), blocks (int array, two palette indexes per int,
  order y, z, x), tile_entities (with x/y/z shorts), entities, required_mods, name, architects, mcversion, and
  `optional_data.structurize.primary_offset` (the anchor, i.e. the hut).
- A real MineColonies hut block entity in a blueprint (medievaloak `warehouse1`) carries `blueprintDataProvider`
  (schematicName, corner1, corner2 relative to the hut, pack, path, posTagMap), `type`, `pack` and `path`. The
  Colony Freight generator writes the same keys (docs/05).

## 12. Phase 5 verified facts (Freight Dock, companions)

Checked against MineColonies 1.1.1420 (tag `v1.21.1-1.1.1420`) and FancyModLoader branch `1.21.1` (NeoForge
21.1.x ships FML 4.0.x). Paths are relative to each repository's `src/main/java`.

**Pickups (how the Dock gets emptied)**
- `com/minecolonies/core/colony/buildings/AbstractBuilding.java#createPickupRequest(qty, force)`: with `force` the
  request's priority is `getMaxBuildingPriority(true)`. If the building already has an open pickup it returns false
  and makes no new one (it tries to add `qty` to an IN_PROGRESS pickup, but the check `req instanceof Pickup` tests
  the token, not the request, so in 1.1.1420 that branch does not run). A new pickup is due on day
  `colony.getDay() + max(0, (10 - getPickUpPriority()) - qty / 16)`.
- `AbstractBuildingContainer#alterPickUpPriority(value)` adds `value` to the unscaled pickup priority and clamps it
  to 0..10 (`MAX_BUILDING_PRIORITY`). Default is 5, so a pickup of under 80 items waits up to 5 days unless the
  priority is raised. The Dock raises it once by 10 (so it is 10 and the pickup is due the same day).
- `com/minecolonies/core/entity/ai/workers/service/EntityAIWorkDeliveryman.java#pickupFromBuilding` walks
  `getItemHandlerCap()` of the building slot by slot (all racks plus the hut) and takes everything that is not
  needed by the building itself; one pickup continues over several dump trips until the slots are walked.
- `com/minecolonies/core/tileentities/TileEntityStash.java` asks for a pickup with
  `createPickupRequest(Constants.STACKSIZE, true)` whenever it is not empty. The Freight Dock follows this pattern.
- `IBuilding#getOpenRequestsByRequestableType()` keyed by `TypeConstants.PICKUP` tells whether a pickup is open.

**Citizens**
- `ICitizenData#getPartner()` (nullable) and `ICitizenManager#getCivilian(int)` are API; used for the native
  spouse pairing fallback (docs/03 4.3).

**InterModComms (FancyModLoader `loader/src/main/java/net/neoforged/fml/InterModComms.java`)**
- `InterModComms.sendTo(senderModId, modId, method, Supplier<?>)` returns false when the target mod is not loaded.
- Messages are `IMCMessage(senderModId, modId, method, messageSupplier)` records, sent during
  `InterModEnqueueEvent` and read with `getIMCStream()` during `InterModProcessEvent`
  (`net.neoforged.fml.event.lifecycle`). Both run on the mod bus before the server starts, so server config
  values are read only later, when a link is used.
