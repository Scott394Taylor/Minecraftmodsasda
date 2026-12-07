# Outposts (spec 05): Phase 0 Ground Truth

Answers to spec 05's Phase 0 questions and to the checks listed in the Phase 0 plan (sections 2 and 7), read in source
on 2026-12-07. Anything not read in source is labelled `UNVERIFIED`, with the fallback the design uses.

Pinned versions: Minecraft 1.21.1, NeoForge 21.1.x, MineColonies **1.1.1420** (tag `v1.21.1-1.1.1420`, commit
`eb1f788`), Structurize **1.0.840** (tag `v1.21.1-1.0.840`, commit `4748f22`).

Path conventions:
- MineColonies paths start with `api/` or `core/` and are relative to `src/main/java/com/minecolonies/`.
- Structurize paths start with `structurize:` and are relative to `src/main/java/com/ldtteam/structurize/`.
- Colony Nations paths start with `CN:` and are relative to `mods-src/colonynations/src/main/java/com/aexm/colonynations/`.
- "Core class" marks a MineColonies class outside its `api` package. Colony Nations already uses a few, listed in
  [../00-ground-truth.md](../00-ground-truth.md) section 7.

## Summary

| # | Question | Answer | Mixin? |
|---|---|---|---|
| 1 | Several colonies per owner; colony creation in code; minimum distance | Yes, through `createColony`, which checks neither owner nor distance. MineColonies' own distance rule (8 chunks, free claim square) only guards its UI. Colony Nations' own `minColonyDistance` (500 blocks) **would** refuse an outpost 12-30 chunks away. | No |
| 2 | Refuse a 4th hut before it is placed | No pre-placement event, but every player path checks the colony permission `PLACE_HUTS` first. Switching it off for all ranks of a full outpost refuses the hut before any block changes. Post-hoc undo after `BuildingAddedModEvent` is the safety net. | No |
| 3 | Fixed 2-chunk claim that does not grow | No per-colony setting. Possible only by trimming claims through the claim API after MineColonies makes them; MineColonies re-claims in several places. | No (decision for Scott) |
| 4 | Builder work orders for walls; blueprints; palette | Yes: `WorkOrderDecoration` (core class) through `IWorkManager#addWorkOrder`. The wall must lie inside the outpost's own claim, the builder must belong to the outpost colony, and every segment must be a blueprint file in a structure pack. Structurize has no palette swap. | No |
| 5 | Population cap of 8 | Not settable as a number (recomputed from beds). Enforceable by switching "move in" off, leaving taverns off the whitelist, spawning the garrison in code, and removing extras. | No |
| 6 | Raids and walls; hit points | No block hit points. Raiders use gates when a path exists, otherwise place ladders or break blocks (config). Colony Nations' war is already abstract. | No (HP not recommended) |
| 7 | Removal and ruins | `deleteColonyByDimension(id, canDestroy, dim)`. Ruins that lose no items: keep the colony and empty it, as `Removal` RUINS mode already does. | No |

## 1. Several colonies per owner, creating a colony in code, minimum distance

**One owner, several colonies: yes, in code.**
- `api/colony/IColonyManager.java:50` `IColony createColony(ServerLevel w, BlockPos pos, Player player, String colonyName, String pack)`.
- The implementation (`core/colony/ColonyManager.java:112-141`):
  1. creates the colony, sets the pack and name, and calls `getPermissions().setOwner(player)`;
  2. adds the player as an important player and a close subscriber;
  3. claims chunks with `ChunkDataHelper.claimColonyChunks(w, true, colony, center)` (`:139`).
- It does **not** check whether the owner already has a colony, does **not** check distance, and does **not** post
  `ColonyCreatedModEvent`.
- The one-colony-per-player rule exists only in the Town Hall UI path, `core/network/messages/server/CreateColonyMessage.java`:
  - spawn distance (`:133-149`);
  - `isFarEnoughFromColonies` (`:151-155`);
  - `getIColonyByOwner(world, sender)` must be null (`:156-160`);
  - it is the only place that posts `ColonyCreatedModEvent` (`:177`).
- Colony Nations already relies on this. `CN: settlement/Materializer.java:559-561` creates every AI colony with
  `FakeOwners.get(level, nation)`. The fake UUID comes from the **nation** id (`CN: core/FakeOwners.java:26-29, 40-43`),
  so one FakePlayer already owns every colony of an AI nation.
- `getColonyByOwner` returns the first colony it finds (`core/colony/ColonyManager.java:584-600`). MineColonies' UI
  assumes one colony per owner, which does not matter for a FakePlayer.

**How a player founds a colony** (for the charter flow): the player places a Town Hall with the build tool, then the Town
Hall window sends `CreateColonyMessage`, which refuses a player who already owns a colony (above). So an Outpost Charter
must create the colony in code, not through MineColonies' founding UI.

