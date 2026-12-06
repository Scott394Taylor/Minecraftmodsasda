# Government (Factions module 01): Phase 0 ground truth

Answers to the ten Phase 0 questions of spec 01, checked in source. Paths are in the MineColonies repository at tag
`v1.21.1-1.1.1420` (the version the pack runs and this mod compiles against; `gradle.properties`,
`minecolonies_file=9624268`) unless another project is named. Line numbers are from that tag. Colony Nations'
earlier ground truth ([../00-ground-truth.md](../00-ground-truth.md)) is not repeated; this file adds what the
Government module needs.

Status words: **Verified** = read in source. **Not verified** = could not be checked; the fallback is given.
The council code (questions 1 and 2) compiled and ran in CI on PR 21: GameTest `GovernmentGameTests` found six
council jobs in the registry and seven modules on the Town Hall, appointed and dismissed a Regent in a real Town
Hall, and found no request resolvers on it (runs 47632274642 and 47632859269). The rest of this file is source
reading only.

## 1. Town Hall: class, modules, window, adding a tab and jobs

**Verified.**

- Building: `com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall`, registered in
  `src/main/java/com/minecolonies/apiimp/initializer/ModBuildingsInitializer.java:388-394`. It has **one** module,
  `TOWNHALL_SETTINGS` (`core/colony/buildings/modules/BuildingModules.java:523-530`): a settings module. No worker
  module, so a stock Town Hall employs nobody and owns no request resolvers.
- Window: `core/client/gui/townhall/AbstractWindowTownHall.java` and its pages (`WindowMainPage`,
  `WindowInfoPage`, `WindowPermissionsPage`, `WindowCitizenPage`, `WindowStatsPage`, `WindowAlliancePage`,
  `WindowSettings`). `shouldRenderDefaultSidebar()` returns false (line 57), so the Town Hall never draws the module
  tabs other huts have. Pages are switched by bookmark buttons; each page hides the panes `<id>0` and `<id>` and
  shows `<id>1` for its own id.
- Adding a tab: there is no API. Colony Nations already adds its Nations bookmark with BlockUI's public `Loader` when
  a Town Hall window opens (`ui/TownHallTabs.java`, the approach Colony Trade proved in game). The Government
  bookmark is added the same way, and all bookmarks are re-spaced (16 px apart with 10 bookmarks).
- Adding modules to an existing building: `BuildingEntry#getModuleProducers()` returns the entry's live list
  (`api/colony/buildings/registry/BuildingEntry.java:165`). A mod can add a `BuildingEntry.ModuleProducer` to it in
  common setup, before any colony exists. Colony Freight already does this for the Warehouse. `ModuleProducer`'s
  constructor rejects a duplicate key (`BuildingEntry.java:206-219`), so the keys are prefixed `colonynations_`.
- Save safety of an added module: a building loads a module's data only if the saved compound contains that module's
  key (`core/colony/buildings/AbstractBuilding.java:353-355`). Data under a key no installed module claims is
  skipped. So removing this mod leaves six unread sub-tags in the Town Hall's data and nothing else.

## 2. Adding a job, job and skill APIs

**Verified.**

- Jobs are a NeoForge registry: key `minecolonies:jobs` (`apiimp/CommonMinecoloniesAPIImpl.java:58`), created as a
  synced registry (line 232). MineColonies fills it with `DeferredRegister.create(CommonMinecoloniesAPIImpl.JOBS, ...)`
  (`apiimp/initializer/ModJobsInitializer.java:19`). Another mod can register into the same registry under its own
  namespace with `DeferredRegister.create(ResourceKey, modid)`.
- A job entry is built with `JobEntry.Builder` (`api/colony/jobs/registry/JobEntry.java:32-88`): a job producer
  `Function<ICitizenData, IJob<?>>`, a view producer and a registry name.
- A citizen works in a building through a `WorkerBuildingModule(JobEntry, Skill primary, Skill secondary,
  boolean canWorkDuringRain, Function<IBuilding,Integer> sizeLimit)`
  (`core/colony/buildings/modules/WorkerBuildingModule.java:68-73`). Its `onColonyTick` hires a jobless citizen when
  the hut's hiring mode allows it (lines 165-176).
