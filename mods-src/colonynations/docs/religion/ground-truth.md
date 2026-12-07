# Religion (spec 07): Phase 0 ground truth

Read in source on 2026-12-07. Nothing here was tested in game.

- MineColonies `v1.21.1-1.1.1420` (commit `eb1f788`). Paths starting `api/`, `core/` or `apiimp/` are relative to
  `src/main/java/com/minecolonies/`.
- Structurize `v1.21.1-1.0.840`. Paths starting `structurize:` are relative to `src/main/java/com/ldtteam/structurize/`.
- Colony Nations at `c4b405e` (current main). Prefixes for its Java code and the other addons:

  | Prefix | Path |
  |---|---|
  | `CN:` | `mods-src/colonynations/src/main/java/com/aexm/colonynations/` |
  | `CF:` | `mods-src/colonyfreight/src/main/java/com/aexm/colonyfreight/` |
  | `CR:` | `mods-src/colonyrelations/src/main/java/com/aexm/colonyrelations/` |

  Other repo paths are from the repo root.
- Earlier ground truth was reused and spot-checked:

  | Short name | File |
  |---|---|
  | GT-gov | `mods-src/colonynations/docs/government/ground-truth.md` |
  | GT-out | `mods-src/colonynations/docs/outposts/ground-truth.md` |
  | GT-freight | `mods-src/colonyfreight/docs/00-ground-truth.md` |
  | GT-rel | `mods-src/colonyrelations/docs/00-ground-truth.md` |

## Summary

| Q | Answer | Mixin? |
|---|---|---|
| 1 | Supported. A building goes in `minecolonies:buildings` and a job in `minecolonies:jobs`. The hut needs its own block entity type and a `WorkerBuildingModule`. The job and AI classes extend core classes. Colony Nations already ships six council jobs this way, and Colony Freight ships two huts without workers. Devotion fits Mana; teaching fits Knowledge. | No |
| 2 | Core `CitizenAI` decides each citizen's state in a private priority list. No API, event or registry adds a citizen state. Only the clergy's own job AI can run services; other citizens can be drawn to a temple through leisure. MineColonies stops work for night, rain, raids, mourning, sickness and hunger, but has no rest day. | Fallbacks need none; a real "attend service" state needs one (Scott decides) |
| 3 | Each citizen has a handler holding static, time-based and expiration-based modifiers. Unknown ids are dropped on load (confirmed); Colony Nations re-applies its own. The Mystical Site factor is `max(1, maxLevel/2)` with weight 1. A public happiness-function registry exists. | No |
| 4 | A pack is a folder with a `pack.json`. Packs are found in each mod jar at `blueprints/<modid>/<pack>/` and are keyed by name: a later pack with the same name replaces the earlier one. So a jar must ship its own pack. A hut keeps the pack and path it was built from. There is no palette swap. | No |
| 5 | MineColonies has no religious hut or job. The nearest is the Mystical Site (no worker, levels 1-5). The religious names in the bundled packs are all decorations. | No |

## Q1. Adding a hut and a job

1. **Building registry.**
   - `apiimp/CommonMinecoloniesAPIImpl.java:56` `BUILDINGS = key("buildings")`, created synced at `:230`.
   - Colony Freight adds to it with its own `DeferredRegister` on that key (`CF: building/FreightBuildings.java:35-41`).
2. **Entry builder** (`api/colony/buildings/registry/BuildingEntry.java`).
   - Methods: `Builder` `:41`, `setBuildingBlock` `:55`, `setBuildingProducer(BiFunction<IColony, BlockPos, IBuilding>)` `:67`,
     `setBuildingViewProducer` `:79`, `setRegistryName` `:91`, `createBuildingEntry` `:103`, `addBuildingModuleProducer` `:117`.
   - The display key is `"com." + namespace + ".building." + path` (`:124-127`).
   - `ModuleProducer(key, module, view)` (`:206-219`) throws `"Tried to register existing module: "+key` on a duplicate
     key, so prefix module keys with `colonynations_`.
   - Example to follow: the School (`apiimp/initializer/ModBuildingsInitializer.java:465-474`: `EmptyView` + `TEACHER_WORK`,
     `PUPIL_WORK`, `MIN_STOCK`, `STATS_MODULE`).
3. **Job registry and entry.**
   - `CommonMinecoloniesAPIImpl.java:58` `JOBS = key("jobs")`, created synced at `:232`.
   - `api/colony/jobs/registry/JobEntry.java`: `Builder` `:32`, `setJobProducer(Function<ICitizenData, IJob<?>>)` `:44`,
     `setJobViewProducer` `:56`, `setRegistryName` `:68`, `createJobEntry` `:80`.
   - Precedent in this repo: `CN: council/CouncilJobs.java:39-42` (a `DeferredRegister<JobEntry>` on `minecolonies:jobs`)
     and `:62-66` (`new JobEntry.Builder().setJobProducer(citizen -> new JobCouncillor(citizen, seat))...`).
   - Both registries are synced, so a client without the mod cannot join a server that has it (GT-gov §2). The pack is
     single player, so this does not matter here.