**Minimum distance: config** (`api/configuration/ServerConfiguration.java`, category `claims`, lines 168-173):

| Key | Default | Range | Used by |
|---|---|---|---|
| `minColonyDistance` | 8 (chunks) | 1-200 | `isFarEnoughFromColonies` (`core/colony/ColonyManager.java:338`), `getMinimumDistanceBetweenTownHalls` (`:603-607`, ×16 blocks) |
| `initialColonySize` | 4 (chunks) | 1-15 | radius of every new colony's claim (`core/util/ChunkDataHelper.java:84`) |
| `maxColonySize` | 20 (chunks) | 1-250 | building claims farther than this from the colony centre are skipped (`core/util/ChunkDataHelper.java:169-178, 216-222`) |
| `mindistancefromworldspawn`, `maxdistancefromworldspawn` | 0, 30000 (blocks) | | `CreateColonyMessage` only |

- `isFarEnoughFromColonies` (`api/colony/IColonyManager.java:133`; `core/colony/ColonyManager.java:336-352`) is false
  in two cases:
  - the closest colony centre is nearer than `max(minColonyDistance, initialColonySize) × 16` blocks (128 by default);
  - any chunk within `initialColonySize` of the site is already owned (`ChunkDataHelper.canClaimChunksInRange`,
    `core/util/ChunkDataHelper.java:121-144`; it loads every chunk in that square).
- Only UI paths call it: `core/placementhandlers/main/SurvivalHandler.java:112`, `CreateColonyMessage.java:151`,
  `GetColonyInfoMessage.java:81`, and the client preview in `core/event/ClientEventHandler.java:424`.

**Would an outpost 12-30 chunks from a settlement be refused?**
- By MineColonies' code path (`createColony`): never.
- By MineColonies' UI rule, if Colony Nations chose to call it: the centre test passes (12 chunks = 192 blocks > 128).
  The claim test fails if the settlement's claims reach into the outpost's 9 x 9-chunk square. A settlement's building
  claims can reach up to `maxColonySize` (20 chunks) from its centre, for example a level 5 Guard Tower claims 5 chunks
  around itself (section 3).
- **By Colony Nations' own check: yes.** `CN: config/NationsConfig.java:261-262` `minColonyDistance` defaults to 500
  blocks (31.25 chunks) and `CN: settlement/Materializer.java:399, 418-426` applies it against every existing colony.
  The outpost founding path needs its own rule (12 chunks or more from a foreign settlement, 30 or less from its own),
  not this check.

**Overlapping claims are a real problem, not a cosmetic one:**
- A new claim never takes a chunk another colony owns. `ChunkClaimData#addColony` keeps the existing owner
  (`api/colony/claim/ChunkClaimData.java:56-71`), and `claimColonyChunks` passes `forceOwnerChange = false`
  (`core/util/ChunkDataHelper.java:82-86, 244-263`).
- A hut joins the colony that owns its chunk (`api/blocks/AbstractColonyBlock.java:250-276`, through
  `getColonyByPosFromWorld`, `core/colony/ColonyManager.java:314-327`). A hub placed in a settlement-owned chunk would
  join the settlement.
- So the founding check must confirm that every chunk in the outpost's claim square is unowned.

**Claims can be read without loading chunks:**
- `IColonyManager#getClaimData(ResourceKey<Level>, ChunkPos)` (`api/colony/IColonyManager.java:488`;
  `core/colony/ColonyManager.java:926-929`) reads a global map. Every colony fills it when it loads
  (`core/colony/Colony.java:877-885`) and when it claims (`claimNewChunk`, `:2017-2024`).
- `IChunkClaimData#getOwningColony()` (`api/colony/claim/IChunkClaimData.java:51`) gives the owner.

## 2. Refusing a 4th hut

**No pre-placement event exists.**
- MineColonies' event bus has only `subscribe` and `post`; nothing can be cancelled (`api/eventbus/EventBus.java`).
- `BuildingAddedModEvent` is posted after the building is registered, has claimed its chunks, and max citizens have
  been recalculated (`core/colony/managers/RegisteredStructureManager.java:560-614`, posted at `:610`).
  It carries only the building (`api/eventbus/events/colony/buildings/AbstractBuildingModEvent.java:32`), not the player.
- The build tool posts NeoForge `BlockEvent.EntityPlaceEvent` only **after** placing the hut, and ignores whether it
  was cancelled (`core/placementhandlers/main/SurvivalHandler.java:176`).

**But every player path checks `PLACE_HUTS` before placing:**

| Path | Check before placement | Where |
|---|---|---|
| Build tool (survival) | `EventHandler.onBlockHutPlaced`: `PLACE_HUTS`, then `canPlaceAt` | `SurvivalHandler.java:145` calls `core/event/EventHandler.java:596-639` (`PLACE_HUTS` at `:630`). The block is placed only at `:164-166` and the item taken at `:214`. |
| Right-click with a hut item | The same method; the `RightClickBlock` event is cancelled | `core/event/EventHandler.java:570-584` (`:582`) |
| Creative paste of a hut blueprint | `canPaste`: `PLACE_HUTS` | `api/blocks/AbstractBlockHut.java:232, 306-339` (`:329`). Skipped when `blueprintbuildmode` is true (`ServerConfiguration.java:199`, default false). |

