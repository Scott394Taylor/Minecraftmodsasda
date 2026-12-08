# 00 — Ground Truth report (Phase 0)

Read from source on 2026-12-05. Nothing here is from memory; anything not confirmed in source is marked **UNVERIFIED** with its fallback.

**Pinned versions** (same as Colony Minds and Colony Trade, which compile green against them in CI):

| Thing | Pin |
|---|---|
| Minecraft | 1.21.1 |
| MineColonies | **1.1.1420** = git tag `v1.21.1-1.1.1420` (commit `eb1f788e`) = CurseForge file 9624268, the jar in the pack |
| NeoForge | compiles against 21.1.238, declares `[21.1.200,)` (Scott approved ≥ 21.1.265) |
| BlockUI / Structurize / Domum Ornamentum | CurseForge files 7541336 / 9680037 / 7789217 (compile only). MultiPiston is only MineColonies' runtime dependency. |

Source root for paths below: `https://github.com/ldtteam/minecolonies/tree/v1.21.1-1.1.1420/src/main/java/com/minecolonies/` (`api/…`, `core/…`). BlockUI paths are from `ldtteam/BlockUI` branch `version/main` (1.21.1). The general citizen/data/AI/pathing survey in `mods-src/colonyminds/docs/00-ground-truth.md` was done against the same tag and is reused; only the items the relationship spec needs are below.

**MineColonies' addon policy** (`AGENTS.md` at the tag): addons that patch internals with Mixins, coremods or invasive reflection are not supported. The spec's own goal ("avoid reckless modification") matches this, so **Colony Relations ships with zero Mixins**. Every place the spec suggested one has a Mixin-free route below.

## The 11 hooks the roadmap asks for

| # | Hook | Finding (file:line) | Used how |
|---|---|---|---|
| 1 | Citizen window class, tab API | Pages extend `core/client/gui/citizen/AbstractWindowCitizen.java` (ctor line 34 wires the left bookmarks from `assets/minecolonies/gui/citizen/nav.xml`: main y36, requests y64, inventory y92, happiness y118, family y144, job y170, debug y196). The main page exposes its citizen via `MainWindowCitizen#getCitizen()` (line 55). **No supported tab API.** | `ScreenEvent.Init.Post` (NeoForge) + BlockUI `Loader.createFromXMLFile` adds our bookmark at y 8 to every citizen page; our page subclasses `AbstractWindowCitizen` so the nav works. Replaces the spec's Mixin (deviation D1). Wrapped in try/catch: on failure the tab disables itself and logs once. |
| 2 | Town Hall module/tab support | Town hall pages extend `core/client/gui/townhall/AbstractWindowTownHall.java` (line 32), not the building-module tab system. `api/colony/buildings/registry/BuildingEntry.java` only takes module producers in its `Builder` (line 117) at registration; `getModuleProducers()` (line 165) returns MineColonies' internal list, and appending to it would be an invasive change. **No supported way to add a town hall tab.** | Phase 4 Social tab uses the same bookmark injection as Colony Trade's Trade tab (proven in game by Scott). |
| 3 | Child/adult flag | `api/colony/ICitizen.java` `isChild()` (line 43); set by `ReproductionManager` (`setIsChild(true)`) and cleared when grown in `core/entity/ai/minimal/EntityAICitizenChild.java` (~line 296). No numeric age. | RomanceGate reads it on every check. |
| 4 | Gender | `api/colony/ICitizen.java` `isFemale()` (line 29). | Player romance pool; `{spouse_term}` later. |
| 5 | Native birth parent selection | `core/colony/managers/ReproductionManager.java#trySpawnChild` (line ~89): picks a house with a spare bed, picks `firstParent` at random among its adults, then **`secondParent = firstParent.getPartner()`** if set, otherwise a random unrelated, unpartnered adult (same house or a house < 50 blocks away), and then **sets both as partners** (lines ~159–160). No event or hook; `CitizenAddedModEvent.CitizenAddedSource.BORN` (`api/eventbus/events/colony/citizens/CitizenAddedModEvent.java` line 49) is declared but never posted. | `preferMarriedParents` (Phase 2) works through public API only: write `ICitizenData#setPartner(int)` (`api/colony/ICitizenData.java` line 322) for spouses and house them together, so when either is picked as first parent, the spouse is the second. Births are detected from the child's `getParents()` names. |
| 6 | Happiness modifier API | `api/entity/citizen/citizenhandlers/ICitizenHappinessHandler.java`: `addModifier`, `resetModifier(String)`, `getHappiness(IColony, ICitizenData)` (line 52). Modifiers: `api/entity/citizen/happiness/ExpirationBasedHappinessModifier(String id, double weight, IHappinessSupplierWrapper, int days)` (line 35), `StaticHappinessSupplier(double)` (line 24). On load, only ids in `api/util/constant/HappinessConstants.VALID_HAPPINESS_MODIFIERS` (line 63) are restored (`CitizenHappinessHandler` line 176). | Phase 2 `happiness` effect. Our modifiers vanish on reload, so we re-apply active ones from our own save after load (and they vanish cleanly if the mod is removed). |
| 7 | Work-speed hook | **None.** Job AIs pace themselves from skill levels inside core AI classes; there is no speed multiplier in the API and no temporary skill modifier (`ICitizenSkillHandler` only has levels and `addXpToSkill`). | `work_speed` effect (Phase 2) falls back to vanilla `MobEffects.MOVEMENT_SPEED`/`MOVEMENT_SLOWDOWN` and `DIG_SPEED`/`DIG_SLOWDOWN` on the citizen entity (MineColonies itself applies a speed effect in `core/entity/citizen/EntityCitizen.java` line 597). **UNVERIFIED** how much this changes real output per job; to be measured in Phase 2. |
| 8 | Job-AI pause | `api/colony/ICitizen.java` `setPaused(boolean)` / `isPaused()` (lines 57/64), the same switch as the citizen window's pause button. `core/entity/ai/workers/AbstractEntityAIBasic.java` drops to `PAUSED` (lines 249–253, 1213, 1829). Eating/sleeping run in `CitizenAI`, outside the worker AI. | `leave_day` effect (Phase 2): pause, then un-pause when the leave ends (stored in our save so a restart can't strand a citizen paused). "Stays fed and safe" is **UNVERIFIED in game**. |
| 9 | Colony events and payloads | 20 event types in `api/eventbus/events/**` (table below), on `IMinecoloniesAPI.getInstance().getEventBus()` (`api/eventbus/EventBus.java`, `subscribe(Class<T>, EventHandler<T>)`). | All 20 subscribed and logged by `core/MineColoniesHooks.java` (Phase 0 exit). |
| 10 | Citizen id stability | Ids are saved in citizen NBT (`TAG_ID`) and restored as-is: `core/colony/managers/CitizenManager.java#deserializeCitizen` (~line 190) and `topCitizenId` only grows. Exception: `resurrectCivilianData(..., resetId=true, ...)` (line 348) gives a resurrected citizen a new id. | Records are keyed by citizen id; a resurrected citizen starts fresh (acceptable; noted in the risk register). |
| 11 | Full job list | `api/colony/jobs/ModJobs.java`: 50 jobs + `placeholder`. | All 49 adult jobs mapped to the spec's 13 job groups in `data/colonyrelations/job_groups/`; `pupil` (child) uses "general". Checked by `tools/validate_data.py`. |

