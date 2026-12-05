# 00 — Ground Truth report (Phase 0)

Everything below was read from source on 2026-12-05. Nothing in this file is from memory.

## Pinned versions

| Thing | Pinned value | How it was verified |
|---|---|---|
| Minecraft | 1.21.1 | `gradle.properties` at the MineColonies tag: `minecraftVersion=1.21.1` |
| MineColonies | **1.1.1420** for 1.21.1 | Git tag `v1.21.1-1.1.1420` = commit `eb1f788e` = head of branch `release/1.21` ("Rescan of Ancient Athens and Minecolonies Original in 1.21.1 (#11896)", 2026-11-11). Tags 1.1.1423 to 1.1.1429 exist but are all `-snapshot`. It is the same build as the pack's CurseForge file 9624268 (project memory, Colony Trade thread). |
| NeoForge | MineColonies builds against 21.1.80 (`forgeVersion`), accepts ≥ 21.1.0 (`forgeMinVersion`). The pack runs 21.1.238; you approved a bump to ≥ 21.1.265. Colony Minds compiles against 21.1.238 and declares `[21.1.200,)`, like Colony Trade. |
| Structurize / BlockUI / Domum Ornamentum | The pack's CurseForge files 9680037 / 7541336 / 7789217 (taken from the Colony Trade build, which compiles green in CI). MultiPiston is a runtime dependency of MineColonies only; Colony Minds does not call it. |

Source root for every path below: `https://github.com/ldtteam/minecolonies/tree/v1.21.1-1.1.1420/src/main/java/com/minecolonies/` (written as `api/...` and `core/...`).

**1.20.1 Forge backport:** MineColonies maintains `release/main` (1.20.1, Forge 47.1.3). The API packages used here exist there with the same names, but 1.20.1 uses Forge's event bus, `CompoundTag` without `HolderLookup.Provider`, and different networking. A backport is feasible as a separate source set; I have not checked every signature on that branch, so it is **UNVERIFIED** and not designed for.

## MineColonies' own policy on addons (affects every design choice)

`AGENTS.md` in the MineColonies repo (same tag) says, in summary:

* Addons that change MineColonies internals through **Mixins, bytecode transformation, coremods or invasive reflection are not supported** by the MineColonies project, and internal classes may change without notice.
* Addons should use the public API, events and extension points, and propose missing hooks upstream.
* Only addons on MineColonies' approved list get compatibility support; approval needs "no invasive modifications to MineColonies internals".

So Colony Minds is designed with **zero Mixins**. Where a feature needs a hook that does not exist, the design either uses a public extension point, or calls a public method on a `core` class (allowed, not stable API), or lists the hook as an upstream API proposal in `09-open-questions.md`. Calling public methods on `com.minecolonies.core.*` classes is not a Mixin, but MineColonies does not promise those methods stay the same, so each such use is listed in the risk register.

## 1. Citizen entity and data classes, persistence

| Role | Class (path) | Notes |
|---|---|---|
| Entity (API base) | `api/entity/citizen/AbstractEntityCitizen.java` | `getCitizenData()` (abstract, line 552), `getNavigation()` (line 346, creates the navigator through `IPathNavigateRegistry`, sets the stuck handler), `getEntityStateController()` (line 737), `isFemale()`, handler getters (`getCitizenColonyHandler`, `getCitizenJobHandler`, `getCitizenSleepHandler`, …). `ENTITY_AI_TICKRATE = 5` (line 67). |
| Entity (implementation) | `core/entity/citizen/EntityCitizen.java` | `getCitizenAI()` returns `ITickRateStateMachine<IState>` (line 1872, public, **core**). `initTasks()` (line 338) constructs `CitizenAI` when the entity state controller reaches `ACTIVE_SERVER`. Fires `CitizenDiedModEvent` (line 1660). |
| Server data | `api/colony/ICitizenData.java`, `api/colony/ICivilianData.java`, `api/colony/ICitizen.java`; impl `core/colony/CitizenData.java` | `getId()`, `getName()`, `isFemale()`, `isChild()`, `getJob()`, `getWorkBuilding()`, `getHomeBuilding()`, `getEntity()` (Optional), `getCitizenHappinessHandler()`, `getCitizenSkillHandler()`, `getCitizenMournHandler()`, `getLeisureTime()` (no setter in the API), `triggerInteraction(IInteractionResponseHandler)`, `markDirty(int)`. |
| Client data view | `api/colony/ICitizenDataView.java`; impl `core/colony/CitizenDataView.java` | `getId()`, `getName()`, `getJob()`, `getHappiness()`, `getPartner()` (Integer), `getChildren()`, `getSiblings()`, `getParents()`, `getColony()`. Filled from `ICivilianData#serializeViewNetworkData(RegistryFriendlyByteBuf)`. |
| Persistence | `CitizenData#serializeNBT(HolderLookup.Provider)` (line 1329) / `deserializeNBT(HolderLookup.Provider, CompoundTag)` (line 1438) | Plain NBT, no codecs, no extension point for extra keys. **There is no supported way for an addon to add keys to a citizen's NBT.** (MindOfTheColony does it with a Mixin on these two methods.) |