- When the check fails, nothing is placed and the item stays in the inventory. MineColonies sends its own message,
  `TranslationConstants.PERMISSION_OPEN_HUT` = `tile.blockhut.messagenopermission`
  (`api/util/constant/TranslationConstants.java:872`; sent at `core/event/EventHandler.java:632`). Its English text is
  not in the repository: `UNVERIFIED`.
- The API to switch it:
  - `IPermissions#setPermission(Rank, Action, boolean)` (`api/colony/permissions/IPermissions.java:173`;
    `core/colony/permissions/Permissions.java:271-288`, which marks the colony dirty so the change is saved);
  - `getRanks()` (`IPermissions.java:38`), `getRankOwner()` (`:51`), `getRankOfficer()` (`:57`), `getRankFriend()` (`:75`);
  - `Action.PLACE_HUTS` (`api/colony/permissions/Action.java:12`).
- Ranks belong to one colony (`Permissions.java:59`, an instance field), so other colonies are not affected. By default
  Officer has `PLACE_HUTS` and Owner inherits it (`Permissions.java:174-179`, switch fall-through).
- Builders and pastes are not affected:
  - Structurize's placement posts no block event (no `BlockEvent` anywhere in Structurize's source).
  - MineColonies' hut placement handler registers a pasted hut without a permission check
    (`core/placementhandlers/HutPlacementHandler.java:101-103`).
  - So Colony Nations' own `Materializer` paste still works, and the AI picks at most 3 huts itself.

**Consequence: a 4th hut can be refused before placement, through the public API, with no Mixin.** Colony Nations
switches `PLACE_HUTS` off for every rank of an outpost colony when it holds 3 counted huts, and back on when one is
removed (`BuildingRemovedModEvent`, `RegisteredStructureManager.java:672`).

**Limits of this approach** (for the risk register):
- An op in creative mode bypasses permission checks (`Permissions.java:693-705`; `permissioneventbypassminpermlevel`,
  default 2, `ServerConfiguration.java:193`). This is acceptable: it is an admin action.
- An owner who is a real player can switch the flag back on in the permissions page. The Owner rank always keeps
  `EDIT_PERMISSIONS` (`Permissions.java:255-260`; `canAlterPermission`, `:313-321`).
  - Mitigation: the outpost colony is owned by the faction's FakePlayer, as AI colonies are, and players get Officer
    rank, which has no `EDIT_PERMISSIONS`.
  - Colony Nations also re-applies the flag whenever the count changes.
- Reactivating a deactivated hut block already standing in the claim checks `MANAGE_HUTS`, not `PLACE_HUTS`
  (`core/network/messages/server/ReactivateBuildingMessage.java:76-90`). The post-hoc check below covers it.
- A "fully abandoned" colony grants almost every action to everyone (`Permissions.java:64-80, 638-647, 967-973`). Such a
  colony is no longer an outpost.
- The refusal text is MineColonies' generic "no permission" message, not "Outpost: 3 of 3". The build tool path has no
  hook before placement where Colony Nations could add its own text. Fallback: show "n of 3" in the Outpost window and
  when a player enters the outpost (`PlayerEnteringModEvent`, [../factions/ground-truth.md](../factions/ground-truth.md)
  section 3). Showing it inside MineColonies' build tool window would need a Mixin: not proposed.
- Save safety (Rule 6): the flag is stored in MineColonies' colony save. If Colony Nations is removed, `PLACE_HUTS`
  stays off in outposts. An admin can make a real player the owner with MineColonies' change-owner command
  (`core/commands/colonycommands/CommandChangeOwner.java`), and that owner can switch it on. This belongs in the
  uninstall notes.

**Post-hoc safety net (reactivation, other mods, an op in creative):**
- Undo must wait one tick. In the build tool path, `BuildingAddedModEvent` fires inside `onBlockPlacedByBuildTool`
  (`SurvivalHandler.java:166` calls `api/blocks/AbstractBlockHut.java:103-122`, which calls
  `AbstractColonyBlock#setPlacedBy`, `:250-276`). `SurvivalHandler` then takes the item (`:214`) and looks the building
  up again (`:216-224`). Undoing inside the event makes it log "BuildTool: building is null!" and the item is lost.