## MineColonies events (1.1.1420)

| Event | Payload getters | Colony Relations use |
|---|---|---|
| `ColonyManagerLoadedModEvent`, `ColonyManagerUnloadedModEvent`, `CustomRecipesReloadedEvent` | `getColonyManager()` | logged |
| `ColonyCreatedModEvent`, `ColonyDeletedModEvent` | `getColony()` | deleted: our colony file is emptied |
| `ColonyNameChangedModEvent`, `ColonyFlagChangedModEvent`, `ColonyTeamColorChangedModEvent`, `ColonyViewUpdatedModEvent` (client) | `getColony()` | logged |
| `ColonyPlayerRankChangedModEvent` | `getPlayer()`, `getOldRank()`, `getNewRank()` | logged (the Phase 2 `officersCanLead` option is gone since 0.7.0, D48) |
| `BuildingAddedModEvent`, `BuildingRemovedModEvent`, `BuildingConstructionModEvent` | `getBuilding()`, construction: `getWorkOrder()` | logged; Phase 2 housing |
| `CitizenAddedModEvent` | `getCitizen()`, `getSource()` (INITIAL/BORN/HIRED/RESURRECTED/COMMANDS; BORN never posted) | traits rolled/inherited |
| `CitizenDiedModEvent` | `getCitizen()`, `getDamageSource()` | Phase 2: grief and widowhood, then the dead citizen's records are dropped. Posted after the citizen's data has left the colony. |
| `CitizenRemovedModEvent` | `getCitizenId()`, `getRemovalReason()` | Posted from `EntityCitizen#remove` (line 1669) for every entity removal (chunk unload, despawn, death), not only when a citizen leaves. Records are dropped only when `getCitizenManager().getCivilian(id)` is null. On a death the data still exists at this point (see the Phase 2 table: corrected 2026-12-06), so deaths are handled from `CitizenDiedModEvent`. The colony can be null. |
| `CitizenJobChangedModEvent` | `getCitizen()`, `getPreviousJob()` | logged |
| `CitizenBuriedModEvent` | `getCitizenName()`, `getGravePosition()`, `getBurialDay()`, `getUndertaker()` | logged; Phase 2 funeral |
| `PlayerEnteringModEvent`, `PlayerLeavingModEvent` | `getPlayer()` | logged |