**Decision:** Colony Minds stores all of its own data in its own `SavedData` file per world (`data/colonyminds.dat`), keyed by colony id + dimension + citizen id. MineColonies' save is never written to, so removing the mod leaves MineColonies' data untouched.

## 2. Pathfinding stack

| Role | Class (path) | Notes |
|---|---|---|
| Navigator registry (**API, the supported hook**) | `api/entity/pathfinding/registry/IPathNavigateRegistry.java`; impl `core/entity/pathfinding/registry/PathNavigateRegistry.java` | `registerNewPathNavigate(Predicate<Mob>, Function<Mob, AbstractAdvancedPathNavigate>)`. Last registered matching predicate wins (`getNavigateFor` reverses the list). Citizens get their navigator from here (`AbstractEntityCitizen#getNavigation`). |
| Navigator | `core/entity/pathfinding/navigation/AbstractAdvancedPathNavigate.java` (extends vanilla `GroundPathNavigation`), `core/entity/pathfinding/navigation/MinecoloniesAdvancedPathNavigate.java` | `protected walkTo(BlockPos, double, boolean)` (line 552) builds a `PathJobMoveToLocation` and calls `setPathJob`. `setPathJob` copies `PathingOptions` into the job and starts it on the pathfinding executor. `setStuckHandler(IStuckHandler)` is public. |
| Path jobs (A*) | `core/entity/pathfinding/pathjobs/AbstractPathJob.java` and subclasses (`PathJobMoveToLocation`, `PathJobMoveAwayFromLocation`, `PathJobRandomPos`, …) | `search()` is the A* loop; `exploreInDirection` computes `computeCost(...)` (line 1016), adds `computeTurnPenalty`, then calls **`protected double modifyCost(double cost, MNode parent, boolean swimstart, boolean swimming, int x, int y, int z, BlockState state, BlockState below)`** (line 1153, default returns `cost`). Subclasses already override it (`PathJobPathway`, `PathJobFindTree`, `PathJobRaiderPathing`, …). |
| Threading | `core/entity/pathfinding/Pathfinding.java` | Jobs run on a dedicated `ThreadPoolExecutor(1, 1, …)` (line 50). **Cost code runs off the server thread** and must only read thread-safe data. Block reads inside a job go through `CachingBlockLookup` / `ChunkCache` (`core/entity/pathfinding/world/`). |
| Cost settings | `core/entity/pathfinding/PathingOptions.java` | Public fields: `jumpCost 2`, `dropCost 1` (×|dY|³), `onPathCost 1/6`, `onRailCost 1/10`, `swimCost 4`, `swimCostEnter 24`, `caveAirCost 3`, `divingCost 4`, `walkInShapesCost 1`, `traverseToggleAbleCost 3`, `badDirectionCost 5`, `randomnessFactor 0.1`; `MAX_COST = 25`; `canPassDanger()`. |
| Danger | `core/entity/pathfinding/PathfindingUtils.java#isDangerous` (line 446) | A block is **impassable** (not just costly) if it is in tag `minecolonies:dangerousblocks` (`api/items/ModTags.java` line 30, `TagConstants.DANGEROUS_BLOCKS`) or is fire, campfire, magma, sweet berry bush, powder snow or a lava cauldron. The shipped tag is empty. **Cactus is not in the list.** Datapacks can add blocks to the tag with no code. |
| Stuck handling | `api/entity/pathfinding/IStuckHandler.java` (API: `checkStuck`, `resetGlobalStuckTimers`, `getStuckLevel` 0–9); impl `core/entity/pathfinding/navigation/PathingStuckHandler.java` | Citizens use `createStuckHandler().withTeleportOnFullStuck().withTeleportSteps(5)`. Escalation inside the impl: random moves, ladders/leaves/block breaking (only if enabled), then teleport. |
| Path following | `core/entity/pathfinding/navigation/MovementHandler.java` (extends vanilla `MoveControl`) | Not touched by this design. |

## 3. Job AI architecture