- `IBuilding#pickUp(Player)` (`api/colony/buildings/IBuilding.java:422`; `core/colony/buildings/AbstractBuilding.java:838-858`)
  puts the hut item and its level into the player's inventory, then calls `destroy()` and removes the block. It does
  nothing when the inventory is full.
  - Caveat: it writes the colony id onto the item (`IColony#writeToItemStack`, `api/colony/IColony.java:486-489`).
    The build tool refuses an item that carries another colony's id (`SurvivalHandler.java:155-160`, `WRONG_COLONY`),
    so the player could not use that hut item in another colony.
- Better undo:
  1. `IBuilding#destroy()` (`IBuilding.java:118`; `AbstractBuilding.java:401-415`; it releases the building's claims
     and construction tape);
  2. remove the hut block (its inventory drops: `api/blocks/AbstractColonyBlock.java:148-156`; a hut placed a tick
     ago holds nothing);
  3. give or drop a fresh `new ItemStack(hutBlock)` with no colony id.
- The event names no player. The refund goes to the nearest player with permission in the outpost, or drops at the hut
  (design choice).

**Counting rule, facts for the design:**
- `getServerBuildingManager().getBuildings()` includes level-0 huts, which are added when placed (`RegisteredStructureManager.java:560-614`).
- Barracks Towers are child buildings: `ISchematicProvider#hasParent()` (`api/colony/buildings/ISchematicProvider.java:48`),
  `getChildren()` (`:60`). Count only buildings without a parent.
- Post box and stash are buildings that implement `IRSComponent` (`core/colony/buildings/workerbuildings/PostBox.java`,
  `Stash.java`). Default proposed (flag it): they do not count.
- The Town Hall is the hub and does not count. A colony allows only one Town Hall
  (`core/blocks/huts/BlockHutTownHall.java:221-233`).

## 3. Claim radius

**How claims work:**
- **Initial (static) claim.** On creation, a square of radius `initialColonySize` around the centre chunk
  (`core/util/ChunkDataHelper.java:82-86, 244-263`). With the default 4 this is 9 x 9 chunks. The value is global; there
  is no per-colony setting.
- **Hut claims.** Each top-level building claims:
  - a square of `getClaimRadius(level)` chunks around itself;
  - every chunk its footprint touches (`ChunkDataHelper.java:99-110, 196-224`).
- It claims when placed at level 0 (`AbstractBuilding.java:307-313`) and again after every upgrade (`:945-951`). It
  releases the claims when destroyed (`:429`). Chunks farther than `maxColonySize` from the colony centre are skipped.
- The radius is read-only through the API: `IBuilding#getClaimRadius(int)` (`api/colony/buildings/IBuilding.java:153`).
  The values are hard-coded in core classes:

| Building (id) | L0 | L1 | L2 | L3 | L4 | L5 | Source |
|---|---|---|---|---|---|---|---|
| Most huts (default) | 0 | 1 | 1 | 1 | 2 | 2 | `core/colony/buildings/AbstractBuilding.java:654-669` |
| Town Hall (`townhall`) | 0 | 1 | 1 | 2 | 3 | 5 | `core/colony/buildings/workerbuildings/BuildingTownHall.java:191-209` |
| Guard Tower (`guardtower`) | 0 | 2 | 3 | 3 | 4 | 5 | `.../BuildingGuardTower.java:52-67` |
| Barracks (`barracks`) | 0 | 3 if all its towers are level 4 or more, else 2 (every level from 1) | | | | | `.../BuildingBarracks.java:161-181` |
| Barracks Tower (`barrackstower`) | 0 | 0 | 0 | 0 | 0 | 0 | `.../BuildingBarracksTower.java:99-102` |
| Gate House (`gatehouse`) | 0 | 1 | 1 | 2 | 0 | 0 | `.../BuildingGateHouse.java:75-82` |

The spec's "Guard Tower adds 2, 3, 3, 4, 5" and "`initialColonySize` default 4" are confirmed.

**A fixed 2-chunk claim that does not grow: not a setting.** Two ways, neither needs a Mixin:
1. **Trim through the claim API.**
   - `IChunkClaimData#removeColony(int id, LevelChunk)` (`api/colony/claim/IChunkClaimData.java:20`;
     `ChunkClaimData.java:75-97`) drops both the static claim and every building claim of that colony on that chunk.
   - `removeBuildingClaim(int, BlockPos, LevelChunk)` (`IChunkClaimData.java:76`) drops one building's claim.
   - Both are reached through `IColonyManager#getClaimData`, and both need the loaded `LevelChunk`.
   - After `createColony`, remove the ring between radius 2 and `initialColonySize`. After each `BuildingAddedModEvent`
     and `BuildingConstructionModEvent`, remove building claims outside the 5 x 5 square.
   - MineColonies claims again in these places, and Colony Nations would have to trim each time:
     - upgrade completion (`AbstractBuilding.java:949`);
     - backup restore and `/mc colony reclaimchunks` (`core/util/BackUpHelper.java:469-480`,
       `core/commands/colonycommands/CommandReclaimChunks.java:36`);
     - world load, but only if the centre chunk lost its static claim (`core/colony/Colony.java:1070-1075`). Keeping the
       centre ring avoids this one.
   - `removeColony` does not update the colony's set of loaded chunks: the in-game effect is `UNVERIFIED`.