4. **Job class (core).**
   - `core/colony/jobs/AbstractJob.java:53`:
     `abstract class AbstractJob<AI extends AbstractAISkeleton<J> & ITickingStateAI, J extends AbstractJob<AI, J>> implements IJob<AI>`.
   - A job overrides `generateAI()` and `getModel()`, for example `core/colony/jobs/JobResearch.java:51-64`.
   - **MineColonies has no priest or monk model.** Ids in `api/client/render/modeltype/ModModelTypes.java` include `healer` `:33`,
     `teacher` `:34`, `druid` `:45` and `enchanter` `:46`.
   - The Colony Nations councillor uses `NOBLE_ID` and `ARISTOCRAT_ID` (`CN: council/JobCouncillor.java:38-41`).
5. **Job AI base classes (all core).**
   - The chain is `core/entity/ai/workers/AbstractAISkeleton.java:27`, then `AbstractEntityAIBasic.java:83`, then
     `AbstractEntityAISkill.java:12`, then `AbstractEntityAIInteract.java:36`.
   - Smallest model to copy: `education/EntityAIWorkResearcher.java:19`
     (`extends AbstractEntityAIInteract<JobResearch, BuildingUniversity>`). Its targets (`:49-53`) are
     `IDLE → START_WORKING → STUDY`.
   - Colony Nations' own AI uses the same pattern (`CN: council/EntityAICouncillor.java:19, 42-46`).
   - Teaching precedent: `EntityAIWorkTeacher.java:34` (`AbstractEntityAIInteract<JobTeacher, BuildingSchool>`). It gives
     each pupil `addXpToSkill(Skill.Intelligence, xp, ...)` (`:188`), and the XP scales with the teacher's Intelligence (`:163`).
6. **Skills** (`api/entity/citizen/Skill.java:10-150`).
   - The 11 skills are Athletics, Dexterity, Strength, Agility, Stamina, Mana, Adaptability, Focus, Creativity, Knowledge
     and Intelligence.
   - Each skill has a complementary and an adverse skill. Mana: complementary Focus, adverse Stamina (`:80-93`).
     Knowledge: complementary Stamina, adverse Creativity. Intelligence has neither (`:150-162`).
   - Devotion fits **Mana**, which MineColonies uses for its spiritual jobs (`core/colony/buildings/modules/BuildingModules.java`):
     - healer: Mana and Knowledge (`:479-481`);
     - enchanter: Mana and Knowledge (`:608-609`);
     - undertaker: Strength and Mana (`:618-621`).
   - Teaching fits **Knowledge**:
     - teacher: `WorkerBuildingModule(ModJobs.teacher.get(), Skill.Knowledge, Skill.Mana, true, (b) -> 1)` (`:412-415`);
     - researcher: Knowledge and Mana (`:417-420`);
     - Intelligence is what pupils and students gain (`:407-410`).
   - Colony Nations' Spiritual council seat already uses Focus and Mana (`CN: council/CouncilJobs.java:58`).
   - Suggestion: clergy with primary Mana and secondary Knowledge.
7. **Worker module and workers per level.**
   - `core/colony/buildings/modules/WorkerBuildingModule.java:68-73`:
     `WorkerBuildingModule(JobEntry, Skill primary, Skill secondary, boolean canWorkingDuringRain, Function<IBuilding,Integer> sizeLimit)`.
   - The number of workers is `getModuleMax()`, which returns `sizeLimit.apply(building)` (`:230-232`). Examples:
     - teacher `(b) -> 1`;
     - university `ICommonBuilding::getBuildingLevel`;
     - student `2 * b.getBuildingLevel()`.
   - Auto-hire happens in `onColonyTick` (`:165-175`).
   - `canWorkDuringTheRain()` is true at the hut's maximum level or when the flag is set (`:264-267`).
8. **Hut block.**
   - `api/blocks/AbstractBlockHut.java:59`. Its abstract methods are `getHutName()` (`api/blocks/AbstractColonyBlock.java:136`)
     and `getBuildingEntry()` (`:163`).
   - Override two methods: `getRegistryName()`, which defaults to the `minecolonies:` namespace (`:289-292`), and
     `newBlockEntity()`, which creates the shared type (`:140-145`).
   - `getBlueprintName()` returns the building registry path (`AbstractBlockHut.java:345-348`).