| Role | Class (path) | Notes |
|---|---|---|
| State machine | `api/entity/ai/statemachine/tickratestatemachine/TickRateStateMachine.java`, `BasicStateMachine.java` | Each tick runs, in order: AI_BLOCKING events, EVENT transitions, STATE_BLOCKING events, then the current state's transitions. The first transition whose condition is true **and** whose action returns a non-null state wins. Each transition has its own tick rate. Transitions are added with public `addTransition`. |
| Citizen top-level AI | `core/entity/ai/workers/CitizenAI.java` | Adds one EVENT transition (`decideAiTask`, every 10 ticks) that picks a `CitizenAIState` (`api/entity/ai/statemachine/states/CitizenAIState.java`: IDLE, FLEE, EATING, SICK, SLEEP, MOURN, WORK, WORKING, INACTIVE). Priority order in `calculateNextState()` (private): guards → eat/sick/work; sick at hospital; **raid → SLEEP (go home)**; night → SLEEP; sick/hurt; eat; mourn; **rain → IDLE unless `workersAlwaysWorkInRain` or research or hut setting**; work if `leisureTime <= 0`; else IDLE. No hook inside it. |
| Idle / leisure | `core/entity/ai/minimal/EntityAICitizenWander.java` | Registers its own `IState` enum (`WanderState`: GO_TO_LEISURE_SITE, WANDER_AT_LEISURE_SITE, READ_A_BOOK) as transitions on `getCitizenAI()`; `decide()` runs in IDLE every 100 ticks, 5% chance of a leisure site from `IRegisteredStructureManager#getRandomLeisureSite()`. **This is MineColonies itself using custom `IState`s on the citizen AI**, which is the pattern Colony Minds copies. |
| Leisure timer | `core/colony/CitizenData.java#update` (line 1655) | `leisureTime` is set to 3 minutes at random intervals scaled by home level. Only a getter is in the API. |
| Worker AI | `core/entity/ai/workers/AbstractAISkeleton.java` → `AbstractEntityAIBasic.java` → `AbstractEntityAIInteract`, `AbstractEntityAISkill`, `AbstractEntityAIStructure…`, job AIs under `core/entity/ai/workers/{builder,production,guard,service,education,crafting}` | States in `api/entity/ai/statemachine/states/AIWorkerState.java` (126 entries). Base targets (`AbstractEntityAIBasic` lines 202–257): INIT, inventory full, needs item, paused, restart. Each job AI picks its next task from its own `DECIDE`/`START_WORKING` transitions. `canGoIdle()` (line 1919) decides if the worker may go idle. |
| Minimal AIs | `core/entity/ai/minimal/*` | `EntityAICitizenAvoidEntity` (avoids `Monster` within 5 blocks, `CitizenConstants.DISTANCE_OF_ENTITY_AVOID`), `EntityAIEatTask`, `EntityAISickTask`, `EntityAISleep`, `EntityAIMournCitizen`, `EntityAICitizenChild`. |
| Jobs registry | `api/colony/jobs/ModJobs.java` | 51 `JobEntry` holders = `placeholder` + 50 jobs (list in `04-workstream-c-relationships.md`). Registry ids are `minecolonies:<name>`. `IJob#isGuard()` (`api/colony/jobs/IJob.java` line 290). |

## 4. Happiness, saturation, skills

| System | Class (path) | How it changes |
|---|---|---|
| Happiness | `api/entity/citizen/citizenhandlers/ICitizenHappinessHandler.java`; impl `core/entity/citizen/citizenhandlers/CitizenHappinessHandler.java` | `addModifier(IHappinessModifier)`, `resetModifier(String)`, `getModifier(String)`, `getHappiness(colony, data)` = weighted mean of factors ×10, capped at 10 (line 139). Modifier types in `api/entity/citizen/happiness/` (`ExpirationBasedHappinessModifier(String id, double weight, IHappinessSupplierWrapper, int days)`, `StaticHappinessSupplier(double)`, …). **On load, only ids in `HappinessConstants.VALID_HAPPINESS_MODIFIERS` are read back** (handler line 176). An addon's own modifier is therefore dropped on reload: safe for removal, but Colony Minds must re-apply its modifiers after load from its own save. |
| Saturation | `ICitizen#getSaturation()`, `ICivilianData#increaseSaturation/decreaseSaturation`, `ICitizenData#setSaturation`; food history in `ICitizenFoodHandler` | Read only by Colony Minds. |
| Skills | `api/entity/citizen/Skill.java` (Athletics, Dexterity, Strength, Agility, Stamina, Mana, Adaptability, Focus, Creativity, Knowledge, Intelligence); `ICitizenSkillHandler` (`getLevel`, `addXpToSkill`, `init(colony, parent1, parent2, random)` = children inherit averaged parent skills) | Read only. Colony Minds never adds XP directly (that would be a cheat); "choose a skill to train" becomes a request to work at a building that trains it. |