2. **Leave MineColonies' claims alone (proposed default, flag it).** Use the spec's 2 chunks for Colony Nations' own
   outpost footprint (wall and influence) and accept `initialColonySize` (default 4) as the MineColonies claim.
   - Growth is already bounded. The hub is capped at Town Hall level 3 (radius 2 or less). The whitelist can cap Guard
     Tower levels (L5 claims 5).

Decision for Scott: option 1 or 2.

**Interaction with walls (section 4):** builder work orders must lie completely inside chunks the colony owns. With a
2-chunk claim, the walled area can be at most 5 x 5 chunks (80 x 80 blocks) around the hub's chunk.

## 4. Builder work orders for walls; blueprints; palette substitution

**API**
- `IColony#getWorkManager()` (`api/colony/IColony.java:47`) gives `IWorkManager`:
  - `addWorkOrder(IServerWorkOrder, boolean readingFromNbt)` (`api/colony/workorders/IWorkManager.java:103`);
  - `removeWorkOrder(IServerWorkOrder)` (`:21`);
  - `getWorkOrder(int)` (`:47`).
- Decoration orders are built with the core class `WorkOrderDecoration.create(WorkOrderType, packName, path,
  translationKey, BlockPos, RotationMirror, currentLevel)` (`core/colony/workorders/WorkOrderDecoration.java:23`).
- MineColonies' own player path is the model (`core/network/messages/server/DecorationBuildRequestMessage.java:145-181`):
  1. `StructurePacks.getBlueprintFuture`;
  2. `WorkOrderDecoration.create(BUILD, ..., 0)`;
  3. `order.setBlueprint(blueprint, world)`;
  4. optionally `setClaimedBy(builderPos)`;
  5. `addWorkOrder(order, false)`.
- `setBlueprint`, `setClaimedBy` and `loadBlueprint` are on the API interface `IWorkOrder`
  (`api/colony/workorders/IWorkOrder.java:163, 138, 74`).

**Constraints**
1. **Inside the colony.** `WorkManager#addWorkOrder` refuses, with an `OUT_OF_COLONY` message, any non-miner order whose
   blueprint box touches a chunk the colony does not own (`core/colony/workorders/WorkManager.java:286-305`; check at
   `:343-377`).
   - So the wall must lie inside the outpost's own claim.
   - A parent settlement cannot queue the wall either: its work manager checks its own claim.
2. **A builder of the same colony.** `WorkOrderDecoration#canBuild` needs a `BuildingBuilder` of level 1 or more and has
   no distance limit (`WorkOrderDecoration.java:79-95`).
   - `canBeResolved` needs a builder hut with a worker (`core/colony/workorders/AbstractWorkOrder.java:869-878`).
   - Work orders belong to one colony, so the builder must belong to the outpost colony. A Builder's Hut would take one
     of the 3 hut slots unless the design exempts it (open decision).
3. **The blueprint must be a file in a registered structure pack.**
   - The order stores only pack and path. After a restart, `loadBlueprint` reads the file again
     (`AbstractWorkOrder.java:428-447`, then `api/util/ColonyUtils.java:62-70`, then `StructurePacks.getBlueprint`).
   - The bounds check also reads the file (`WorkManager.java:346`). With no file it gets null, and the check passes
     trivially (`ColonyUtils.calculateCorners`, `:116-125`). An order like that would then fail after a restart.
4. **Completion.** A finished order removes itself (`AbstractWorkOrder.java:843`).
   - `BuildingConstructionModEvent` is posted only for `WorkOrderBuilding`
     (`core/entity/ai/workers/AbstractEntityAIStructureWithWorkOrder.java:425-455`).
   - Colony Nations detects a finished segment when `getWorkOrder(id)` returns null.

**Structure packs and blueprints (Structurize)**
- A pack is a folder with `pack.json`. Its fields are `name`, `icon`, `authors`, `desc`, `mods`, `version` and
  `pack-format` (`structurize:storage/StructurePackMeta.java:75-99`).
  - `pack-format` must be 1 (`structurize:storage/StructurePacks.java:45, 668`).
  - Every mod listed in `mods` must be loaded (`:671-678`).
- Packs are discovered once, at server start (`structurize:storage/ServerStructurePackLoader.java:63-140`), from:
  - each mod jar's `blueprints/<modid>/` folder (immutable; `:68-90`; `Constants.BLUEPRINT_FOLDER = "blueprints"`,
    `structurize:api/constants/Constants.java:24`);
  - the game folder's `blueprints/`;
  - client caches.
  
  So Colony Nations can ship wall segment packs inside its jar at `blueprints/colonynations/<pack>/`.