9. **Block entity.**
   - The shared type only accepts MineColonies' own huts: `apiimp/initializer/TileEntityInitializer.java:23`
     `BlockEntityType.Builder.of(TileEntityColonyBuilding::new, ModBlocks.getHuts())`.
   - So an addon registers its own type with the public constructor `TileEntityColonyBuilding(BlockEntityType, BlockPos, BlockState)`
     (`core/tileentities/TileEntityColonyBuilding.java:138`) and sets the public field `registryName` (`:113`).
10. **Window.**
    - With `EmptyView`, `AbstractBuildingView#getWindow()` (`core/colony/buildings/views/AbstractBuildingView.java:376-383`) picks:
      - `WindowHutWorkerModulePlaceholder` when the hut has a `WorkerBuildingModuleView`. Its layout is
        `minecolonies:gui/windowhutworkerplaceholder.xml` (`core/client/gui/huts/WindowHutWorkerModulePlaceholder.java:23`),
        and it shows the worker list.
      - Otherwise `WindowHutMinPlaceholder` (`core/client/gui/WindowHutMinPlaceholder.java:21`).
    - Module tabs come from `IBuildingModuleView` (`api/colony/buildings/modules/IBuildingModuleView.java`): `isPageVisible` `:40`,
      `getWindow` `:47`, `getIconResourceLocation` `:64`, `getDesc` `:74`.
    - Module windows extend `AbstractModuleWindow`, a core class (`core/client/gui/AbstractModuleWindow.java:20`). Example:
      `CF: ui/WindowDock.java:20` with `assets/colonyfreight/gui/dock.xml`.
11. **How Colony Freight did it: two huts, no job.**
    - `CF: building/FreightBuildings.java:43-57` registers the Depot: its block, its `ItemBlockHut`, its own block entity
      type (`:47-49`) and its `BuildingEntry` with `EmptyView` and one module (`:51-57`). The Dock follows at `:60-74`.
    - `CF: building/BlockHutDepot.java:14` overrides `getRegistryName` (`:36-39`) and `newBlockEntity` (`:42-47`).
    - `BuildingDepot.java:13` extends `AbstractBuilding`, a core class.
    - The worker job was dropped. Risk R9 says "Courier Lodge would need an addon courier job and AI | Removed"
      (`mods-src/colonyfreight/docs/07-compatibility-and-risks.md:55`).
    - So the job precedent is Colony Nations' council, which is attached to the Town Hall through `getModuleProducers()`
      (`CN: council/CouncilJobs.java:140-147`).
12. **Removing the mod.**
    - An unknown building is skipped on load (`core/colony/buildings/registry/BuildingDataManager.java:73`,
      `"Unknown building type '%s'."`).
    - An unknown job makes the citizen load with no job (`core/colony/jobs/registry/JobDataManager.java:44`).
    - Colony Freight's risk R19 (`07-compatibility-and-risks.md:65`): "the hut blocks (and items inside the hut block
      itself) disappear with the mod, the racks and their items stay in the world". The same applies to a temple.

## Q2. Citizen daily schedule

1. **States.** `api/entity/ai/statemachine/states/CitizenAIState.java:6-16`: `IDLE, FLEE, EATING, SICK, SLEEP, MOURN, WORK, WORKING, INACTIVE`.
2. **The decider is `core/entity/ai/workers/CitizenAI.java:45`.**
   - It registers `new AIEventTarget<IState>(AIBlockingEventType.EVENT, () -> true, this::decideAiTask, 10)` (`:66`).
   - Its minimal AIs sit in a private list (`:60`, filled at `:69-74`): avoid, eat, wander, sick, sleep and mourn.
   - `WORK` and `WORKING` tick the job's own AI (`:80-106`).
3. **Priority order in the private `calculateNextState()`** (`:135-262`):
   1. Guards: eat or sick, otherwise work (`:137-152`).
   2. Sick and sleeping at the hospital (`:155-159`).
   3. **Raid**: when `isRaided()`, everyone goes to `SLEEP` (`:162-167`).
   4. **Night**: `!WorldUtil.isPastTime(world, NIGHT - 2000)`, which means day time is past 10600, so the citizen sleeps
      once `shouldGoSleep()` (`:170-184`). `NIGHT = 12600` (`api/util/constant/CitizenConstants.java:245`).
      `isPastTime` is `getDayTime() % 24000 <= t` (`api/util/WorldUtil.java:177-180`).
   5. Sick or hurt (`:205-209`).
   6. Eat (`:212-215`).
   7. **Mourning** (`:218-230`).
   8. **Rain**: `IDLE` unless the citizen should work in rain (`:233-242`). That holds when the config
      `workersalwaysworkinrain` is set (default false, `api/configuration/ServerConfiguration.java:137`), when the
      `WORKING_IN_RAIN` research is done, or when the worker module's rain flag is set (`:306-327`).
   9. Pupils stop after noon (`:245-249`).
   10. **Work** if `!canGoIdle()` and (`getLeisureTime() <= 0 || !canAIBeInterrupted()`) (`:251-258`).
   11. Otherwise `IDLE` (`:260-261`).
   
   There is no rest day or festival. `holidayfeatures` is only a client cosmetic (`api/configuration/ClientConfiguration.java:37`).