Missing (no event): births (see #5), raids start/end (poll `IColony#getRaiderManager().isRaided()`), leisure start.

## Phase 2 additions and corrections (read 2026-12-06, same tag)

Paths are under the same source root as above.

| Topic | Finding (file:line) | Used how |
|---|---|---|
| **Death order (correction)** | `core/entity/citizen/EntityCitizen.java#die` (line 1582): `this.remove(RemovalReason.KILLED)` at 1589 posts `CitizenRemovedModEvent` while the data still exists; `getCitizenManager().removeCivilian(...)` at 1654; `CitizenDiedModEvent` posted at 1660. `CitizenManager#removeCivilian` (line 376) has no other caller. The Phase 1 (0.1.1) note that "deaths remove the data first" was wrong. | Grief from `CitizenDiedModEvent`; records read raw, then dropped. Leftovers from 0.1.x dropped once per session (`LifePaths#sweep`). |
| Happiness average | `core/entity/citizen/citizenhandlers/CitizenHappinessHandler.java#getHappiness` lines 139–156: min(10, 10 × Σ(factor × weight) ÷ Σ(weight)) × research bonus, **skipping factors that are exactly 1.0** (line 148). MineColonies' own weights (lines 55–82): school 1, security 4, social 2, mystical site 1, food 3, homelessness 3, unemployment 2, health 2, idle at job 1, slept 1.5. | `happiness` effect: weight \|points\| ÷ 3, factor 2 or 0 (`core/life/Moods`). Worked numbers in phase-2-report. |
| Timed modifier | `api/entity/citizen/happiness/ExpirationBasedHappinessModifier.java`: ctor line 35; factor applies while 0 < days ≤ period (line 53); `dayEnd` counts down (line 67); expired = factor 1.0 (no effect). | Re-applied every colony hour so it lasts exactly as long as our record. |
| Building requests | `api/colony/buildings/IBuilding.java` `createRequest(R, boolean)` line 294 (registered under citizen id −1, `core/colony/buildings/AbstractBuilding.java` line 1412), `getOpenRequests(int)` line 298. A citizen's own request goes through its work building (`core/colony/CitizenData.java#createRequest` line 1775), so a jobless citizen cannot file one. | Wedding Ring requested by the Town Hall building; an open ring request is not repeated. |
| Colony storage | `api/colony/managers/interfaces/ICommonRegisteredStructureManager.java` `getTownHall()` line 33, `getBuildings()` line 59; `IRegisteredStructureManager#getWareHouses()` line 182; `api/util/IItemHandlerCapProvider#getItemHandlerCap()` line 30. | `ColonyStorage`: count and take rings, cakes, feast food. |
| Homes | `core/colony/buildings/modules/LivingBuildingModule.java` (line 21, core class), `getModuleMax()` line 104; `AbstractAssignedCitizenModule` `removeCitizen` 42, `assignCitizen` 56, `getAssignedCitizen` 91, `isFull` 107, `hasAssignedCitizen` 113, the same calls as `core/network/messages/server/colony/building/home/AssignUnassignMessage`. `api/colony/modules/IModuleContainer#getModule(Class)` (nullable); `getFirstModuleOccurance` is deprecated (line 179). | `Housing`: unite, split, move one housemate out. Risk R10. |
| Partners and family | `api/colony/ICitizenData.java` `getPartner` 286, `getChildren` 292, `getParents` 304 (names), `setPartner(int)` 322, `isRelatedTo` 350; `CitizenData.partner` defaults to 0 = none (line 295). | `preferMarriedParents`, births, children of divorce, mourners. |
| Leave | `api/colony/ICitizen.java#setPaused` line 57 (#8 above). | `leave_day`. |
| Departure | `api/colony/managers/interfaces/IEntityManager#removeCivilian` line 99; `api/colony/jobs/IJob#onRemoval` line 207. | `depart` effect (UNVERIFIED in game). |
| Renaming | `EntityCitizen#setCustomName(Component)` line 1782 also renames the citizen's data (what a name tag does). | New Arrival "Name it yourself" via `/colonyrelations name`. |
| Active colony | `core/colony/Colony.java#isActive` line 1925 (state not INACTIVE). | The colony clock stands still while inactive. |
| Leaders | `api/colony/IColony#getMessagePlayerEntities` line 175; `api/colony/permissions/IPermissions` `getOwner` 132, `getRank(Player)` 161, `getRankOfficer` 57. | Who gets alerts and may decide: the owner, or a player of Officer rank (Colony Nations gives the player that rank in colonies their faction holds), since 0.7.0 without a setting (D48). |
| Colony lookup | `api/colony/IColonyManager` `getColonyByDimension(int, ResourceKey)` 96, `getAllColonies` 150, `getColonyView(int, ResourceKey)` 332. | [Resolve] link names colony and dimension; login reminders; portraits. |
| Crafter recipes | `core/datalistener/CrafterRecipeListener.java` line 31 loads `crafterrecipes/` from every namespace. | Blacksmith Wedding Ring recipe. |
| Work speed (confirms #7) | No MineColonies code reads `DIG_SPEED`/`DIG_SLOWDOWN`; block-break delays come from tool and skill (`core/entity/ai/workers/AbstractEntityAIInteract#getBlockMiningTime` line 312). | `work_speed` is effectively walking speed (R8). |
| GUI textures | `minecolonies:textures/gui/builderhut/builder_paper_wide2.png` (400×244), `builder_button_large.png` (169×17, plus `_disabled`), `minecolonies:textures/gui/button_x.png` (14×15). BlockUI `controls/EntityIcon#setEntity`, XML `<entityicon>`; `Text` `wrap`/`textscale`. | Event window. |

No birth event still (ground truth #5): new children are found once a day by looking for unseen child citizens.

## Phase 3 additions (read 2026-12-06, same tag)

| Topic | Finding (file:line) | Used how |
|---|---|---|
| Right-click on a citizen | `core/entity/citizen/EntityCitizen.java#checkAndHandleImportantInteractions` (line 358): on the client, sneak + right-click sends `OpenInventoryMessage` (line 381), right-click opens `WindowInteraction` (line 387). | Both taken, so the dialogue opens from a Talk key and a "Talk…" button instead (D27). |
| Key mappings | `api/client/ModKeyMappings.java`: `new KeyMapping(name, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, key, category)`, registered in `RegisterKeyMappingsEvent`. | `client/ClientKeys`: same pattern; `ClientTickEvent.Post` reads `consumeClick()`. |
| Visitors | `api/colony/IVisitorData.java` line 11 extends `ICitizenData`; tavern visitors are `AbstractEntityCitizen`s too. | The Talk key ignores visitors. |
| Walking a citizen somewhere | `core/entity/citizen/EntityCitizen.java#getCitizenAI()` line 1872 (`ITickRateStateMachine<IState>`), `addTransition`; `api/entity/ai/statemachine/AIOneTimeEventTarget` (ctor `(IStateSupplier<S>)` line 42, ambiguous with `(S)` line 52 for a lambda: cast needed); `core/entity/pathfinding/navigation/EntityNavigationUtils#walkToPos` (line 131). Event transitions run before state transitions, and a non-null state from one ends that tick's work AI step. | `Dates#walk` for citizens with a job; jobless citizens use `getNavigation().moveTo`, as MineColonies' walk command does. UNVERIFIED in game; a failure is logged once and the date happens where they stand. |
| Date places | `api/colony/buildings/ModBuildings.java`: `tavern` (line 107), `cook` (74, the restaurant), `townHall` (93); `IBuilding#getBuildingType()`. | `Dates#places`. |
| Colony area | `api/colony/IColony#isCoordInColony(Level, BlockPos)` line 81. | A player standing in the colony is "home" for the Away rule. |
| Steward's checks | `api/colony/managers/interfaces/IRaiderManager#isRaided` line 103, `ICitizenDiseaseHandler#isSick` line 23, `ICitizenHappinessHandler#getHappiness`. | The morning report. |
| In-game tests | `core/colony/ColonyManager#createColony` (line 113): sets the owner, adds them as important player and close subscriber, claims chunks. `CitizenManager#createAndRegisterCivilianData` (line 327) + `spawnOrCreateCivilian`; `CitizenData#initForNewCivilian` (line 519) makes adults. | `src/gametest/.../PlayerRomanceGameTests`. |

## Phase 4 additions (read 2026-12-06, same tag)

| Topic | Finding (file:line) | Used how |
|---|---|---|
| **F1**: who is "related" | `core/colony/CitizenData.java#isRelatedTo` (line 804) returns true for siblings, children, parents by name **and the partner** (`partner == data.getId()`). | Our family check (`core/Kin#related`) leaves the partner out; with `isRelatedTo` the romance gate undid every citizen marriage once the partner field was written (phase-4 report, F1). |
| How a birth writes family | `core/colony/managers/ReproductionManager.java`: only while `getCurrentCitizenCount() < getMaxCitizens()` (line 92); `createAndRegisterCivilianData` (119); `addSiblings` / `addChildren` (169–177, 191); `setParents(name, name)` (181); `generateName(random, parentA, parentB, nameFile)` (182). | Adoption (`Family#adopt`) and the leader's child (`Family#leaderChild`) use the same calls, so the links are plain MineColonies data. |
| Citizen cap | `api/colony/managers/interfaces/ICitizenManager#getMaxCitizens` (line 88), `#getCurrentCitizenCount` (109). | The leader's child arrives only while the colony has room. |
| A citizen's things when they die | `core/entity/citizen/EntityCitizen.java` line 1610: `getGraveManager().createCitizenGrave(...)` holds the inventory. | Inheritance Dispute moves no items (D45). |
| Taking a citizen off their job | `api/colony/buildings/modules/IAssignsCitizen#removeCitizen` (line 21), found through `IBuilding#getModulesByType(IAssignsJob.class)`. | The `reassign` effect (Workplace Feud, Rival Suitors). |
| Town Hall pages | `core/client/gui/townhall/AbstractWindowTownHall` (constructor `(BuildingTownHall.View, String page)`, line 32); no module or tab API for the Town Hall. | The Social page subclasses it with our layout `assets/minecolonies/gui/townhall/colonyrelations_layoutsocial.xml`; the bookmark is added with BlockUI's `Loader` (D40). |
| Seen in the in-game test, not ours | `core/entity/ai/minimal/EntityAICitizenChild#visitHuts` (line 228) throws "bound must be positive" in a colony with no huts; MineColonies' state machine catches it and logs a warning. | Harmless in the bare test colony; noted so the warnings in the CI log are not mistaken for ours. |

## 0.5.0 additions and corrections (read 2026-12-06, same tag)

| Item | Where | Use |
|---|---|---|
| Inter-mod messages | NeoForge `InterModProcessEvent#getIMCStream()` and `IMCMessage#method/senderModId/messageSupplier`, the calls Colony Freight's `integration/Companions` already compiles against | `integration/Vetoes` reads `romance_veto` (a `BiPredicate<IColony, Integer>`) from other mods. |
| **Correction to row 10: citizen ids are reused** | `core/colony/managers/CitizenManager.java#createAndRegisterCivilianData` (lines 327-337): "This ensures that citizen IDs are getting reused": a new civilian takes the lowest free id from 1 up. | A newcomer can get the id of a citizen who left (removed, not dead; deaths already forget their records). Records keyed by id could then carry over (R25). Colony Nations keys its captive marks by UUID for this reason. |

## BlockUI pieces used

`com.ldtteam.blockui.Loader#createFromXMLFile(ResourceLocation, View)`, `PaneBuilders.tooltipBuilder()…build()` → `Tooltip#setText`, `controls/Gradient` (`setGradientStart/End`, `setSize`), `controls/Text#setText(Component)`, `views/ScrollingList#setDataProvider` and `#refreshElementPanes`, `Pane#setEnabled/setVisible`, `Pane#onUpdate` (called
every client tick by `BOScreen#tick`, used for the typing effect), `View#click` (first click shows the whole line). XML tags `button`, `text`, `gradient`, `list`, `box` (registered in `Loader` lines 36–53); colours `#AARRGGBB` (`Parsers.COLOR`).

## Public core-class calls (not stable API; each in the risk register)

| Call | Why |
|---|---|
| `core.client.gui.citizen.AbstractWindowCitizen` (subclassed) and `MainWindowCitizen#getCitizen()` | Relationships page with MineColonies' own tab bar; no API exists. Same as Colony Minds. |
| `core.colony.buildings.modules.LivingBuildingModule` (Phase 2) | Moving married couples into one home; no API type for homes exists. |
| `core.client.gui.AbstractWindowSkeleton` (Phase 2, subclassed) | The event window; Phase 3 dialogue and Journal windows. |
| `core.entity.citizen.EntityCitizen#getCitizenAI()` and `core.entity.pathfinding.navigation.EntityNavigationUtils#walkToPos` (Phase 3) | Sending a citizen to the date spot; no API for "walk there". Wrapped in try/catch (R16). |
| `core.client.gui.townhall.AbstractWindowTownHall` (Phase 4, subclassed) | The Social page inside the Town Hall window with MineColonies' own bookmarks; no API exists. Install wrapped in try/catch (R20). |

Everything else is `com.minecolonies.api`.