- Generated blueprints:
  - `new Blueprint(sizeX, sizeY, sizeZ, provider)` and `addBlockState(pos, state)`
    (`structurize:blueprints/v1/Blueprint.java:189-202, 250-271`);
  - the full constructor takes a palette list and the structure array (`:152-180`);
  - `BlueprintUtil.writeBlueprintToNBT` (`structurize:blueprints/v1/BlueprintUtil.java:206`) and
    `StructurePacks.storeBlueprint(packName, tag, Path, provider)` (`StructurePacks.java:718-733`) write it to disk;
  - a pack folder created after server start can be registered with the public
    `StructurePacks.discoverPackAtPath(...)` (`:658-710`);
  - whether clients receive and render such a pack: `UNVERIFIED`.
- Both of the spec's options are possible:
  - segment blueprints, shipped in the jar, with one decoration work order each (proposed);
  - one generated blueprint per outpost, written to a Colony Nations pack on disk.
- Unloaded AI outposts: construction is simulated, as for settlements (`CN: settlement/Construction.java`). When the
  outpost materializes, the wall can be pasted the way `Materializer` pastes buildings
  (`CreativeBuildingStructureHandler`, `StructurePlacer`; [../00-ground-truth.md](../00-ground-truth.md) section 4).

**Palette substitution**
- Structurize 1.0.840 has **no** palette or material-swap feature (no source file mentions one).
  - Its "substitution" blocks are placeholders: `blockSubstitution`, `blockSolidSubstitution`, `blockFluidSubstitution`
    and `blockTagSubstitution` (`structurize:blocks/ModBlocks.java:52-55`).
  - `blockTagSubstitution` carries one stored replacement state
    (`structurize:placement/handlers/placement/BlockTagSubstitutionPlacementHandler.java`).
- Extension point: `PlacementHandlers.add(...)` (`structurize:placement/handlers/placement/PlacementHandlers.java:47, 87-148`).
  MineColonies uses it (`core/placementhandlers/PlacementHandlerInitializer.java:22-26`). Handlers are chosen per block
  for the whole game, not per colony, so they do not fit per-faction palettes.
- Fallback: substitute when the segment is prepared. Copy the segment blueprint with the culture's materials in its
  palette, store it as a new blueprint in a Colony Nations pack, and queue that one.
- Palette Swap for MineColonies is **not in the pack**: `pack/manifest.json` on branch `chore/repo-scaffold` (commit
  `6b918ad`, 2026-12-02) has no entry for it. Adding it is Scott's decision, and its data format is `UNVERIFIED`.

## 5. Population cap of 8

- **Beds set the maximum.** `CitizenManager#calculateMaxCitizens` (`core/colony/managers/CitizenManager.java:419-453`)
  adds up:
  - the capacity of each living building (`LivingBuildingModule`);
  - the assigned workers of buildings that house their workers. Guard buildings do this: `GuardBuildingModule` is a
    `WorkAtHomeBuildingModule` (`core/colony/buildings/modules/GuardBuildingModule.java:31`).
- It runs again whenever a building is added or removed (`RegisteredStructureManager.java:607, 670`) and on upgrades.
- `getMaxCitizens` also clamps to the research cap and to `maxcitizenpercolony` (`CitizenManager.java:498-520`;
  `ServerConfiguration.java:134`, default 250, minimum 25, global).
- `ICitizenManager#setMaxCitizens` exists (`api/colony/managers/interfaces/ICitizenManager.java:116`), but
  `calculateMaxCitizens` overwrites it at the next building change. So it is not a cap.
- **Where new citizens come from:**
  - first citizens, while "move in" is on and the count is below `initialcitizenamount` (default 4;
    `CitizenManager.java:580-630`);
  - births, only while "move in" is on and the count is below max (`core/colony/managers/ReproductionManager.java:89-92`);
  - tavern recruits, while the count is below the potential max
    (`core/colony/interactionhandling/RecruitmentInteraction.java:158`);
  - resurrection and commands.
  
  `CitizenAddedModEvent` names the source: `INITIAL`, `BORN`, `HIRED`, `RESURRECTED` or `COMMANDS`
  (`api/eventbus/events/colony/citizens/CitizenAddedModEvent.java:40-62`).
- **Enforceable without a Mixin:**
  1. Switch "move in" off for outposts: core class `BuildingTownHall.MOVE_IN`
     (`core/colony/buildings/workerbuildings/BuildingTownHall.java:66`). Colony Nations already does this
     (`CN: settlement/Removal.java:73-78`). This stops first citizens and births.
  2. Keep the tavern off the outpost whitelist, so there are no recruits.
  3. Spawn the garrison in code with `IEntityManager#spawnOrCreateCivilian`
     (`api/colony/managers/interfaces/IEntityManager.java:85`), up to the configured cap (8).
  4. Safety net: on `CitizenAddedModEvent`, if the count exceeds the cap, remove the extra citizen with
     `IEntityManager#removeCivilian` (`:99`), or send it to the parent. Moving a citizen between colonies is `UNVERIFIED`
     ([../factions/ground-truth.md](../factions/ground-truth.md), "Migration").