4. **Leisure time.**
   - `ICitizenData#getLeisureTime()` (`api/colony/ICitizenData.java:466`) has no setter.
   - `core/colony/CitizenData.java:1663-1670`: a random roll, more likely in a higher-level home, starts 3 minutes of leisure.
   - Going to sleep resets it (`setAsleep`, `:1235-1240`).
   - During leisure a worker drops to `IDLE`.
5. **Where idle citizens go** (`core/entity/ai/minimal/EntityAICitizenWander.java`).
   - Sub-states: `GO_TO_LEISURE_SITE`, `WANDER_AT_LEISURE_SITE`, `READ_A_BOOK` (`:43-48`).
   - `decide()` (`:258-289`): with a 5% chance (`LEISURE_CHANCE = 5`, `:38`) it calls `getRandomLeisureSite()`. Otherwise
     the citizen wanders. Children and guards are excluded (`canUse`, `:293-297`).
   - `getRandomLeisureSite()` (`core/colony/managers/RegisteredStructureManager.java:384-433`) draws `nextInt(4)`:
     - 0: the Town Hall, if level 3 or more;
     - 0-1, when not raining: a building that is `instanceof BuildingMysticalSite` (`:403`), or else a Library or University;
     - 0-2: a tavern;
     - raining: the Town Hall;
     - otherwise: a random registered leisure site.
6. **Public leisure API.**
   - `IRegisteredStructureManager#addLeisureSite(BlockPos)` (`api/colony/managers/interfaces/IRegisteredStructureManager.java:87`),
     `removeLeisureSite` (`:94`), `getRandomLeisureSite` (`:236`).
   - **Gotcha**: `cleanUpBuildings` drops every loaded site that is not a `TileEntityDecorationController`
     (`RegisteredStructureManager.java:359-365`). So a hut position added by code is removed again.
   - MineColonies registers a site when a Decoration Controller tagged `leisure` is placed
     (`core/blocks/BlockDecorationController.java:210-216`). `TAG_LEISURE = "leisure"` is at
     `api/util/constant/SchematicTagConstants.java:50`, registered at `core/MineColonies.java:180`.
   - So a temple blueprint can carry a `leisure` controller.