## 5. Family data and births

* `ICitizenData` (lines 286–357): `getPartner()` (ICitizenData), `setPartner(int)`, `getChildren()`, `getSiblings()` (citizen ids), `getParents()` (a pair of **names**, not ids), `addChildren`, `addSiblings`, `setParents`, `isRelatedTo`, `doesLiveWith`. Saved as `TAG_PARTNER`, `TAG_CHILDREN`, `TAG_SIBLINGS` in `CitizenData` (lines 1390–1398). Client: `ICitizenDataView#getPartner/getChildren/getSiblings/getParents`.
* **A partner field already exists.** `core/colony/managers/ReproductionManager.java#trySpawnChild` (line 89) picks two unrelated adults living together or nearby, **sets them as partners** (lines 159–160), creates the child with `setIsChild(true)`, inherits skills, names and texture suffix, then logs a `CitizenBornEvent` description. Quests can also set or clear partners (`core/quests/rewards/RelationshipRewardTemplate.java` lines 89–100).
* Children grow up in `core/entity/ai/minimal/EntityAICitizenChild.java` (line 295–297 `setIsChild(false)`). There is no numeric age, only `isChild()`.

## 6. MineColonies event bus

`IMinecoloniesAPI.getInstance().getEventBus()` → `api/eventbus/EventBus.java` (`subscribe(Class<T>, EventHandler<T>)`). Events in `api/eventbus/events/`:

| Event | Fired at | Usable for |
|---|---|---|
| `CitizenAddedModEvent` (source INITIAL / BORN / HIRED / RESURRECTED / COMMANDS) | `CitizenManager` lines 371 and 627, `RecruitmentInteraction` line 201, `CommandCitizenSpawnNew` line 37 | Profile creation. **Source `BORN` is declared but never posted in 1.1.1420** (searched the whole tree). Births must be detected another way (see design). |
| `CitizenDiedModEvent` (with `DamageSource`) | `EntityCitizen` line 1660 | Grief driver, hazard memory (cause of death). |
| `CitizenRemovedModEvent` (id, removal reason) | | Cleanup of graph edges. |
| `CitizenJobChangedModEvent` (previous `JobEntry`) | | Career drivers, job-change relationships. |
| `CitizenBuriedModEvent` | | Grief closure. |
| `BuildingAddedModEvent`, `BuildingRemovedModEvent`, `BuildingConstructionModEvent` (with `WorkOrderBuilding`) | construction event: `AbstractEntityAIStructureWithWorkOrder` line 455 | Building completion celebration, hazard-map invalidation. |
| `ColonyCreatedModEvent`, `ColonyDeletedModEvent`, `ColonyManagerLoadedModEvent`, `ColonyManagerUnloadedModEvent`, name/flag/team colour/rank events, `PlayerEnteringModEvent`, `PlayerLeavingModEvent` | | Lifecycle of Colony Minds' per-colony data. |

**Missing events** (no API event exists): birth (see above), raid start/end, citizen damaged, citizen stuck, leisure start. Raids are polled with `IColony#getRaiderManager().isRaided()` (`api/colony/managers/interfaces/IRaiderManager.java` line 103). Damage uses NeoForge's `LivingDamageEvent.Post` on `AbstractEntityCitizen`.

## 7. Public API vs internals

Safe to call (package `com.minecolonies.api`): `IMinecoloniesAPI`, `IColonyManager` (`getAllColonies()`, `getColonyByWorld(int, Level)`), `IColony` (`getCitizenManager()`, `getRaiderManager()`, `getServerBuildingManager()`, `getWorkManager()`, `getPermissions()`, `getDay()`, `getID()`), `ICitizenData` and handlers, `IPathNavigateRegistry`, `IStuckHandler`, `IStateAI` / `ITickRateStateMachine` / `TickingTransition` / `AIEventTarget`, `InteractionValidatorRegistry`, happiness modifiers, the event bus, `IBuilding#requestUpgrade(Player, BlockPos)` (line 183), permissions `api/colony/permissions/Action.java`.

Public methods on **core** classes that this design calls (no Mixin, but not stable API — each is in the risk register):