## 6. Raids, walls and hit points

- **No block hit points.** No such concept was found in MineColonies; vanilla blocks have only hardness. Wall and gate
  hit points would be a Colony Nations abstraction. Recommended instead: an abstract defense value (spec 3.3 allows it).
- **Raider pathing:**
  - Raiders path with doors enabled (`api/entity/mobs/AbstractEntityMinecoloniesRaider.java:176`).
  - When stuck, they place ladders and leaf bridges (`:180-184`).
  - If `raidersbreakblocks` is true (default true, `ServerConfiguration.java:180`), they also break blocks
    (`:186-190`; `core/entity/pathfinding/navigation/PathingStuckHandler.java:415-418, 460-507`).
  - They break doors when `raidersbreakdoors` is true and the difficulty is Normal or higher
    (`core/entity/mobs/aitasks/EntityAIBreakDoor.java:90`).
  
  So raiders go through an open gate when a path exists; otherwise they climb a closed wall with ladders or break
  through it. The spec's "raiders path to gates rather than through walls" holds only while a gate path exists.
- **Blocks raiders cannot break:** blocks that implement `IBuilderUndestroyable`, or are in the block tag
  `minecolonies:indestructible`. Raiders do not break them and do not put ladders in their place
  (`PathingStuckHandler.java:498-507, 604-615`; `api/items/ModTags.java:48`; `api/util/constant/TagConstants.java:40`).
  The tag works per block type for the whole world, so it cannot protect only walls.
- **Raid targets:** random buildings (`core/colony/events/raid/RaidManager.java:884-930`). The spawn point is computed
  from loaded buildings (`:487-...`). Walls are not buildings.
- **When raids happen:**
  - Only while the colony has an important player online (`canRaid`, `RaidManager.java:798-804`). A FakePlayer-owned
    outpost with no officer online is never raided.
  - A per-colony switch exists: `IRaiderManager#setCanHaveRaiderEvents(boolean)`
    (`api/colony/managers/interfaces/IRaiderManager.java:46`).
- **What Colony Nations' war already abstracts:**
  - `Settlement.defense` = sum of `defensePerLevel × level` over its buildings (`CN: sim/Economy.java:91-103`), set
    daily (`CN: core/WarService.java:191`). A wall level can add a term here.
  - Sieges are pure rules (`CN: war/Sieges.java:19-33`).
  - A capture means holding the Town Hall area for `captureSeconds` (`CN: core/WarService.java:489-579`), and "Nothing
    in the world changes hands" (`Sieges.java:29-31`).
  - For the spec's "capture transfers the outpost": `IPermissions#setOwner(Player)` (`api/colony/permissions/IPermissions.java:115`;
    `Permissions.java:498-511`) can hand the colony to the captor faction's FakePlayer.

## 7. Removing or abandoning a colony

- **API:** `IColonyManager#deleteColonyByDimension(int id, boolean canDestroy, ResourceKey<Level>)`
  (`api/colony/IColonyManager.java:68`) and `deleteColonyByWorld` (`:59`).
- **What `ColonyManager#deleteColony` does** (`core/colony/ColonyManager.java:161-238`):
  1. Releases the claims (`:179`; radius 2 x `initialColonySize`, `ChunkDataHelper.java:85`).
  2. Kills citizens whose entity is loaded, with a console damage source (`:181-186`). They leave a grave or drop their
     items (`core/entity/citizen/EntityCitizen.java` around `:1605-1620`). For citizens whose entity is not loaded, this
     code does nothing with their inventories before the colony data is deleted (`:230`).
  3. For each building (`:188-209`):
     - if `canDestroy`, `deconstruct()` destroys every block in the footprint without drops (`AbstractBuilding.java:889`);
     - `destroy()`;
     - the hut block is removed. Its inventory drops as items (`AbstractColonyBlock.java:148-156`); the hut block itself
       is not returned.
  4. Posts `ColonyDeletedModEvent` (`:229`).
- **Ruins that keep the blocks are possible in three ways:**
  1. `canDestroy = false`: the structures stay, but the hut blocks are removed (their contents drop).
  2. Keep the colony and empty it. This is what Colony Nations' RUINS mode already does (`CN: settlement/Removal.java:17-28, 63-81`):
     - citizens are removed without dying (`removeCivilian`);
     - "move in" is switched off;
     - buildings and protection stay.
  3. MineColonies' own abandonment: `IPermissions#setOwnerAbandoned()` (`IPermissions.java:129`; `Permissions.java:517-528`).
     Once no officers remain, the colony is "fully abandoned" and anyone may do almost anything in it
     (`Permissions.java:64-80, 967-973`), which makes it a lootable ruin.