- Skills: enum `com.minecolonies.api.entity.citizen.Skill` (Athletics, Dexterity, Strength, Agility, Stamina, Mana,
  Adaptability, Focus, Creativity, Knowledge, Intelligence). Work experience goes to the module's two skills through
  `ICitizenExperienceHandler#addExperience(double)`.
- The simplest stock worker AI to model on is the researcher:
  `core/entity/ai/workers/education/EntityAIWorkResearcher.java:45-55` (three states).
- If a job type is missing on load (mod removed), `core/colony/jobs/registry/JobDataManager.java:27-47` logs
  "Unknown job entry" and returns null: the citizen loads without a job.
- Because the job registry is synced, a client without this mod cannot join a server that has it. The pack is single
  player, so this does not matter here; it is listed as a compatibility note.

## 3. Raids

**Verified** (reading only; no raid code is written in Phase 1).

- Manager: `core/colony/events/raid/RaidManager.java`. Nightly check `onNightFall()` (line 741), eligibility
  `canRaid()` (798), raid level `getColonyRaidLevel()` (826), spawn point `calculateSpawnLocation()` (487).
- Raider types (event ids, all `minecolonies:`): `barbarian_raid`, `pirate_raid`, `pirate_ground_raid`,
  `drowned_pirate_raid`, `egyptian_raid`, `amazon_raid`, `norsemen_raid`, `norsemen_ship_raid`
  (`core/colony/events/raid/*/`).
- Type by biome (`RaidManager.java` around 369-447): taiga or ocean with room for a ship gives Norse or drowned-pirate
  ships; biomes with desert pyramids give Egyptians; jungle gives Amazons; taiga gives Norsemen; otherwise barbarians.
  A random roll can ignore the biome (`IGNORE_BIOME_CHANCE = 2`, line 128).
- **An addon can trigger a themed raid from a chosen place:** `IRaiderManager#raiderEvent(RaidSettings)`
  (`api/colony/managers/interfaces/IRaiderManager.java:74`), where
  `RaidSettings(boolean forcedSpawn, String raidType, boolean allowShips, Integer raiderAmount, BlockPos location)`
  (lines 191-207). A non-null `location` is used as the spawn point (`RaidManager.java:291-295`); a non-null
  `raidType` forces the raider type. `setRaidNextNight(RaidSettings)` schedules one for the next night.
- Not checked: the CustomRaids addon (not in the pack). **Not verified.**
- Phase 5 additions (**verified**, used by `core/WarService`):
  - Block and door breaking: `ServerConfiguration.raidersbreakblocks` and `raidersbreakdoors`, both default true
    (`api/configuration/ServerConfiguration.java:80,83,180,184`); raiders read `raidersbreakblocks` when stuck
    (`api/entity/mobs/AbstractEntityMinecoloniesRaider.java:186`), doors are broken only with it and difficulty 2 or
    more (`core/entity/mobs/aitasks/EntityAIBreakDoor.java:90`). Read through
    `IMinecoloniesAPI.getInstance().getConfig().getServer()`.
  - `raiderEvent` returns `RaidSpawnResult` {SUCCESS, TOO_SMALL, CANNOT_RAID, NO_SPAWN_POINT, ERROR}
    (`IRaiderManager.java:18-25`). With `forcedSpawn` false it refuses unless `canRaid()`: not Peaceful,
    `enableColonyRaids`, `canHaveRaiderEvents()` and an important colony player (`RaidManager.java:798-804`). With
    `raiderAmount` null the size comes from the colony's raid level and a too-small colony gives TOO_SMALL (268-281).
    With `allowShips` false no ship is placed; an explicit ground type gives that horde, and `pirate_raid` becomes
    `PirateGroundRaidEvent` (369-447). A started raid is recorded in the raid history and resets
    `nightsSinceLastRaid` (325-326).
  - `isRaided()` (`IRaiderManager.java:103`) is true while a raid event is preparing or progressing
    (`RaidManager.java:724-738`, `IColonyRaidEvent.java:50-53`); a new horde event starts as STARTING, so a raid is not
    "raided" until MineColonies starts it.
  - `calculateSpawnLocation()` (`RaidManager.java:487`) picks a random direction each call and changes nothing.
  - A raider's colony: `AbstractEntityMinecoloniesRaider#getColony()` (line 391). A citizen's colony id:
    `AbstractEntityCitizen#getCitizenColonyHandler().getColonyId()`.