7. **No API for a new activity.**
   - The MineColonies event bus cannot cancel events, and it has no leisure-start event (GT-out §2; GT-rel line 50).
   - The citizen state machine is reachable only through `EntityCitizen#getCitizenAI()`
     (`core/entity/citizen/EntityCitizen.java:1872`), a core class. It is not on `AbstractEntityCitizen`.
   - `IStateMachine#addTransition` is public (`api/entity/ai/statemachine/basestatemachine/IStateMachine.java:23`), but
     `CitizenAI` keeps a private `lastState` and re-decides every 10 ticks. What an injected state would do is `UNVERIFIED`.
   - `ICitizen#setPaused` (`api/colony/ICitizen.java:57`) sends the job AI to `PAUSED` (`core/entity/ai/workers/AbstractEntityAIBasic.java:249-257`).
     Then `bePaused()` (`:1849`) wanders and visits the citizen's own buildings, not a building we choose. Colony Relations
     uses this switch for leave days (GT-rel #8).
8. **Fallback without a Mixin.**
   - (a) The clergy's **own** job AI runs services at the temple (prepare, preach, teach). This is fully supported (Q1.5).
   - (b) Attendance of other citizens is abstract: a daily number from population, devotion and temple capacity. Its effect
     is happiness (Q3), not pathing.
   - (c) For visible crowds, put a `leisure` controller in each temple blueprint. Optionally the temple class extends the
     core class `BuildingMysticalSite`, so the leisure draw and the happiness factor count it.
   - (d) Festivals: a colony-wide modifier for N days, plus a procession in the clergy AI. Do not pause other jobs.
   - A true "attend service" state for every citizen would need a Mixin into `CitizenAI#calculateNextState`. That is a
     decision for Scott.

## Q3. Happiness

1. **Handler.** `api/entity/citizen/citizenhandlers/ICitizenHappinessHandler.java`: `addModifier` `:22`, `resetModifier` `:29`,
   `getModifier` `:37`, `processDailyHappiness` `:44`, `getHappiness` `:52`, `getModifiers` `:75`.
2. **Modifier classes** (`api/entity/citizen/happiness/`).

   | Class or supplier | Line | Behaviour |
   |---|---|---|
   | `StaticHappinessModifier(id, weight, supplier)` | `:20` | On or off |
   | `TimeBasedHappinessModifier(id, weight, supplier, Tuple<Integer,Double>...)` | `:47` | Factor changes with days |
   | `ExpirationBasedHappinessModifier(id, weight, supplier, period)` | `:35` | Applies while `0 < days <= period`, else factor 1.0 (`:51-58`); `dayEnd` counts days down (`:67-73`) |
   | `StaticHappinessSupplier(double)` | `:24` | Fixed value |
   | `DynamicHappinessSupplier(ResourceLocation)` | `:33` | Looks the function up in the registry; returns the last cached value if it is missing (`:63-72`) |

3. **Default ids and weights** (`core/entity/citizen/citizenhandlers/CitizenHappinessHandler.java:55-82`; ids in
   `api/util/constant/HappinessConstants.java:47-61`).

   | Id | Weight |
   |---|---|
   | security | 4 |
   | food | 3 |
   | homelessness | 3 |
   | social | 2 |
   | unemployment | 2 |
   | health | 2 |
   | slepttonight | 1.5 |
   | school | 1 |
   | mysticalsite | 1 |
   | idleatjob | 1 |

4. **Formula.** `getHappiness` (`:139-158`) is `min(10, 10·Σ(factor·weight)/Σweight·(1 + research HAPPINESS))`.
   - A modifier with factor exactly 1.0 is skipped (`:148`).
   - `addModifier` puts by id, so it replaces an existing modifier with the same id (`:94-98`).
5. **Unknown ids are dropped on load (confirmed).**
   - `read` (`:162-186`) keeps only ids already present or listed in `VALID_HAPPINESS_MODIFIERS`
     (`HappinessConstants.java:63-77`; the check is at `:176`).
   - The same rule makes removing the mod clean.
   - Colony Nations' workaround:
     - `CN: core/EventService.java:57-61` explains it; the id `"colonynations_diplomacy"` is at `:65` with weight 1.0 at `:66`.
     - `setHappiness` (`:571-589`) re-adds an `ExpirationBasedHappinessModifier` with a `StaticHappinessSupplier`.
       The doc comment says this happens every minute.
   - Colony Relations does the same with the prefix `cr_` (`CR: core/life/Moods.java:33, 174`).
6. **Registries.**
   - `CommonMinecoloniesAPIImpl.java:71-72` defines `happinessfactortypes` and `happinessfunction`, both synced (`:245-246`).
   - Entry classes: `HappinessRegistry.java` `HappinessFactorTypeEntry` (`:46-64`) and
     `HappinessFunctionEntry(Function<ICitizenData, Double>)` (`:105-128`).
   - MineColonies fills them in `apiimp/initializer/ModHappinessFactorTypeInitializer.java:24-54`.
   - An addon can register a function such as `colonynations:devotion` and use it through `DynamicHappinessSupplier`.
     The modifier must still be re-added after every load (item 5).
7. **Mystical Site factor.**
   - `ModHappinessFactorTypeInitializer.java:45` registers it; the formula is in `CitizenHappinessHandler.java:310-313`:
     `Math.max(1, getMysticalSiteMaxBuildingLevel() / 2.0)`.
   - That gives 1.0 (no effect) at levels 0-2, 1.5 at level 3, 2.0 at level 4 and 2.5 at level 5, with weight 1.
   - Only buildings that are `instanceof BuildingMysticalSite` count (`RegisteredStructureManager.java:526-539`, added at `:778-781`).

## Q4. Style packs

1. **pack.json.**
   - Fields (`structurize:storage/StructurePackMeta.java:77-101`): `name`, `icon`, `authors[]`, `desc`, `mods[]`, `version`,
     `pack-format`.
   - `pack-format` must be 1 (`structurize:storage/StructurePacks.java:45, 668`).
   - A pack whose `mods` lists a mod that is not loaded is skipped (`:671-678`).
   - Example: `src/main/resources/blueprints/minecolonies/medievaloak/pack.json` (`"name": "Medieval Oak"`).
2. **Layout and names.**
   - Category folders: `agriculture`, `craftsmanship`, `decorations`, `education`, `fundamentals`, `infrastructure`,
     `military`, `mystic`, `walls`.
   - Hut files are `<blueprintName><level>.blueprint`, for example `mystic/mysticalsite1..5.blueprint`.
   - The level is read from the digit before `.blueprint` (`AbstractBlockHut.java:279-288`).
3. **Anchor.** `core/placementhandlers/main/SurvivalHandler.java:98` reads
   `blueprint.getBlockState(blueprint.getPrimaryBlockOffset())` (`structurize:blueprints/v1/Blueprint.java:587`).
4. **Which blueprint a hut uses.**
   - The player picks the pack and the file in the build tool. `AbstractBlockHut#onBlockPlacedByBuildTool` (`:103-122`)
     stores both.
   - The building copies them from its block entity. Without them it uses the colony's pack
     (`RegisteredStructureManager.java:579-588`). The default pack is `"Colonial"` (`api/util/constant/Constants.java:38`).
   - Upgrades use the **building's own** pack and path, with the last digit replaced (`core/colony/workorders/WorkOrderBuilding.java:48-78`).
   - The hut window offers only that pack (`core/client/gui/WindowBuildBuilding.java:264-278`).
5. **Missing blueprint.**
   - When the next level is missing, Build and Repair are hidden and only "pick up building" is shown
     (`WindowBuildBuilding.java:318-325`).
   - Colony Nations AI towns try the town's pack, then the culture's packs, then "Minecolonies Original"
     (`CN: settlement/Materializer.java:334-368`).
6. **Packs in a mod jar.**
   - `structurize:storage/ServerStructurePackLoader.java:70` calls `findResource(BLUEPRINT_FOLDER, modId)` for every mod.
     `BLUEPRINT_FOLDER = "blueprints"` (`structurize:api/constants/Constants.java:24`).
   - Every subfolder becomes an immutable pack (`:81-93`).
   - Then the game folder's `blueprints/` is read (`:96-106`), then client caches (`:109-130`).
7. **A jar cannot add to another pack.** Packs are stored with `packMetas.put(pack.getName(), pack)` (`StructurePacks.java:51, 685`).
   A pack with the same name replaces the earlier one whole, and the game folder is read last. So Religion ships its own
   pack or packs, with `"mods": [..., "colonynations"]`.
8. **Colony Freight's pack.**
   - `mods-src/colonyfreight/src/main/resources/blueprints/colonyfreight/freight/pack.json` (`"name": "Colony Freight"`)
     holds `logistics/depot1..5` and `freightdock1..5`.
   - The files are generated by `tools/blueprints/gen_blueprints.py`. Its rules for authors are at `docs/05-blueprints.md:24-28`.
   - Freight's own docs say in-game listing is `UNVERIFIED` (`:17-18`).
9. **Palette.**
   - Structurize has only placeholder blocks: `blockSubstitution`, `blockSolidSubstitution`, `blockFluidSubstitution`,
     `blockTagSubstitution` (`structurize:blocks/ModBlocks.java:52-55`).
   - Its "replace" is a world-area operation of the scan tool (`structurize:operations/ReplaceBlockOperation.java:20, 45`).
   - Placement handlers apply to every block of a type, game-wide (`PlacementHandlers.java:87, 141`).
   - Domum Ornamentum blocks keep their materials in block entity data (`DoBlockPlacementHandler.java:3-7`).
   - **No feature themes one blueprint to many packs.** Fallback: generate one blueprint per theme. GT-out §4 reached the
     same conclusion, and Palette Swap is not in the pack.

## Q5. Existing religious content

1. **No religious building or job.** A grep of `api/colony/buildings/ModBuildings.java` (55 ids), `api/colony/jobs/ModJobs.java`
   and `api/blocks/ModBlocks.java` for church, chapel, temple, priest, monk, shrine, cleric, abbey and monastery found nothing.
2. **The Mystical Site** (`ModBuildings.java:55` `"mysticalsite"`).
   - It is registered with **no modules**, so it has no worker (`apiimp/initializer/ModBuildingsInitializer.java:596-601`).
   - `core/colony/buildings/BuildingMysticalSite.java:12` extends `AbstractBuilding implements IMysticalSite`; maximum level 5 (`:19`).
   - What it does:
     - the happiness factor (Q3.7);
     - a leisure destination when it is not raining (Q2.5);
     - a resurrection bonus for the undertaker, `maxLevel × 0.005` (`core/entity/ai/workers/service/EntityAIWorkUndertaker.java:398`;
       `api/util/constant/UndertakerConstants.java:41`).
   - It is unlocked by the research `civilian/ambition`, which costs 1 diamond (`core/generation/defaults/DefaultResearchProvider.java:687-691`).
   - Blueprints `mystic/mysticalsite1..5` exist in 21 of the 23 pack folders. `truedwarven` (Stalactite Caves) and the
     empty `template` have none. `original` adds `altmysticalsite1..5`, and `cavern` has three variants.
3. **Religious names in the bundled packs** (`src/main/resources/blueprints/minecolonies/`). None is a hut.

   | Pack | File | Kind |
   |---|---|---|
   | Ancient Athens | `decorations/structures/temple_of_zeus.blueprint` | Decoration |
   | Pagoda | `decorations/decorative/purification_shrine.blueprint` | Decoration |
   | Pagoda | `decorations/statues/buddha_*.blueprint` (10) | Decoration |
   | Pagoda | `decorations/playerhome/pagoda1..3` | Player home, not religious |
   | Desert Oasis | `sandstone/decorations/parks/shrine.blueprint` | Decoration |
   | Cavern | `decorations/small_deco/zenstatue`, `connector_deco/corridorpagodas` | Decoration |
   | Original | `decorations/statues/statueposeidon.blueprint` | Decoration |

   - `cross*` files are road crossings and `altarchery*` means "alt archery".
   - Nothing is named church, chapel, cathedral, mosque, monastery, abbey, altar or sanctuary.
4. **How to integrate.**
   - Add our own hut, for example `colonynations:temple`. Never replace the Mystical Site or reuse its keys.
   - The Religion module can read the Mystical Site as a lesser holy site through `getMysticalSiteMaxBuildingLevel()`
     (`IRegisteredStructureManager.java:110`).
   - If the temple extends `BuildingMysticalSite`, MineColonies' own happiness, leisure and resurrection rules count it.
     Then do not add the same bonus twice.
   - Decorations such as the Temple of Zeus and the shrines could count as shrines only through a Decoration Controller
     tag (`UNVERIFIED`).

## Colony Nations integration points (current main)

1. **`CN: power/threat/Threat.java`.**
   - `:16` documents intent as `min(1, goals + ... + ultimatum + religion)`.
   - The `Facts` record (`:41-42`) has `boolean ultimatum, double religion, boolean predatory, int predatoryOthers`.
   - The religion term is added at `:145-148`: `sum += d.religion * Math.min(1, f.religion()); reasons.add("religion")`.
2. **`CN: power/threat/ThreatDay.java:326-328`.** In `facts(World, Nation, Nation, Estimate)` (`:306`) the religion
   argument is `0`: `... w.ultimatums.contains(b.id + ">" + a.id), 0, predatory, ...`.
3. **`CN: data/ThreatDef.java:71-72`** in `Intent` (`:49`): `public double religion = 0.0;`, commented
   "spec 07; 0 until the Religion module exists".
   - Data: `mods-src/colonynations/src/main/resources/data/colonynations/colonynations/threat_coefficients/default.json:51`
     `"religion": 0.0`.
4. **`CN: faction/Goals.java`.**
   - `:38-41`: `ACTIONS = List.of("found_settlement", "propose_trade", "send_missionaries", "raid", "demand_tribute", "build_road")`,
     commented "hooks: no AI reads them".
   - `interactions()` (`:360`) at `:396`: `// "other_religion": no state religions until spec 07; never matches.`
   - Data source: `mods-src/colonynations/tools/textgen/factions.py:118-131` (`faith_propagation`: `send_missionaries` 2.0,
     `faith` 1.6) and `:221-222` (`faith_other_religion`, friction −0.2 opinion per day).
5. **The "faith" factor tag.** `Goals.factor` (`CN: faction/Goals.java:307`) is used by:
   - `CN: diplomacy/ProposalEvaluator.java:205-218` `termsValue`;
   - `CN: project/Projects.java:335`;
   - `CN: government/Ministries.java:267`: `Math.sqrt(Goals.factor(..."faith") * Goals.factor(..."prestige"))`, the spiritual
     ministry; `Council.SPIRITUAL` also appears at `:67, 385`.
   - Data that sets it: `goals/faith_propagation`, `projects/monument`, `treaties/marriage_alliance`, `personalities/pious`
     (`tools/textgen/content.py:120, 143, 253`).
6. **`mods-src/colonynations/tools/textgen/government.py:525-551` `INSTITUTION_STATUS`.**
   - `temple_exemption: ("waits", "07")` (`:533`);
   - `conquest_conversion: ("waits", "07")` (`:548`);
   - `communal_autonomy: ("waits", "07")` (`:550`);
   - their definitions are at `:146, 338, 363`, and `"07": "Religion"` at `:553`.
7. **`CN: core/FactionPanelService.java:344`**: `Row.line(Component.translatable("colonynations.panel.religion", unknown()))`.
8. **`CN: government/Sultanate.java:75-76`**: `public static volatile double protectedShare`, described as a "stand-in for
   module 07's faiths".
   - It is used in `protectedPeople(s)` (`:131-135`) as population × share, for simulated towns only.
   - Config: `CN: config/NationsConfig.java:475-477` (`protectedShare`, default 0.3), read at `:803-804`.
9. **`CN: territory/Traffic.java:7-11`**: "Missionaries wait for module 07".
   - API: `record(a, b, day)` (`:22`), `perDay` (`:48`), `DAYS = 7` (`:15`). It is kept in memory only.
   - It is fed by `CN: core/TerritoryAdjacency.java:43, 164, 329`.
10. **Daily order.** `CN: core/NationsService.java:363-390` `newDay()` runs:
    1. queue the simulated towns;
    2. relations prune and drift;
    3. `talk`, `diplomacy`, `ai`, `wars`, `trade`, `projects`, `events`, `factions`, `governments`, `power`;
    4. `markDirty()`.
    
    Religion fits after `governments` and before `power`, so threat can read religious friction the same day.
11. **`CN: data/Content.java:28-32` `FOLDERS`** lists 29 folders, the last being `"strategy_weights"`. A new folder also
    needs a `case` in `Builder.add` (`:176`).
12. **`mods-src/colonynations/tools/validate_data.py:533-563` `content_rule_checks`.**
    - It fails a non-`.note` text or data document that puts a KILLING word next to a RITE word (`killing_rite`, `:499-506`).
    - **The RITE list already includes `temple`, `priest`, `festival`, `worship`, `holy`, `shrine`, `altar`** (`:486-488`).
    - So any history of sacrifice must stay in codex `.note` keys.
13. **`CN: integration/RelationsLink.java:24-25, 42-51`** sends the IMC message `romance_veto` (a `BiPredicate<IColony, Integer>`).
    - Colony Relations reads it in `CR: integration/Vetoes.java:22, 44-46`.
    - `CR: core/Compatibility.java` is a different thing: trait compatibility, `baseline()` `:69-79`
      (+15 per harmonizing pair, −15 per clashing pair, clamped to ±50).
    - A faith term in courtship would need a new IMC method. Nothing exists yet.
14. **Saves.**
    - `CN: persist/WorldState.java:24-25`: `SCHEMA_VERSION = 2`, with the comment "Increase when the layout changes".
    - The maps `power` (`:73`), `threats` (`:75`), `strategies` (`:80`) and `coalitions` (`:84`) were added without a bump.
      Gson leaves missing fields at their defaults, and `WorldStateJson.repair` (`CN: persist/WorldStateJson.java:123`)
      fills nulls (`:154-163`).
    - `mods-src/colonynations/docs/power/design.md:176` says "schema stays 2".
    - A `religions` map can follow the same pattern.
15. **How AI towns build.**

    | Class | What it does |
    |---|---|
    | `CN: sim/BuildPlanner.java:27` | Utility score `Σ weight·need·helps / (cost/5)` over food, housing, defense, production and prestige |
    | `CN: data/BuildingProfile.java:7-15` | Profile fields `type` (a MineColonies path) and `blueprint` (a file name) |
    | `CN: settlement/Materializer.java:68` | Founds the colony and pastes the buildings |
    | `CN: settlement/Construction.java:53` | Upgrades and new buildings on wake; matches buildings by registry **path** only (`:257`) |
    | `CN: settlement/Layout.java` | Finds plots |

    There is no `mysticalsite` profile yet.

## UNVERIFIED items and fallbacks

1. **A state injected through `getCitizenAI()`.** Fallback: the clergy AI holds the service, lay attendance is abstract,
   and each temple blueprint carries a `leisure` controller. A real state needs a Mixin, which Scott decides.
2. **How often citizens visit a `leisure` controller** (a 5% chance, then only the last branch of a 1-in-4 draw).
   Fallback: measure it with a GameTest. If it is too rare, extend `BuildingMysticalSite`.
3. **An addon class extending `BuildingMysticalSite`.** Its effect on the window and on the research gate is untested.
   Fallback: a separate hut with its own happiness modifier.
4. **A style pack inside the jar being listed and placed in game** (Colony Freight's own docs say this is unverified).
   Fallback: Colony Freight's scan-tool plan (`docs/05-blueprints.md:19-20`).
5. **Rewriting Domum Ornamentum material data per theme.** The DO source was not read. Fallback: separate blueprints
   per theme, using vanilla blocks only.
6. **An addon function in `minecolonies:happinessfunction`.** Fallback: a `StaticHappinessSupplier` re-applied every
   minute, as `EventService` does.
7. **A clergy model.** MineColonies has none. Fallback: reuse `healer`, `teacher`, `druid`, `enchanter` or `noble`.
   New textures need a licence check and Scott's approval.
8. **Service hours.** The time checks in `CitizenAI` are hard-coded for pupils. Fallback: the clergy AI checks the time
   of day itself (`WorldUtil`, `CitizenConstants`).
9. **Path collision.** `Construction:257` matches buildings by path only. Fallback: give the temple a path no other mod
   uses, for example `cn_temple`.
