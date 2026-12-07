# 00 Ground Truth (Phase 0)

Everything below was read in source, not assumed. Versions: MineColonies **1.1.1420** (git tag `v1.21.1-1.1.1420`, the pack's CurseForge file 9624268), Structurize **1.0.840** (tag `v1.21.1-1.0.840`, file 9680037), NeoForge 21.1.x, Minecraft 1.21.1. Paths are relative to each repository's `src/main/java`.

MineColonies' own `AGENTS.md` says it does not support addons that patch its internals (Mixins, invasive reflection). Colony Nations therefore uses only the public API (`com.minecolonies.api`), MineColonies' event bus, Structurize's public placement API and NeoForge events. Section 7 lists every call.

## 1. Can a mod create a colony without a player? (spec item 1)

Yes, with a FakePlayer.

- `com/minecolonies/api/colony/IColonyManager.java:50` `IColony createColony(ServerLevel w, BlockPos pos, Player player, String colonyName, String pack)`.
- Implementation `com/minecolonies/core/colony/ColonyManager.java:113`: casts the player to `ServerPlayer`, calls `colony.getPermissions().setOwner(player)`, adds the player as an *important* player and a *close subscriber*, then `ChunkDataHelper.claimColonyChunks(...)` claims `initialColonySize` (default 4) chunks around the centre.
- NeoForge `FakePlayer` extends `ServerPlayer`, so `FakePlayerFactory.get(level, profile)` works. Colony Nations then removes the fake owner with `IColonyPackageManager#removeImportantColonyPlayer` and `#removeCloseSubscriber` (`api/colony/managers/interfaces/IColonyPackageManager.java:83,90`) so it never keeps the colony awake.
- `createColony` does **not** check `minColonyDistance`; Colony Nations enforces its own `minColonyDistance` (default 500 blocks).
- Permissions: `IPermissions#setOwner`, `setOwnerAbandoned()` (owner becomes a random UUID named "[abandoned]"), `addPlayer(UUID, String, Rank)`, `setPlayerRank(UUID, Rank, Level)` (fires `ColonyPlayerRankChangedModEvent`). Ranks are per player; there is no colony-to-colony rank.

## 2. Does a colony with nobody near cost anything? (spec item 2)

No. `com/minecolonies/core/colony/Colony.java` around lines 393-446, `updateState()` every 100 ticks:

| State | When | Ticking |
|---|---|---|
| ACTIVE | a close subscriber exists (a player inside/near the colony), or >40 loaded chunks and an important player | full |
| UNLOADED | an important player (online owner/officer) or the force-load timer | child time and chunk timers only, slow tick every 500 ticks |
| INACTIVE | otherwise | none |

Players become close subscribers when they enter claimed chunks (`core/event/EventHandler.java` ~240-280) and owners/officers become important on login (~350). With the fake owner removed (item 1), an AI colony is INACTIVE whenever no player is near: zero cost. `processOfflineTime` runs on buildings after more than one hour offline.

## 3. Native colony diplomacy (spec item 3)

MineColonies 1.1.1420 already has colony-to-colony relations, built on gate houses:

- `api/colony/connections/IColonyConnectionManager.java`: `getDirectlyConnectedColonies`, `getIndirectlyConnectedColonies`, `triggerConnectionEvent(ConnectionEvent)`, `getColonyDiplomacyStatus(id)`.
- `DiplomacyStatus` ALLIES / NEUTRAL / HOSTILE; `ConnectionEventType` ALLY_REQUEST, ALLY_CONFIRMED, FEUD_STARTED, NEUTRAL_SET, DISCONNECTED.
- A status only applies between *connected* colonies. ALLIES enables `TeleportToColonyMessage`. The Town Hall has an "alliances" page (`WindowAlliancePage`, `layoutalliance.xml`).
- Older constants (`LIST_ALLIES`, `CompactColonyReference`) exist but are unused.

Decision: Colony Nations keeps its own relation model (opinion, trust, treaties) and, when `mirrorNativeAlliance` is on and two colonies are connected, mirrors an Alliance treaty into the native status (Phase 3).

## 4. Placing buildings and setting their level (spec item 4)

- A hut block registers its building in `AbstractColonyBlock#setPlacedBy` (`api/blocks/AbstractColonyBlock.java:250-276`): if a colony claims the position, `colony.getServerBuildingManager().addNewBuilding(hut, world)`.
- During a Structurize paste, `core/placementhandlers/HutPlacementHandler.java:101-103` calls `setPlacedBy` only when `placementContext.fancyPlacement()` is true. Colony Nations pastes with fancy placement.
- `api/util/CreativeBuildingStructureHandler.java` (constructors with a `Blueprint` or a `Future<Blueprint>`), queued as `new PlaceStructureOperation(new StructurePlacer(handler), player)` with `Manager.addToQueue` (Structurize spreads the blocks over ticks, `maxOperationsPerTick`).
- Setting the level after a paste, exactly as MineColonies' creative paste does (`api/blocks/AbstractBlockHut.java` ~265-296): `building.getTileEntity().setColony(colony)`, `setStructurePack`, `setBlueprintPath`, `setBuildingLevel`, `setRotationMirror`, `onUpgradeComplete(blueprint, level)` (`api/colony/buildings/IBuilding.java:217`, `ISchematicProvider`).
- Building ids: `api/colony/buildings/ModBuildings.java` (`residence`, `townhall`, `farmer`, `builder`, `lumberjack`, `miner`, `warehouse`, `guardtower`, `barracks`, `tavern`, `library`, `university`, ...). Residence capacity = building level (`core/colony/buildings/modules/LivingBuildingModule#getModuleMax`).

## 5. Blueprints and style packs (spec item 5)

- `com/ldtteam/structurize/storage/StructurePacks.java`: packs keyed by the `name` in `pack.json` ("Medieval Oak"). `hasPack`, `getStructurePack`, `findBlueprint(packId, "residence1")` / `findBlueprintFuture` (walks the pack, matches the file name), `getBlueprint(pack, Path, provider)` / `getBlueprintFuture`, `StructurePackMeta#getSubPath(Path)`.
- **A `Future<Blueprint>` that is not done makes placement a silent no-op**: `AbstractStructureHandler#hasBluePrint` is false, and `CreativeBuildingStructureHandler.loadAndPlaceStructureWithRotation` then skips queueing. Colony Nations waits for every future before creating the colony.
- The synchronous `StructurePacks` methods block on `waitUntilFinishedLoading()`; Colony Nations uses the `*Future` variants so the server thread never waits.
- `BlueprintTagUtils.getGroundAnchorOffset(blueprint, default)` gives the ground level relative to the anchor (1 = ground one block below the anchor).
- MineColonies 1.1.1420 ships 23 packs. Checked: every building profile name (`residence1`, `farmer1`, ...) exists in Medieval Oak; some packs lack some huts (Desert Oasis, Shire, Colonial), so each building tries the culture's packs in turn and then Minecolonies Original. All 22 style packs named by the 5 cultures exist.

## 6. Chunks, biomes and heights without loading (spec item 6)

- Biome of a never-generated position: `ServerChunkCache#getGenerator().getBiomeSource().getNoiseBiome(qx, qy, qz, randomState().sampler())` (what `ServerLevel#getUncachedNoiseBiome` does).
- Planned surface height: `ChunkGenerator#getBaseHeight(x, z, WORLD_SURFACE_WG, level, randomState)`.
- Explored or not: chunk NBT `InhabitedTime`, read asynchronously from the region file with `ServerChunkCache.chunkMap.read(ChunkPos)` (the vanilla I/O worker; the chunk is not loaded). A chunk with no NBT was never generated.
- Vanilla structures: `ChunkAccess#getAllStarts` / `getAllReferences` on loaded chunks.
- NeoForge 1.21.1 conventional biome tags used by the cultures: `c:is_plains`, `c:is_forest`, `c:is_taiga`, `c:is_snowy`, `c:is_desert`, `c:is_savanna`, `c:is_badlands`, `c:is_jungle`, `c:is_swamp`, `c:is_mountain`, `c:is_hill`, `c:is_ocean`, `c:is_river`, `c:is_hot/overworld`, `c:is_cold/overworld`, `c:is_temperate/overworld`, `c:is_icy`, `c:is_birch_forest`, ...

## 7. Events and hooks (spec item 7)

MineColonies event bus (`IMinecoloniesAPI.getInstance().getEventBus()`): ColonyCreated / Deleted / NameChanged / FlagChanged / PlayerRankChanged / TeamColorChanged / ViewUpdated, BuildingAdded / Removed / Construction, CitizenAdded / Buried / Died / JobChanged / Removed, PlayerEntering / Leaving, ColonyManagerLoaded / Unloaded, CustomRecipesReloaded. There is **no raid event**; poll `colony.getRaiderManager().isRaided()`.

Research: `IColony#getResearchManager().getResearchTree()` (`ILocalResearchTree#getResearchInProgress`, `finishResearch`, `isComplete`; `ILocalResearch#setProgress`) makes the Research Exchange treaty feasible.

Town Hall modules are fixed when the building registry is built (no supported addon hook), so the Nations tab is added like Colony Trade's: `ScreenEvent.Init.Post` + BlockUI `Loader`. Colony Trade re-spaces the Town Hall bookmarks (ids actions, infopage, permissions, citizens, happiness, alliances, settings, colonytrade; first y 73, last y at most 225); Colony Nations' listener runs at `EventPriority.LOWEST` and lays the column out again including both tabs.

Every MineColonies/Structurize call Colony Nations makes:

| Call | Where |
|---|---|
| `IColonyManager#createColony, getColonyByDimension, getClosestColony, getAllColonies` | Materializer, SiteWatcher, RealColonies, MineColoniesHooks |
| `IColonyPackageManager#removeImportantColonyPlayer, removeCloseSubscriber` | Materializer |
| `IRegisteredStructureManager#getBuilding, getBuildings` | Materializer, RealColonies |
| `ISchematicProvider#setStructurePack, setBlueprintPath, setBuildingLevel, setRotationMirror`, `IBuilding#onUpgradeComplete`, `AbstractTileEntityColonyBuilding#setColony` | Materializer |
| `IColony#isActive, getCitizenManager().getCurrentCitizenCount, getPermissions().getOwner` | AwakeTracker, RealColonies, MineColoniesHooks |
| `IMinecoloniesAPI#getConfig().getServer().initialColonySize`, `#getEventBus` | Materializer, MineColoniesHooks |
| `CreativeBuildingStructureHandler`, `StructurePlacer`, `PlaceStructureOperation`, `Manager.addToQueue`, `ITickedWorldOperation` | Materializer |
| `StructurePacks#hasPack, findBlueprintFuture, getBlueprintFuture, getStructurePack().getSubPath`, `BlueprintTagUtils#getGroundAnchorOffset` | Materializer, Construction |
| `IRegisteredStructureManager#hasTownHall, getTownHall`, `ISchematicProvider#getCorners, getStructurePack, getBlueprintPath, getRotationMirror`, `IBuilding#getBuildingLevel, getBuildingType` | Construction (Phase 2) |
| `IColony#isCoordInColony(Level, BlockPos)` (loads the chunk: only called on loaded chunks) | Construction |
| `IBuilding#registerBlockPosition(BlockState, BlockPos, Level)` | BlockRegistration (founding, new buildings, one-time repair) |
| `ICitizenManager#spawnOrCreateCivilian, getMaxCitizens, removeCivilian`, `ICitizenData#getJob, getWorkBuilding, isChild, getEntity` | TownKeeper, Removal |
| `IColony#getSettings().getSetting / updateSetting(BuildingTownHall.MOVE_IN, new BoolSetting(false, true), null)` | Removal (**core classes** `BuildingTownHall`, `BoolSetting`: the "move in" setting has no API key) |
| `IColonyManager#deleteColonyByDimension(id, false, dimension)` | Removal (REMOVE mode) |
| `IPermissions#getRank(UUID), getRank(Player), getRankFriend, getRankNeutral, addPlayer(UUID, name, Rank), removePlayer(UUID)`, `Rank#getId, isColonyManager` | DiplomacyService (Phase 3: who may use the Nations page; Friend rank under open borders) |
| `IColonyConnectionManager#getDirectlyConnectedColonies, getIndirectlyConnectedColonies, getColonyDiplomacyStatus, triggerConnectionEvent(new ConnectionEvent(id, name, ALLY_CONFIRMED or NEUTRAL_SET))` | DiplomacyService (native alliance mirroring; only for colonies joined by gate houses, item 3) |
| `IColony#getServerBuildingManager().getWareHouses()`, `IWareHouse#getID, getContainers`, `AbstractTileEntityRack#getInventory` (racks and the warehouse hut itself), `IColony#getRequestManager().onColonyUpdate(IDeliverable#matches)`, `IColony#getCenter, getName, getDimension` | core/WarehouseStore, TradeService (Phase 4: caravans unload into and contracts take from the warehouse) |
| `IColony#getResearchManager().getResearchTree().getResearchInProgress()`, `ILocalResearch#getProgress, setProgress, getBranch, getId, getDepth`, `IGlobalResearchTree#getInstance().getBranchData(branch).getBaseTime(depth)`, `IResearchManager#markDirty` | core/ProjectService (Phase 5: academy research speed) |
| `IColony#getRaiderManager().willRaidTonight()`, `IColony#getPermissions().getOwner()` | core/ProjectService (Phase 5: watchtower raid warning) |
| `ICitizenData#getCitizenHappinessHandler()`, `ICitizenHappinessHandler#getModifier, addModifier`, `ExpirationBasedHappinessModifier`, `StaticHappinessSupplier` (MineColonies drops unknown modifier ids on load, `CitizenHappinessHandler#read`, so it is re-applied every minute) | core/EventService (Phase 6: event happiness) |
| `ICitizenManager#spawnOrCreateCivilian, getMaxCitizens, getCurrentCitizenCount` | core/EventService (Phase 6: refugees join) |
| `IColonyManager#getBuildingView, getColonyView`, `IColonyView#getClientBuildingManager().getTownHall`, `ITownHallView` (client) | ui/ClientEvents |
| `ICitizenData#getJob().getJobRegistryEntry().getKey()`, `IBuilding#getMaxEquipmentLevel, getOpenRequests(citizenId)`, `IMinecoloniesAPI#getEquipmentTypeRegistry`, `EquipmentTypeEntry#checkIsEquipment, getMiningLevel`, `InventoryUtils#isEquipmentInItemHandler, getItemCountInItemHandler`, `Tool#getEquipmentType, getMinLevel, getMaxLevel, matches, isArmor`, `Stack#getStack, getCount`, `StackList#getStacks, getCount`, `IRequestManager#overruleRequest` (as a player's fulfil in `RequestWindowCitizen`) | core/Provisioner (tools and planting, [16](16-tools-and-planting.md)) |
| `ICommonRegisteredStructureManager#getBuildingExtensions`, `IRegisteredStructureManager#addBuildingExtension, markBuildingExtensionsDirty`, `FarmField#create, getSeed, setSeed, getRadius` (**core class**), `BlockScarecrow#HALF` (**core class**), `ModBlocks#blockScarecrow`, `JobLumberjack#getTree`, `Tree#getSapling, getStumpLocations` (**core classes**), `StructurePacks#getBlueprintsFuture`, `CreativeStructureHandler` (Structurize) | settlement/FarmFields, settlement/FieldPlots, core/Provisioner (MineColonies registers a field only in `BlockScarecrow#setPlacedBy`, which Structurize's paste also calls, if the spot is already claimed, and in `#useItemOn`; a farmer only claims a field with a seed) |
| `WorkOrderDecoration#create(WorkOrderType.BUILD, pack, path, name, pos, RotationMirror, 0)`, `#setBlueprint` (**core class**, `core/colony/workorders/WorkOrderDecoration.java:23`), `IWorkManager#addWorkOrder(order, false), getWorkOrder(id), removeWorkOrder`, `IWorkOrder#getID, getLocation, getStructurePath, getRotationMirror`, `IJob#isGuard`; Structurize `StructurePacks#getBlueprintFuture`, `Blueprint#setRotationMirror, getBlockInfoAsList, getPrimaryBlockOffset`, `RotationMirror.NOT_MIRRORED`, `CreativeStructureHandler`, `StructurePlacer`, `PlaceStructureOperation`, `Manager#addToQueue` | core/OutpostWallWorks (Outposts Phase 2b part 3: wall pieces as decoration work orders, as MineColonies' `DecorationBuildRequestMessage` queues one; `addWorkOrder` refuses an order outside the claim, `WorkManager.java:286-305`; AI pieces pasted; wall checks; see [outposts/design.md](outposts/design.md) 7.6 to 7.9) |
| `AbstractWindowTownHall`, `BuildingTownHall.View` (**core classes**, client) and BlockUI `Loader, BOScreen, BOWindow, Pane, Button, Text, ScrollingList` | ui/TownHallTabs, ui/WindowNations (the Nations page, built like Colony Trade's Trade page) |

## 8. Overlapping addons (spec item 8)

None of these is in the pack (checked `pack/manifest.json`). Details in [07-compatibility.md](07-compatibility.md).

| Mod | Source checked | What overlaps |
|---|---|---|
| Dynasty | no public source (posts only, snapshot builds) | NPC villages that build themselves, diplomacy map, caravans, war raids |
| Tensura x MineColonies | GPL-3, TimelyBull/tensura_minecolonies, 11 Mixins | faction villages via a vanilla Structure, "faux towns" pasted then huts stripped, Diplomacy/Alliance/Covenant tiers; needs MineColonies 1.1.1368 |
| Colonies at War | GPL-3, Lovkar-Squid/colonies-at-war 0.3.0, no Mixins | War Room building, standing per colony pair (war at -40), alliance convoys, WarBridge API |
| War 'N Taxes | MIT, no public source; Modrinth lists 1.20.x Forge | taxes, war by command, vassal tribute. **I cannot confirm a 1.21.1 NeoForge build.** |
| Trade Post | GPL-3, armele/mctradepost-retro, NeoForge 1.21.1, no Mixins | Trade Coins, trade routes by road/rail/water, a Town Hall tab via ScreenEvent |
| ColonyAutopilot | GPL-3, Back-wards/ColonyAutopilot 1.4, 36 Mixins | automatic work orders, StructurePlacer repairs, "ColonyBucks" |