| Call | Why there is no API alternative |
|---|---|
| `EntityCitizen#getCitizenAI()` | The citizen AI state machine is only exposed on the core entity. Used to add Colony Minds' leisure states, the same way `EntityAICitizenWander` does. |
| Subclassing `MinecoloniesAdvancedPathNavigate` and `PathJobMoveToLocation`, overriding `walkTo(BlockPos,double,boolean)` and `modifyCost(...)` | The registry is API, but the only navigator it can return is a subclass of the core navigator. `modifyCost` is the designed per-node hook. |
| `PathingOptions` fields | Returned by `AbstractAdvancedPathNavigate#getPathingOptions()`; class lives in core. |
| `StandardInteraction(Component, IChatPriority)` (`core/colony/interactionhandling/StandardInteraction.java` line 55) | The interaction classes live in core; the interface and validator registry are API. |
| `MainWindowCitizen#getCitizen()` (client, `core/client/gui/citizen/MainWindowCitizen.java` line 55) | To add a "Mind" tab next to MineColonies' citizen tabs, as Colony Trade does for the town hall. |
| Subclassing `AbstractWindowCitizen(ICitizenDataView, ResourceLocation)` (client, `core/client/gui/citizen/AbstractWindowCitizen.java` line 34) | So the Mind page gets MineColonies' own tab bar (`gui/citizen/nav.xml`) and behaves like the other citizen pages. |
| `WorkOrderBuilding#getWorkOrderType()` via `BuildingConstructionModEvent#getWorkOrder()` | The API event exposes the core work-order class; only the inherited API method `IWorkOrder#getWorkOrderType()` is called. |

Where a Mixin would be unavoidable, the feature is cut or replaced (see "Mixin list" in `01-architecture.md`: it is empty, and each cut is explained).

## 8. Interaction / chat system

* Interface: `api/colony/interactionhandling/IInteractionResponseHandler.java`; priorities `ChatPriority` (HIDDEN, CHITCHAT, PENDING, IMPORTANT, BLOCKING).
* `ICivilianData#triggerInteraction(handler)` → `CitizenData#triggerInteraction` (line 1726) adds it only if `handler.isValid(citizen)` and no handler with the same id is already open. Saved in the citizen NBT (`TAG_CHAT_OPTIONS`, line 1379).
* `ServerCitizenInteraction#isValid` (line 112): a standard interaction with **no registered validator is invalid**. Validators are registered with `InteractionValidatorRegistry.registerStandardPredicate(Component key, Predicate<ICitizenData>)`. Invalid handlers are removed in `CitizenData#update` (line 1688).
* Consequence for removal safety: if Colony Minds is removed, its validators are not registered, so its saved interactions become invalid and MineColonies deletes them on the next update. No orphan UI.
* Status icons: `api/entity/citizen/VisibleCitizenStatus.java` has a public constructor `(ResourceLocation icon, String translationKey)`.

## Adjacent addons (read from their sources)

| Mod | Source read | What it touches | Present in the pack? |
|---|---|---|---|
| Pathfinding Edition for MineColonies (`colonypathingedition`, GPL-3.0) | `github.com/ARxyt/ColonyPathingEdition`, branch `1.21.1`, commit `075e90d` (2026-11-30); built against MineColonies 1.1.1285, declares `[1.1.1285-1.21.1-snapshot,)` | ~120 Mixins including `@Overwrite` of `AbstractPathJob#computeCost`, `search`, `exploreInDirection`, `getGroundHeight`, `checkDrop`, …; Mixins on `MinecoloniesAdvancedPathNavigate#setPathJob`, `MovementHandler`, an `UnstuckMixin`, `CitizenAI#calculateNextState`, `CitizenData` leisure, `EntityAIFlee`. Its overwritten `exploreInDirection` **still calls `modifyCost`** through an invoker (line 774 of its `AbstractPathJobMixin`). It does not call `registerNewPathNavigate`. | No (not in `pack/manifest.json` on the scaffold branch) |
| MindOfTheColony (`mindofthecolony`, MIT) | `github.com/Goodbird-git/MindOfTheColony`, branch `master`, commit `7f13357` (2025-08-06). That branch is the **1.20.1 Forge** build; the 1.21.1 NeoForge source is not public, so its 1.21.1 targets are **UNVERIFIED**. | Mixins on `CitizenData#serializeNBT/deserializeNBT` (adds `aiConversationHistory`) and `CitizenManager#registerCivilian/unregisterCivilian`. Chat with citizens via the external Player2 app. | No |

Colony Minds patches none of these methods, so double-patching cannot happen. Runtime behaviour with each is in `07-risk-register.md`.