- Phase 5 part 2 additions (**verified** at the pinned tag, used by `core/WarService`, design 20.3):
  - Guards attack a player whose rank in their colony is hostile: `AbstractEntityAIGuard.java:834`
    (`colony.getPermissions().getRank(player).isHostile() || colony.isValidAttackingPlayer(player)`).
  - A player with a hostile rank may hit that colony's guards: `ColonyPermissionEventHandler.java:685`. The default
    Hostile rank's permissions are `HURT_CITIZEN`, `HURT_VISITOR` and `MAP_BORDER`, with no `PLACE_BLOCKS` or
    `BREAK_BLOCKS` (`core/colony/permissions/Permissions.java` `loadRanks`, 208-213). Breaking a Town
    Hall block as a hostile player is only possible with MineColonies' `pvp_mode` (`BlockHutTownHall.java:82`); Colony
    Nations never changes that.
  - Ranks through the API: `IPermissions#getRankHostile()`, `getRankNeutral()`, `getRank(UUID)`,
    `addPlayer(UUID, String, Rank)`, `removePlayer(UUID)` (`api/colony/permissions/IPermissions.java:63,69,153,88,175`);
    `Rank#isHostile()` (`Rank.java:93`).
  - A guard citizen: `ICitizenData#getJob()` (`api/colony/ICitizenData.java:67`) and `IJob#isGuard()`
    (`api/colony/jobs/IJob.java:290`, false by default, true in `core/colony/jobs/AbstractJobGuard.java:53`).
  - Town Hall position: `getServerBuildingManager().hasTownHall()` / `getTownHall().getPosition()` (as in
    `core/TownKeeper`); colony dimension `IColony#getDimension()` (`IColony.java:290`).

## 4. Happiness