- **No items lost** (Rule 6, and the GameTest "abandonment returns citizens and loses no items"): option 2 keeps every
  block and container in place.
  - "Citizens return home" is a migration, which is `UNVERIFIED` (section 5).
  - Fallback: remove the citizen, add a new citizen with the same name at the parent, and move its inventory
    (`ICitizen#getInventory()`, `api/colony/ICitizen.java:50`).

## 8. Other Phase 0 points

1. **Sub-claim of the parent colony instead of a separate colony:** not recommended.
   - A colony has one Town Hall (`BlockHutTownHall.java:221-233`), so the hub could not be a Town Hall.
   - The parent's building claims stop at `maxColonySize` (20 chunks) from its centre (`ChunkDataHelper.java:178`), so
     outposts up to 30 chunks away cannot be reached through building claims.
   - Static claims can be added anywhere (`ChunkClaimData#addColony` has no distance check), but work orders, raids and
     citizens would treat both sites as one colony split in two.
   - Verdict: a real colony, owned by the faction's FakePlayer, as the plan proposes.
2. **The hub should be MineColonies' Town Hall, capped at level 3.** Its claim radius stays at 2 or less. A new hub block
   would leave broken blocks if the addon were removed (Rule 6).
3. **Colonies created in code send no `ColonyCreatedModEvent`** (section 1), so other addons do not hear about them.
   - Colony Nations re-registers existing colonies at every start (`CN: core/MineColoniesHooks.java:81-109`).
   - `registerPlayerColony` skips colonies owned by an AI nation's FakePlayer (`:111-122`, AI nations only) and colonies
     that already have a settlement record (`CN: nation/PlayerNations.java:25-35`).
   - So an outpost of a **player** faction owned by a FakePlayer must get its settlement record when it is founded.
     Otherwise the next start registers it as a new player colony.
4. **MineColonies building ids for the whitelist** (`api/colony/buildings/ModBuildings.java`):
   - defense: `guardtower` (`:24`), `barracks` (`:11`), `barrackstower` (`:12`);
   - supply: `warehouse` (`:38`), `cook` (`:18`; the spec's "Cookery");
   - resource: `miner` (`:28`), `simplequarry`, `mediumquarry`, `largequarry` (`:58-60`), `lumberjack` (`:27`),
     `fisherman` (`:23`);
   - others: `builder` (`:14`), `tavern` (`:51`), `postbox` (`:39`), `stash` (`:44`), `gatehouse` (`:63`).
   
   The Logistics Depot, missionary building and Trading Post belong to other modules: `UNVERIFIED` until those exist.
5. **Gate House:** MineColonies' Gate House (`gatehouse`) is a building that claims chunks (section 3), and it is the
   building behind native colony connections ([../00-ground-truth.md](../00-ground-truth.md) section 3). An outpost gate
   built from Colony Nations segments is not a building and does not count.
6. **The spec's "Verified context":**
   - Confirmed: `initialColonySize` default 4; the Guard Tower radii; hut blueprints use the hut block as anchor (the
     build tool reads the block at the blueprint's primary offset, `SurvivalHandler.java:98`); packs are folders with a
     `pack.json`.
   - Not in the pack: Palette Swap.
   - Not part of this file: the historical precedents (Rule 1 sourcing; plan section 6).

## Corrections to earlier ground truth

- [../factions/ground-truth.md](../factions/ground-truth.md) section 1 says AI colonies have "a per-settlement
  `FakePlayer` owner". The code makes **one FakePlayer per nation** (`CN: core/FakeOwners.java:26-29`).
- [../territory/ground-truth.md](../territory/ground-truth.md) section 5 says claims are known exactly only for loaded
  chunks. `IColonyManager#getClaimData(dimension, chunkPos)` also answers for unloaded chunks of every colony (section 1
  above). Changing a claim still needs the loaded chunk.

## For the risk register and Scott

**Decisions:**
- Claim approach: trim claims through the API, or accept `initialColonySize` (section 3).
- Is a Builder's Hut exempt from the 3-hut cap, since work orders need a builder in the outpost (section 4)?
- Post box and stash: exempt (proposed).
- Adding Palette Swap to the pack, or substituting in Colony Nations (proposed).

**No Mixin is needed** for any item above.

**`UNVERIFIED` items:**
- the in-game effect of trimming claims;
- client rendering of a pack generated at runtime;
- moving citizens between colonies;
- the text of MineColonies' "no permission" message;
- Palette Swap's data format.

**Risks:**
- `PLACE_HUTS` stays off in outposts after the addon is removed (admin fix: change-owner command).
- Colony Nations' own `minColonyDistance` (500 blocks) must not be applied to outposts.
- The founding check must confirm the claim square is unowned.
- The wall must fit inside the claim (at most 80 x 80 blocks with a 2-chunk claim).
- Raiders climb or break walls (`raidersbreakblocks` and `raidersbreakdoors` default true).
