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
| `ColonyPlayerRankChangedModEvent` | `getPlayer()`, `getOldRank()`, `getNewRank()` | logged; Phase 2 `officersCanLead` |
| `BuildingAddedModEvent`, `BuildingRemovedModEvent`, `BuildingConstructionModEvent` | `getBuilding()`, construction: `getWorkOrder()` | logged; Phase 2 housing |
| `CitizenAddedModEvent` | `getCitizen()`, `getSource()` (INITIAL/BORN/HIRED/RESURRECTED/COMMANDS; BORN never posted) | traits rolled/inherited |
| `CitizenDiedModEvent` | `getCitizen()`, `getDamageSource()` | logged; Phase 2 grief/widowed |
| `CitizenRemovedModEvent` | `getCitizenId()`, `getRemovalReason()` | Posted from `EntityCitizen#remove` for every entity removal (chunk unload, despawn, death), not only when a citizen leaves. Records are dropped only when `getCitizenManager().getCivilian(id)` is null (deaths remove the data first, `EntityCitizen` line 1654). The colony can be null. |
| `CitizenJobChangedModEvent` | `getCitizen()`, `getPreviousJob()` | logged |
| `CitizenBuriedModEvent` | `getCitizenName()`, `getGravePosition()`, `getBurialDay()`, `getUndertaker()` | logged; Phase 2 funeral |
| `PlayerEnteringModEvent`, `PlayerLeavingModEvent` | `getPlayer()` | logged |

Missing (no event): births (see #5), raids start/end (poll `IColony#getRaiderManager().isRaided()`), leisure start.

## BlockUI pieces used

`com.ldtteam.blockui.Loader#createFromXMLFile(ResourceLocation, View)`, `PaneBuilders.tooltipBuilder()…build()` → `Tooltip#setText`, `controls/Gradient` (`setGradientStart/End`, `setSize`), `controls/Text#setText(Component)`, `views/ScrollingList#setDataProvider`, `Pane#setEnabled/setVisible`. XML tags `button`, `text`, `gradient`, `list`, `box` (registered in `Loader` lines 36–53); colours `#AARRGGBB` (`Parsers.COLOR`).

## Public core-class calls (not stable API; each in the risk register)

| Call | Why |
|---|---|
| `core.client.gui.citizen.AbstractWindowCitizen` (subclassed) and `MainWindowCitizen#getCitizen()` | Relationships page with MineColonies' own tab bar; no API exists. Same as Colony Minds. |

Everything else is `com.minecolonies.api`.