**Verified** (already used by Colony Nations' events).

- Per citizen: `api/entity/citizen/citizenhandlers/ICitizenHappinessHandler.java`: `addModifier` (22),
  `resetModifier` (29), `getModifier` (37), `getHappiness(colony, citizen)` (52), `getModifiers()` (75).
- Colony: `IColony#getOverallHappiness()` (`api/colony/IColony.java:205`).
- Modifier classes: `api/entity/citizen/happiness/` (`StaticHappinessModifier`, `TimeBasedHappinessModifier`,
  `ExpirationBasedHappinessModifier`). Known limit from Colony Nations: modifier ids MineColonies does not know are
  dropped when a citizen loads, so an addon has to re-apply its modifiers (Colony Nations does so every minute).

## 5. Portraits in BlockUI

**Verified** in source, not yet used.

- BlockUI has an entity pane: `com.ldtteam.blockui.controls.EntityIcon` (BlockUI repository,
  `src/main/java/com/ldtteam/blockui/controls/EntityIcon.java`; XML tag `<entityicon>`). MineColonies uses it on the
  Town Hall's citizen page: `core/client/gui/townhall/WindowCitizenPage.java:148-150` (`setEntity(entity)`) and
  `src/main/resources/assets/minecolonies/gui/townhall/layoutcitizens.xml:23`.
- So a leader portrait of a **loaded citizen entity** is supported. For a foreign AI leader, who has no entity on the
  client, there is no ready pane: that needs either a client-side dummy citizen entity or layered sprites. This is
  Phase 3 work (portraits) and stays an open design point there; Phase 1 shows no portraits.

## 6. Style packs

**Verified** (details in [../00-ground-truth.md](../00-ground-truth.md) section 5).

- A colony's pack: `IColony#getStructurePack()` / `setStructurePack(String)` (`api/colony/IColony.java:209-211`).
  Installed packs come from Structurize's `StructurePacks`. The government data never assumes a pack exists: a
  government lists pack names it suits (`stylePacks`, `forcedStylePacks`), and a missing pack just never matches.

## 7. Climate data

**Verified.**

- Climate is classified from biome tags of the settlement's centre biome. The nine climates and their tags are data
  (`data/colonynations/colonynations/climates/*.json`); the first climate in priority order with a matching tag wins,
  Temperate is the fallback.
- All 22 tag ids used are NeoForge common biome tags defined in `net.neoforged.neoforge.common.Tags.Biomes`
  (NeoForge repository, `src/main/java/net/neoforged/neoforge/common/Tags.java`): `c:is_cave`, `c:is_underground`,
  `c:is_icy`, `c:is_snowy_plains`, `c:is_aquatic_icy`, `c:is_desert`, `c:is_badlands`, `c:is_savanna`,
  `c:is_jungle`, `c:is_swamp`, `c:is_tree/jungle`, `c:is_mountain`, `c:is_windswept`, `c:is_plateau`, `c:is_hill`,
  `c:is_beach`, `c:is_ocean`, `c:is_stony_shores`, `c:is_mushroom`, `c:is_taiga`, `c:is_snowy`,
  `c:is_cold/overworld`. Each was checked against a copy of that file. I could not confirm which NeoForge commit the
  copy came from, so a renamed tag is possible in a later NeoForge; a tag that does not exist never matches and the
  settlement falls through to the next climate.
- Modded biomes are covered only as far as their mods tag them. An untagged biome is Temperate.

## 8. War 'N Taxes and Fyrd 'N Fealty

**Not verified in source: neither has public source code that I could find.**

- War 'N Taxes: no public source found; listed on CurseForge
  (<https://www.curseforge.com/minecraft/mc-mods/minecolonies-war-n-taxes>). Colony Nations' earlier check found
  only 1.20.x Forge listings on Modrinth. Since Phase 4: CurseForge project 1129258 has a NeoForge 1.21.1 file
  (file 8532793, `WarNTaxes-NeoForge-5.0.3.jar`, per its file page), and CI reads that jar's `[[mods]]` id,
  `minecolonytax` (run 47659708905), which `war/WarAddons` uses. Its hooks are still not verified; Colony Nations only
  leaves player-vs-player war to it.
- Fyrd 'N Fealty: a rework of War 'N Taxes (factions, taxes, wars, raids, spies, vassalage) per its listing
  (<https://www.modpackindex.com/mod/247260/minecolonies-fyrd-n-fealty>). The listing names no Minecraft version,
  loader, licence or source link, so I cannot confirm its hooks or that it runs on 1.21.1.
- Neither is in the pack (`pack/manifest.json`). Phase 1 does nothing they could conflict with: it adds no taxes, no
  war and no permission changes. Fallback for later phases: detect both by mod id at startup and, when present,
  switch off this module's player-versus-player war and taxation (spec default). The mod ids are **not verified** and
  must be read from the jars before that code is written (risk R-G6).

## 9. A custom status flag on a citizen

**Verified: there is no addon data slot.**

- `api/colony/ICitizenData.java` and `ICivilianData.java` expose fixed fields only (name, job, home, skills,
  happiness, a custom **texture** id at `ICitizenData.java:384-402`). There is no generic tag or capability for
  addon data, and the citizen entity is rebuilt from citizen data, so entity NBT is not a safe place either.
- Therefore captive or protected status (Phase 7) will live in this mod's own save data, keyed by colony id and
  citizen id, and be dropped when the citizen no longer exists. Nothing of it is written in Phase 1.

## 10. Child or adult

**Verified.**

- `ICitizen#isChild()` (`api/colony/ICitizen.java:43`); setter `ICitizenData#setIsChild` (`ICitizenData.java:182`).
- Phase 1 already uses it: a child cannot be appointed to a council seat (`core/GovernmentService#appoint`), and
  children are not offered on the appointment page.
