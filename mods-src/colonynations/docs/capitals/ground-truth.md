# Capitals (spec 08): Phase 0 Ground Truth

Answers to spec 08's Phase 0 questions 1 to 6 and to the extra checks the Phase 0 plan asked for (refusing a hut outside
the capital, a higher population cap, addon removal, per-type limits), read in source on 2026-12-07. Anything not read in
source is labelled `UNVERIFIED`, with the fallback the design uses. Where a Phase 0 decision (D-C1..D-C20, in
[risks-and-questions.md](risks-and-questions.md)) binds a recommendation, the decision is named.

Pinned versions: Minecraft 1.21.1, NeoForge 21.1.x, MineColonies **1.1.1420** (tag `v1.21.1-1.1.1420`, commit `eb1f788`),
Structurize **1.0.840** (tag `v1.21.1-1.0.840`, commit `4748f22`), Domum Ornamentum tag `v1.21.1-1.0.231` (commit
`af1106a`). Whether that Domum Ornamentum tag is exactly CurseForge file 7789217 (the file the pack installs and
`gradle.properties` pins) is `UNVERIFIED`. BlockUI was not needed.

Path conventions:
- MineColonies paths start with `api/`, `apiimp/` or `core/` and are relative to `src/main/java/com/minecolonies/`.
  "Core class" marks a MineColonies class outside its `api` package; Colony Nations already uses several, listed in
  [../00-ground-truth.md](../00-ground-truth.md) section 7.
- Structurize paths start with `structurize:` and are relative to `src/main/java/com/ldtteam/structurize/`.
  Domum Ornamentum paths start with `DO:` and are relative to that repository's `src/`.
- Colony Nations paths start with `CN:`, relative to `mods-src/colonynations/src/main/java/com/aexm/colonynations/`.
  `DATA:` = `mods-src/colonynations/src/main/resources/data/colonynations/colonynations/`, `TG:` =
  `mods-src/colonynations/tools/textgen/`, `TOOLS:` = `mods-src/colonynations/tools/`. Colony Nations line numbers are at
  commit `0993bcc` unless marked `main` (`77e67d2` while the survey ran; PRs #61 and #62 merged meanwhile, see
  "Corrections to the draft plan").

## Summary

| # | Question | Answer | Mixin? |
|---|---|---|---|
| 1 | Huts + jobs from an addon (spec Q1) | Fully supported: own `BuildingEntry` + `JobEntry` in MineColonies' registries, `WorkerBuildingModule` per job, an AI extending the core `AbstractEntityAIInteract`. "Employed" means `getJob() != null`; a job with no AI logs an error each time, so give every job a minimal AI (D-C15). | No |
| 2 | Blueprints per style pack (spec Q1) | The building stores its own pack + path; upgrades use that pack, not the colony's style. One mod jar can ship many packs. Packs are keyed by `name`; a same-name pack replaces the other, so a pack cannot add files to another — the addon ships its own packs (D-C15). | No |
| 3 | Blueprint format (spec Q2) | Gzip NBT, `version`=1; `palette`, `blocks`, `tile_entities`, `entities`, `required_mods` mandatory; `mcversion` effectively mandatory; one file per level (`name1`..`name5`); MineColonies reads a short list of tag strings (table in section 3). | No |
| 4 | Substitution / palette swap (spec Q3) | Structurize has four placeholder blocks, none a material swap; no palette swap anywhere. Palette Swap (the mod) is NOT in the pack. DO materials live in each block entity's `textureData`; the generator can write them, nothing re-materials a building. Bake materials per style offline (D-C17). | No |
| 5 | Hut validity and function (spec Q4) | No scan on completion and no light or path check. Blocks register one by one as the builder or a paste places them (racks, beds, furnaces). Living huts must carry the `BED` module. Workers are hired only at level >= 1 and built. | No |
| 6 | Refusing a hut outside the capital (spec Q5) | Yes, cleanly: override `AbstractBlockHut#canPlaceAt(BlockPos, Player)` on the addon's own hut block (MineColonies' own Town Hall/Tavern mechanism); client lock via `getRequirements`/`areRequirementsMet`; `requestUpgrade` for upgrades. Gaps (creative paths, nested huts) get a post-placement undo safety net (D-C15; precedent on `main` from Outposts 1b). | No |
| 7 | Higher population cap for one colony | No per-colony number exists. Beds via a `LivingBuildingModule` on capital huts (counted by `calculateMaxCitizens`), plus the research cap; a capital-only research (datapack) can require the Palace (D-C16). The global config `maxcitizenpercolony` (default 250) still caps every colony. | No |
| 8 | Removing the addon | Unknown building type is logged and skipped; the colony loads; unknown jobs leave citizens jobless. The addon's hut blocks, block entities and the hut's own inventory disappear (vanilla behaviour, `UNVERIFIED` here); racks keep items. | No |
| 9 | Per-colony hut limits | No generic limit or config. Town Hall and Tavern limits are each a `canPlaceAt` override; the same pattern gives "only in the capital" and "at most 3 core buildings". | No |
| 10 | AI capitals "at world generation" (spec Q6) | There is NO world-generation step: sites are founded lazily as players explore, so the invariant must hold at join time, when the capital may already be a real colony. Today ~27% of joiners out-tier their capital. Smallest fix: cap a joiner's tier, population and building count at the capital's inside `Founding.found` (D-C9); no new RNG draw, map unchanged. | No |

## 1. Registering huts and jobs (spec question 1)

**Verdict:** supported addon path; everything needed is public, part of it in core classes Colony Nations already uses.
Evidence new beyond `../government/ground-truth.md` section 2 and `../../../colonyfreight/docs/00-ground-truth.md` 7, 11:

- Registries: `apiimp/CommonMinecoloniesAPIImpl.java:56` `BUILDINGS = key("buildings")`, `:58` `JOBS = key("jobs")`, both
  created synced at `:230` and `:232`; filled via `DeferredRegister.create(...)` (`apiimp/initializer/ModJobsInitializer.java:19`,
  `apiimp/initializer/ModBuildingsInitializer.java:21`). Colony Nations already registers jobs so (`CN: council/CouncilJobs.java`).
- `JobEntry.Builder` (`api/colony/jobs/registry/JobEntry.java:32-88`): `setJobProducer` `:44`, `setJobViewProducer` `:56`,
  `setRegistryName` `:68`, `createJobEntry()` `:80` (all three required); translation key `"com." + ns + ".job." + path`
  (`:128`); stock example the researcher (`ModJobsInitializer.java:226-230`).
- `BuildingEntry.Builder` (`api/colony/buildings/registry/BuildingEntry.java`): `setBuildingBlock` `:55`, `setBuildingProducer`
  `:67`, `setBuildingViewProducer` `:79`, `setRegistryName` `:91`, `addBuildingModuleProducer` `:117`, `createBuildingEntry()`
  `:103-111`; `produceBuilding` (`:136-148`) instantiates one module per producer for every new building.
- A building class with no code of its own: core `core/colony/buildings/DefaultBuildingInstance.java:28`; the Residence is
  registered exactly so (`ModBuildingsInitializer.java:246-254`, modules `HOME`, `LIVING`, `BED`). Subclass
  `AbstractBuilding` only to override behaviour (e.g. `requestUpgrade`, section 6).
- Module producers: `BuildingEntry.ModuleProducer(String key, ...)` (`BuildingEntry.java:206-219`); a duplicate key anywhere
  in the game throws; producer instances may be shared between buildings (`ModBuildingsInitializer.java:30-39`). Stock worker
  producer to copy: the researcher's (`core/colony/buildings/modules/BuildingModules.java:417-420`).
- `WorkerBuildingModule` (core) constructors (`core/colony/buildings/modules/WorkerBuildingModule.java:68-80`):
  `(JobEntry, Skill primary, Skill secondary, boolean canWorkDuringRain, Function<IBuilding,Integer> sizeLimit)`; `:82-97`
  adds a `ResourceLocation researchRequirement` (auto-hire only while that research effect is > 0, `:168`). Workers who
  also live at work: `WorkAtHomeBuildingModule` (`core/colony/buildings/modules/WorkAtHomeBuildingModule.java:23-34`).
- Job class: `IJob<AI>` (`api/colony/jobs/IJob.java:26`; `generateAI()` `:70`, `getModel()` `:40`); base class core
  `core/colony/jobs/AbstractJob.java:53`. `AbstractJob#createAI` (`:270-290`): a null `generateAI()` logs "Failed to create
  AI for citizen!" with a stack trace and the entity gets no work AI; it runs on every job change / entity load
  (`core/entity/citizen/citizenhandlers/CitizenJobHandler.java:105`).
- AI class: extend core `AbstractEntityAIInteract<J, B>` (as `CN: council/EntityAICouncillor.java` does); a work building
  not of `getExpectedBuildingClass()` nulls the job (`core/entity/ai/workers/AbstractEntityAIBasic.java:189-194`);
  `walkToTaggedWorkPos()` walks to a random `work` tag of the building, else to the hut (`:772-791`).
- Views (client, core, already used by Colony Nations): `core/colony/buildings/views/EmptyView`,
  `core/colony/buildings/moduleviews/WorkerBuildingModuleView`, `core/colony/jobs/views/DefaultJobView`.
- Hiring: `WorkerBuildingModule#onColonyTick` (`:165-176`) needs `BuildingUtils.canAutoHire` (`core/util/BuildingUtils.java:102-109`)
  = `canAssignCitizens()` (default `getBuildingLevel() > 0 && isBuilt()`, `api/colony/buildings/IBuilding.java:466-469`)
  + hiring mode + allowed-job tags; a hut anchor tag `job=<path or id>` restricts auto-hire (`BuildingUtils.java:72-87`).
- "Employed" is only `citizen.getJob() != null`: unemployment demands test `getJob() == null`
  (`apiimp/initializer/InteractionValidatorInitializer.java:270-274`); the unemployment happiness function looks at
  `getWorkBuilding()` (`apiimp/initializer/ModHappinessFactorTypeInitializer.java:48`). So an AI-less job (as MineColonies'
  own `core/colony/jobs/JobPlaceholder.java:28-32`) counts as employed but logs an error at every `createAI`. "Idle at job"
  unhappiness is `JobStatus.STUCK` (`core/colony/CitizenData.java:1743-1746`, set by `AbstractEntityAIBasic:969`), not a
  missing AI. D-C15: give each capital/core job a minimal AI like `EntityAICouncillor` (walk to hut or `work` tag, act, XP).

**`UNVERIFIED`:** behaviour of a citizen entity with no work AI beyond the log line. Fallback: never ship a null AI.

## 2. Blueprints per style pack (spec question 1, packs)

**Verdict:** a building remembers its own pack and path; the colony's style only preselects the build tool's pack and fills
in a missing pack. An addon can ship one pack per style in its jar; its huts upgrade from whichever pack they were placed
from, in any colony (D-C15).

- Stored on the building: `core/colony/buildings/AbstractSchematicProvider.java:63, 68`, saved as `pack`/`path` (`:163-164`),
  read back (`:212-239`); accessors `api/colony/buildings/ISchematicProvider.java:67-88`: `getStructurePack()` (`:427-438`,
  a child returns its parent's pack), `setStructurePack` (`:443-448`), `getBlueprintPath`/`setBlueprintPath` (`:144-155`).
  The hut block entity stores the same (`core/tileentities/TileEntityColonyBuilding.java:389-390, 443-444`).
- Set at placement from the build tool's pack and path: `core/placementhandlers/main/SurvivalHandler.java:241-242`; creative
  paste `api/blocks/AbstractBlockHut.java:282-283`. The colony's pack is used only when the hut block entity has none
  (`core/colony/managers/RegisteredStructureManager.java:579-588`).
- Upgrade path (`core/colony/workorders/WorkOrderBuilding.java:48-77`): pack = `building.getStructurePack()`, path = the
  building's path with its **last character** replaced by the target level. Colony style is not read. Colony style is a
  plain field (`core/colony/Colony.java:1503-1518`); changing it does not touch existing buildings; subscribing to a colony
  view inside it sets the build tool's selected pack to the colony style (`core/colony/ColonyView.java:733-741`).
- Build tool listing: Structurize shows only the selected pack's blueprints
  (`structurize:client/gui/WindowExtendedBuildTool.java:210-237`; style button `:192`); MineColonies' building browser
  lists every pack holding a hut (`core/client/gui/WindowBuildingBrowser.java:334-349`).
- **Pack lacks the hut:** simply absent from that pack's list. **Pack lacks the next level:** the building window loads the
  next level from the building's own pack and, if null, hides Build/Repair and shows Pick up
  (`core/client/gui/WindowBuildBuilding.java:310-325`; its style list holds only the building's or parent's pack `:260-285`).
  **Work order with a missing file:** `requestWorkOrder` still queues it (`core/colony/buildings/AbstractBuilding.java:441-513`);
  the builder's `loadStructure` gets null, logs "Couldn't find structure with name: ..." and removes the order
  (`core/entity/ai/workers/AbstractEntityAIStructure.java:749-760` -> `AbstractEntityAIStructureWithWorkOrder.java:540-544`).
- Survival placement refuses client-only packs and scans (`SurvivalHandler.java:137-142`, `BUILDING_MISSING`).
- Several packs in one jar: `structurize:storage/ServerStructurePackLoader.java:63-90` lists `findResource("blueprints", modId)`
  of every mod and calls `discoverPackAtPath` on **each sub-folder**: `blueprints/colonynations/<folder>/pack.json` = one
  pack per folder.
- Keyed by name (`structurize:storage/StructurePacks.java:681-686`): a second pack with the same `name` **replaces** the
  first, no merge. Jar packs load first, then the game folder `blueprints/`, then client caches
  (`ServerStructurePackLoader.java:80-131`), so a game-folder pack wins a clash. Lookup is by name only
  (`StructurePacks.java:114-122`, `hasPack` `:741-744`); `pack-format` must be 1 and every mod in `mods` loaded (`:668-678`).
  Consequence: an addon **cannot** add its huts to "Medieval Oak" — a folder named like it would hide all of MineColonies'
  Medieval Oak blueprints. Ship own packs with own names, e.g. "CN Capitals - Caledonia" (D-C15).
- Nested huts: a hut placed as part of another building's blueprint becomes that building's child and takes the parent's
  pack (`core/colony/buildings/AbstractBuildingContainer.java:154-168`, `setStructurePack(getStructurePack())`, `setParent`).

**`UNVERIFIED`:** in-game listing and placing of a jar pack generated offline (still open from Colony Freight, docs/05).
Fallback: a GameTest loading every generated blueprint through `StructurePacks.getBlueprint` and checking non-null, plus one
manual placement on a copy of TEST.

## 3. Blueprint format (spec question 2)

**Verdict:** gzip-compressed NBT (`NbtIo.readCompressed`, `structurize:storage/StructurePacks.java:430`); one file per
level; the hut's block entity data drives level, bounds and tags.

**Root keys** (`structurize:blueprints/v1/BlueprintUtil.java` writer `:206-283`, reader `:537-614`): `version` byte, must
be 1 or the reader returns null (`:540-541, 613`); `size_x`, `size_y`, `size_z` shorts (`:543`); `palette` = list of
block-state compounds (`Name`, `Properties`) (`:563-564`); `blocks` = int array, two 16-bit palette indexes per int (high
half first), order y, z, x (`:567`; packing `:643-681`, unpacking `:687-713`); `tile_entities` = list of compounds, each
**must** carry shorts `x`,`y`,`z` (blueprint-local; filed by `te.getShort(...)`, `structurize:blueprints/v1/Blueprint.java:170-177`)
plus `id`; `entities` = list (may be empty); `required_mods` = list of strings (missing mods only warn, `:548-558`).
Mandatory in practice: `required_mods`, `palette`, `tile_entities`, `entities` are cast and `.size()` is called with no
null check (`:548-549, 563, 570, 573`), so a missing list throws and the load fails. `mcversion` int is optional, but
absent the data version defaults to 1.12.2 and the 1.12 data fixers plus `fixCross1343` run on everything
(`:43, 560, 575-578`): write it (Colony Freight writes 3955 for 1.21.1). `name` string and `architects` list are optional
(`:585-598`). `optional_data.structurize.primary_offset` (`:600-610`) is optional; without it the anchor is the single
block that is an `IAnchorBlock` or carries `blueprintDataProvider`, else the bottom centre
(`structurize:blueprints/v1/Blueprint.java:601-612`); a multi-hut blueprint must write it.

**Levels**
- One file per level, `<name><level>.blueprint`, level = **last character** before `.blueprint`
  (`WorkOrderBuilding.java:65-66`; `SurvivalHandler.java:205-207`; `api/util/Utils.java:210-226` regex `[0-9]$`).
- The hut's level after construction comes from `blueprintDataProvider.schematicName`: last character parsed in
  `AbstractSchematicProvider#upgradeBuildingLevelToSchematicData` (`:501-540`; only if `level <= getMaxBuildingLevel()`),
  run when a finished work order rewrites every `blueprintDataProvider` block entity
  (`core/colony/workorders/AbstractWorkOrder.java:799-842` -> `api/tileentities/AbstractTileEntityColonyBuilding.java:274-290`
  -> `AbstractSchematicProvider.java:546-549`). If `schematicName` is empty the builder sets the level itself
  (`AbstractEntityAIStructureWithWorkOrder.java:441-449`).
- The build tool groups levels with `AbstractBlockHut#getLevel`, which keeps **all digits** of `schematicName`
  (`api/blocks/AbstractBlockHut.java:191-208`, `replaceAll("[^0-9]", "")`): names must contain no digit except the trailing
  level (no `palace_v2_3`), at most 9 levels (D-C15).

**Hut block entity in the blueprint:** keys `id`, `x/y/z`, `type` (building registry id, `NbtTagConstants.TAG_BUILDING_TYPE
= "type"`, `api/util/constant/NbtTagConstants.java:145`, read `TileEntityColonyBuilding.java:427-429`), `pack`, `path`,
optional `rotMir` (`:170`), and `blueprintDataProvider` (`structurize:blockentities/interfaces/IBlueprintDataProviderBE.java:19-28, 83-124`):
`schematicName`, `corner1`, `corner2` (relative to the hut), `posTagMap` (list of `{tagPos, tagNameList:[{tagName}]}`,
positions relative to the hut), `pack`, `path` — matches what Colony Freight's generator writes
(`mods-src/colonyfreight/tools/blueprints/gen_blueprints.py:219-235`).

Tag strings MineColonies reads (constants `api/util/constant/SchematicTagConstants.java:11-32`):

| Tag | Where it is read | Effect |
|---|---|---|
| `invisible` (at the anchor) | `api/blocks/AbstractBlockHut.java:125-129`; `core/placementhandlers/HutPlacementHandler.java:76`; `structurize:blueprints/v1/BlueprintTagUtils.java:53-63` | hidden from non-creative build tool; nested hut keeps its own path |
| `groundlevel` | `structurize:blueprints/v1/BlueprintTagUtils.java:103, 124`; `core/colony/buildings/workerbuildings/BuildingStable.java:286` | ground offset for placement |
| `work` | `core/entity/ai/workers/AbstractEntityAIBasic.java:779`; `BuildingArchery.java:114` | worker work spots |
| `sit`, `sit_in`, `sit_out`, `stand_in`, `stand_out` | `core/entity/ai/workers/crafting/AbstractEntityAICrafting.java:195-242`; `core/entity/ai/minimal/EntityAICitizenWander.java:181-186`; `BuildingCook.java:88-123`; `BuildingSchool.java:128` | idle/sit/stand spots |
| `building_sign` | `core/tileentities/TileEntityColonyBuilding.java:474` | building name sign |
| `hframe`, `vframe` | `core/entity/ai/workers/AbstractEntityAIStructure.java:545-560` | builder scaffold frames |
| `job=<id>` (anchor) | `core/util/BuildingUtils.java:72-87` | restricts auto-hire |
| `deactivated` (anchor) | `core/network/messages/server/CreateColonyMessage.java:120` (`api/util/constant/BuildingConstants.java:83`) | town hall reactivation |
| `knight`, `archer`, `gate`, `patrol_point`, `stall`, `portal`, `cobble`, `ladder`, plantation tags | gate house, stable, nether worker, miner, plantation code | specific huts only |

Tags are free strings; `TagManager.registerGlobalTagOption` only fills the scan tool's tag menu (`core/MineColonies.java:163-181`);
a building reads any tag with `getLocationsFromTag(String)` (`api/colony/buildings/IBuilding.java:527`;
`core/colony/buildings/AbstractBuildingContainer.java:194-201`), so capital jobs can use their own tags (e.g. `colonynations:throne`).

**`UNVERIFIED`:** whether `name`'s value matters anywhere (the file name is what is used,
`structurize:storage/StructurePacks.java:434`). Fallback: write `<name><level>.blueprint` as Colony Freight does.

## 4. Substitution blocks and material swaps (spec question 3)

**Verdict:** Structurize has four placeholder blocks and no palette/material swap; MineColonies adds none. The Palette Swap
mod is **not in the pack** (per [../outposts/ground-truth.md](../outposts/ground-truth.md) section 4: no entry in
`pack/manifest.json` at commit `6b918ad`; adding it is Scott's decision and its data format is `UNVERIFIED`). Material
variety must be baked into each blueprint by the offline generator (one file set per style, or DO materials per pack; D-C17).

Blocks registered `structurize:blocks/ModBlocks.java:52-55`; handlers in
`structurize:placement/handlers/placement/PlacementHandlers.java`; "fancy" = builder or "Pretty" paste, and MineColonies'
builder is always fancy (`core/entity/ai/workers/util/BuildingStructureHandler.java:325-329`):
- `blocksubstitution` (`SubstitutionPlacementHandler`, `:1236-1285`): fancy placement places **nothing** and keeps whatever
  is in the world; costs nothing. Complete paste places the placeholder itself.
- `blocksolidsubstitution` (`SolidSubstitutionPlacementHandler`, `:1179-1234`): fancy placement places
  `placementContext.getSolidBlockForPos(...)`; accepts any good floor block already there. Builder: the builder AI's
  `getSolidSubstitution` (`BuildingStructureHandler.java:314-317` -> `core/entity/ai/workers/AbstractEntityAIStructure.java:1154`);
  creative paste: `BlockUtils.getSubstitutionBlockAtWorld` (`structurize:placement/structure/CreativeStructureHandler.java:136-139`).
  MineColonies' own `core/placementhandlers/SolidPlaceholderPlacementHandler.java` (replacement default dirt) is **not**
  registered (`core/placementhandlers/PlacementHandlerInitializer.java:20-41`).
- `blockfluidsubstitution` (`FluidSubstitutionPlacementHandler`, `:196-286`): fancy placement places the dimension's fluid
  (water, or lava in lava dimensions) or waterlogs; keeps existing sources, waterlogged or solid blocks.
- `blocktagsubstitution` (`structurize:placement/handlers/placement/BlockTagSubstitutionPlacementHandler.java:38-93`):
  carries **one** stored replacement state + block entity (`BlockEntityTagSubstitution#getReplacement()`); a fixed
  stand-in, not a lookup.
- World-side "replace": `structurize:network/messages/ReplaceBlockMessage.java:68-76` (creative only) queues
  `structurize:operations/ReplaceBlockOperation.java`, replacing blocks in the world, not in a blueprint. No other replace:
  no `PlacementHandlers` entry in MineColonies swaps materials (`PlacementHandlerInitializer.java:22-40`); handlers are
  global per block (`../outposts/ground-truth.md` 4). Runtime blueprint editing is possible in code (full constructor with
  a palette list, `structurize:blueprints/v1/Blueprint.java:152-180`; `getPalette()` returns a copy, `:239-242`) and a
  blueprint can be stored in a pack, but the offline generator makes this unnecessary (D-C17).
- Domum Ornamentum: each DO block's look is its block entity's `textureData`, a map component id -> block
  (`DO: api/java/com/ldtteam/domumornamentum/client/model/data/MaterialTextureData.java:26-32`; key `"textureData"`,
  `DO: api/java/com/ldtteam/domumornamentum/util/Constants.java:19`; saved/loaded in
  `DO: main/java/com/ldtteam/domumornamentum/entity/block/MateriallyTexturedBlockEntity.java:66-85`). API setter
  `IMateriallyTexturedBlockEntity#updateTextureDataWith` (`DO: api/java/.../entity/block/IMateriallyTexturedBlockEntity.java:16`).
  No bulk "re-material" feature exists (no such code found). The generator can write DO blocks with chosen materials in
  `tile_entities` (`textureData: {"<component id>": "<block id>"}`), giving per-style variety from one shape.

**`UNVERIFIED`:** DO component ids per DO block type, and how the builder requests a DO item with matching texture data.
Fallback: copy `textureData` from a real MineColonies blueprint that uses the same DO block, and test one build.

## 5. Hut validity and function (spec question 4)

**Verdict:** MineColonies checks permissions, claims, height, builder level and research at request time; it never scans a
finished building and never checks light or paths. Containers, beds and furnaces register one block at a time as the
builder (or a paste) places them.

- Placement (survival build tool, `core/placementhandlers/main/SurvivalHandler.java`): `MANAGE_HUTS` in the colony
  (`:100-107`); whole blueprint footprint in chunks owned by the colony (`:124-129, 295-324`); server pack, not a scan
  (`:137-142`); `EventHandler.onBlockHutPlaced` (`:145`, section 6); hut item in inventory unless creative (`:147-152`);
  item not bound to another colony (`:155-162`); then the hut is set at level 0 with construction tape (`:164-255`).
  Other dimensions: `allowOtherDimColonies` (`core/event/EventHandler.java:598-602`).
- Build/upgrade request (`core/colony/buildings/AbstractBuilding.java`): research gate (`:791-806`), parent level for
  children (`:808-818`), max level, one open order per building (`:443-449`), a builder of level >= target (or a level-5
  builder) unless `canBeBuiltByBuilder` (`:458-464`; `WorkOrderBuilding.java:172-179`), a manned builder within 100 blocks
  unless one is chosen (`:466-471`; `WorkOrderBuilding.java:31, 183-191`), height limits (`:473-484`), footprint inside the
  claim (`../outposts/ground-truth.md` 4).
- Block registration: the builder's `BuildingStructureHandler#triggerSuccess`
  (`core/entity/ai/workers/util/BuildingStructureHandler.java:192-199`) calls `building.registerBlockPosition(state, pos, world)`
  per placed block; creative/AI paste `api/util/CreativeBuildingStructureHandler.java:123-126`. Blocks that already match
  are skipped by Structurize (`structurize:placement/StructurePlacer.java:276-279`) but were registered on the earlier
  build. `AbstractBuildingContainer#registerBlockPosition` (`core/colony/buildings/AbstractBuildingContainer.java:147-179`):
  racks -> container list (+ rack points at the building); hut blocks -> child building. `AbstractBuilding#registerBlockPosition`
  (`:1422-1426`) passes the block to every `IModuleWithExternalBlocks`: beds -> `BedHandlingModule`
  (`core/colony/buildings/modules/BedHandlingModule.java:59-71`), furnaces -> `FurnaceUserModule`
  (`core/colony/buildings/modules/FurnaceUserModule.java:127-133`). No other caller of `addContainerPosition` (grep):
  a rack placed by hand later is **not** registered.
- Completion: `onUpgradeComplete` (`AbstractBuilding.java:945-980`) re-claims chunks, recalculates corners, sets `isBuilt`,
  calls module `onUpgradeComplete`, research auto-start, `calculateMaxCitizens` (via `RegisteredStructureManager.java:842-850`)
  and prestige. No scan. No light or path check: grep for `LightLayer`, `getRawBrightness`, `getMaxLocalRawBrightness` in
  `core/colony`, `core/entity/ai`, `api/colony` finds nothing.
- What a worker needs: hired only when the hut is level >= 1 and built (`IBuilding.java:466-469`), auto-hire on, job
  allowed (section 1); the AI must match the building class (`AbstractEntityAIBasic.java:189-194`); `work` tags optional
  (`:772-791`). Sleep: citizens sleep in their **home** building's `BED` module beds, matched by assignment index
  (`core/entity/ai/minimal/EntityAISleep.java:158-192`); `getModule(BED)` returns null if missing (`AbstractBuilding.java:198-201`),
  so any building with a `LivingBuildingModule` or `WorkAtHomeBuildingModule` must also add `BuildingModules.BED`
  (`core/colony/buildings/modules/BuildingModules.java:48`) or sleeping NPEs (D-C15). Homelessness only lowers happiness
  (`core/entity/citizen/citizenhandlers/CitizenHappinessHandler.java:62, 220-247`).

## 6. Refusing a hut outside the capital (spec question 5)

**Verdict:** owning the hut block gives a clean pre-placement hook: override `AbstractBlockHut#canPlaceAt(BlockPos, Player)`
(`api/blocks/AbstractBlockHut.java:382-385`, public, default true, documented "Check if the block can be placed at the
given position by the player"). It is MineColonies' own mechanism for the Town Hall and Tavern, and better for capital huts
than switching `PLACE_HUTS` (`../outposts/ground-truth.md` 2), which is per colony, not per hut type (D-C15).

Who calls it (`IRegisteredStructureManager#canPlaceAt`, `api/colony/managers/interfaces/IRegisteredStructureManager.java:206`;
`core/colony/managers/RegisteredStructureManager.java:830-839` forwards to the hut block):

| Path | Calls `canPlaceAt` before blocks change? | Where |
|---|---|---|
| Build tool, survival placement | Yes, after `PLACE_HUTS`; **skipped for creative players** (`player.isCreative() \|\|`) | `SurvivalHandler.java:145` -> `core/event/EventHandler.java:596-639` (`:638`); block set only at `SurvivalHandler.java:164-166` |
| Hut item right-click, survival | Yes (then MineColonies cancels and opens its "use the build tool" window anyway) | `EventHandler.java:521, 571-584, 529-545` |
| Hut item, creative + shift (vanilla placement) | **No** (creative returns true at `:638`), then vanilla `BlockItem` placement | `EventHandler.java:534`; `api/blocks/AbstractColonyBlock.java:235-240` `getStateForPlacement`, `:250-277` `setPlacedBy` |
| Build tool creative "Pretty" paste | Yes, unless config `blueprintbuildmode` | `api/blocks/AbstractBlockHut.java:216-233, 306-339` (`:337`) |
| Build tool creative "Complete" paste | Not called, but no building is registered (hut stays inert) | `AbstractBlockHut.java:226-229`; `HutPlacementHandler.java:101-104` |
| Reactivating a hut block | Yes | `core/network/messages/server/ReactivateBuildingMessage.java:84` (new vs `../outposts/ground-truth.md` 2) |
| Builder upgrade of an existing hut | No placement at all (`HutPlacementHandler.java:48-51`); refuse with an override of `AbstractBuilding#requestUpgrade(Player, BlockPos)` (`AbstractBuilding.java:791`, public, not final; only caller `core/network/messages/server/colony/building/BuildRequestMessage.java:85`) | |
| Hut nested in another blueprint (builder or AI paste) | No; `setPlacedBy` registers it directly | `HutPlacementHandler.java:101-104` |

- Other hooks on the hut block, all public and overridable: `setup(...)` (`AbstractBlockHut.java:216`),
  `onBlockPlacedByBuildTool(...)` (`:103-122`), `setPlacedBy` (`AbstractColonyBlock.java:250-277`, the single place every
  path registers the building). `setPlacedBy` runs **after** the block is set: refusing there leaves a hut block and, on
  the survival path, logs "BuildTool: building is null!" after the item is taken (`SurvivalHandler.java:214-224`); use it
  only as a safety net with the one-tick undo below. `getStateForPlacement` (`AbstractColonyBlock.java:235-240`) receives
  `BlockPlaceContext`: returning null refuses vanilla hand placement (vanilla `BlockItem` behaviour, `UNVERIFIED` here);
  covers creative+shift.
- MineColonies' own rules, same pattern: one Town Hall (`core/blocks/huts/BlockHutTownHall.java:221-233`, message
  `WARNING_DUPLICATE_TOWN_HALL`); one Tavern (`core/blocks/huts/BlockHutTavern.java:50-64`). Barracks Tower has no rule;
  `isVisible` returns false (`core/blocks/huts/BlockHutBarracksTower.java:24-28`), so it arrives only nested in a Barracks
  blueprint (child, `AbstractBuildingContainer.java:154-168`).
- Research-gated huts are **shown but locked**, not hidden. Client: `AbstractBlockHut#getRequirements` (`:132-162`) adds
  "needs research" when effect `<block ns>:effects/<block path>` exists in the tree and is 0
  (`core/colony/managers/ResearchManager.java:134-137`); `areRequirementsMet` (`:165-173`, creative always true);
  Structurize greys the button and hides Confirm (`structurize:client/gui/WindowExtendedBuildTool.java:56-70, 867-878, 1148-1150`).
  Server: no research check at placement; `requestUpgrade` refuses to build or upgrade (`AbstractBuilding.java:791-806`).
- Filtering the build tool per colony (client): override `getRequirements(ClientLevel, BlockPos, LocalPlayer)`
  (`@OnlyIn(CLIENT)`) and/or `areRequirementsMet`; `pos` is the build tool preview position (`WindowExtendedBuildTool.java:62-64`),
  so the hut can find the colony view there (`IColonyManager.getInstance().getClosestColonyView(level, pos)`, as
  `AbstractBlockHut.java:136` does) and show "Capital only"; call `super` to keep the hut-item and research lines. Hiding
  via `isVisible(CompoundTag beData)` (`AbstractBlockHut.java:125-129`; callers client-only, `WindowExtendedBuildTool.java:598`,
  `WindowBuildingBrowser.java:408-415`) receives no position, so a per-colony hide would need client state read inside it;
  the lock is the cleaner choice. Both are client conveniences; `canPlaceAt` on the server is authoritative.
- **Working precedent on `main`** (Outposts Phase 1b, `CN: core/OutpostColonies.java` + `CN: outpost/HutCap`): at the cap
  the addon switches MineColonies' `Action.PLACE_HUTS` off for every rank (`IPermissions.setPermission`), remembers which
  ranks it changed, and takes down a hut that still appears one tick later (`IBuilding#destroy()`, block removed, hut item
  refunded; undoing inside the event loses the item). Capital-only huts reuse the undo path as the safety net for the gaps
  above (D-C15); the permission switch is per colony, not per hut type, so it cannot refuse only capital huts elsewhere.

**`UNVERIFIED`**
- That Colony Nations already syncs "which colony is the capital" to the client (none found, section 11.3). Fallback: a
  small payload on login and on change.
- Whether NeoForge 21.1 still strips `@OnlyIn` members on a dedicated server (single player here). Fallback: keep client
  classes out of the hut block's signatures except the inherited `getRequirements`.

## 7. Higher population cap for one colony

**Verdict:** no per-colony number exists. `calculateMaxCitizens` counts only `LivingBuildingModule` capacity and
`WorkAtHomeBuildingModule` workers, then clamps to the research cap and the global config. Cleanest path (D-C16): capital
huts carry housing, plus a capital-only research; NOT a `CitizenManager` patch.

- `core/colony/managers/CitizenManager.java:418-453` `calculateMaxCitizens`: per building with level > 0: `BED` +
  `WorkAtHomeBuildingModule` adds its assigned citizens; else a `LivingBuildingModule` adds `getModuleMax()` (or assigned
  count when hiring is LOCKED). Nothing else adds. `LivingBuildingModule#getModuleMax` = building level
  (`core/colony/buildings/modules/LivingBuildingModule.java:103-107`); subclassable (the Tavern's
  `TavernLivingBuildingModule.java:15-18` returns 4); producer `BuildingModules.LIVING` (`BuildingModules.java:486-487`,
  key `"living"`). A capital hut can add a subclass with its own key (e.g. 2 x level).
- Clamp: `getMaxCitizens` = `min(max, research cap, config)` (`CitizenManager.java:498-502`); `maxCitizensFromResearch`
  (`:510-521`) = `max(25, effect "minecolonies:effects/citizencapaddition")`; config `maxcitizenpercolony` default 250,
  range 25..500 (`api/configuration/ServerConfiguration.java:134`; limits `api/util/constant/CitizenConstants.java:16-27`).
  The config is global and still caps the capital; above 250 needs Scott to raise it.
- Research levels: effect levels 25/50/100/150/500
  (`src/datagen/generated/minecolonies/data/minecolonies/researches/effects/citizencapaddition.json`); research
  `civilian/city` (Town Hall 5) gives level 5 = 500, so any colony reaches the config cap with stock research.
- Capital-only research (data only): a research JSON in the addon jar with requirement
  `{"type":"minecolonies:building","building":"colonynations:<palace>","level":N}` (format as
  `.../researches/civilian/outpost.json`; check `api/research/requirements/BuildingResearchRequirement.java:140-143`) and
  effect `citizencapaddition` gives a cap only a colony with a Palace can unlock.
- Direct injection not recommended: `IResearchEffectManager#applyEffect` (`api/research/IResearchEffectManager.java:24`)
  exists, but `getEffectStrength` only counts core `GlobalResearchEffect` instances (`core/research/ResearchEffectManager.java:20-29`)
  and effects are rebuilt from finished research on load (`core/research/LocalResearchTree.java:411-424`) and on undo
  (`:340-361`); not persisted. `setMaxCitizens` is overwritten at the next building change (`../outposts/ground-truth.md` 5).

## 8. Removing the addon from a saved world

**Verdict:** MineColonies survives: unknown building types are logged and skipped, unknown jobs leave citizens jobless. The
addon's hut blocks, their block entities and the items inside the huts are lost; racks keep their items.

- Buildings load in `core/colony/managers/RegisteredStructureManager.java:162-173` via
  `core/colony/buildings/registry/BuildingDataManager.java:31-77`: unknown type -> `Log.error("Unknown building type '%s'.")`
  with a stack trace, returns null, skipped; a building whose `deserializeNBT` throws is also dropped (`:43-52`). Only
  loaded buildings are written back, so the data is gone after the next save. Client views: same check
  (`BuildingDataManager.java:80-89`).
- Jobs: `core/colony/jobs/registry/JobDataManager.java:27-47` logs "Unknown job entry", returns null. Worker and home
  assignments live in the building's module data (`WorkerBuildingModule.java:121-137`): those citizens become jobless and,
  if housed there, homeless. Work orders for the missing building are removed on the next colony tick
  (`WorkOrderBuilding.java:200-203`; `core/colony/workorders/WorkManager.java:386-401`). Finished research no longer in the
  tree is thrown away on load (`LocalResearchTree.java:411-430`). If the hut block were still there (it will not be),
  `cleanUpBuildings` would destroy a mismatched building (`RegisteredStructureManager.java:336-374`).
- Items: the hut block entity is a rack (`TileEntityColonyBuilding` extends `TileEntityRack`) holding the hut's inventory;
  it is the addon's own block entity type, so it goes with the block. MineColonies racks in the footprint are MineColonies
  blocks and keep their contents.

**`UNVERIFIED`**
- Vanilla/NeoForge 1.21.1: unknown block ids in chunk palettes load as air; unknown block-entity ids are skipped with a
  log; unknown items become empty stacks. Not in the sources on disk. Fallback: test removal on a copy of TEST (back up
  `saves/` first) and document it in the uninstall notes.
- Claim records the removed building held in chunk data. Fallback: same test; claims also re-check on building changes.

## 9. Per-colony limits

**Verdict:** MineColonies has no generic per-type limit or config. Its two limits are per-block `canPlaceAt` overrides; the
same override gives "only in the capital" and "at most N core buildings" (core slots apply to capitals only, D-C1).

Town Hall `BlockHutTownHall.java:221-233`; Tavern `BlockHutTavern.java:50-64` (iterates
`getServerBuildingManager().getBuildings()`); the only two `canPlaceAt` overrides in `core/blocks`; translation keys exist
only for these two (`api/util/constant/TranslationConstants.java:606, 608`). Counting:
`IColony#getServerBuildingManager().getBuildings()` includes level-0 huts; compare `building.getBuildingType()` with the
addon's entries, skip children (`hasParent()`). Same gaps as section 6: creative survival-path placement and nested/pasted
huts skip `canPlaceAt`; Colony Nations' own AI pastes must respect the limit in their own code.

## 10. How AI capitals are founded (spec question 6)

**There is no world-generation step.** Sites are founded lazily, one region at a time, as players explore:
- `CN: worldgen/SiteWatcher.java:75-120` `planAroundPlayers`, every 40 ticks, walks regions around each player ring by
  ring, nearest first, at most `MAX_NEW_PER_SCAN = 4` per scan (`:44`); `consider` (`:122-151`) rejects a region with no
  site or a site within `minColonyDistance` of a MineColonies colony; in `UNEXPLORED_ONLY` mode it first polls inhabited
  time asynchronously (`:153-210`). `found` (`:213-227`) reads biome tags and height from the generator, calls
  `Founding.found(...)` (`:218`), posts `SettlementPlannedEvent`. `CN: worldgen/SitePlanner.java`: at most one site per
  region (`regionSize` 1500 by default); each site comes only from the seed and the region coordinates; `Site.roll` seeds
  every later choice.
- So a faction's settlements are founded **at different times**: the capital first, joiners whenever players reach their
  regions, days or weeks later; the capital may already be a real colony (`CN: settlement/Materializer.java`) when a joiner
  appears. The spec's invariant must hold at **join time**, not at a generation step.

**`Founding.found`** (`CN: nation/Founding.java:104-157`), in RNG order: culture (`:80-98`), settlement and leader names
(`:116-125`); climate, no draw (`:127`); **tier roll** (`:129-131`, `townChance` 0.10, `villageChance` 0.30, else Hamlet)
then `applyTemplate` (`:132`); join roll (`:135`, `joinChance` 0.35 calls `joinable` at `:137`; with 0.65 it founds a new
nation even when a joinable one exists); no joinable nation -> `newNation` (`:147`) makes **this site the capital** (`:238`;
the comment at `:233-234` keeps "every later roll of the founding stream unchanged"); `nation.settlements.add` (`:155`).
`joinable` (`:193-219`): same culture; holdings below `maxSettlements` x reach (`:204`, counting `n.settlements` including
ruins and outposts); capital within `joinDistance` x reach (`:208-215`, reach = goals x drive, 0.4..1.6, `:67-72`). It
**never looks at tier or population** of the site or the capital. Config `CN: config/NationsConfig.java:285-289` (built
`:846-850`); `joinDistance` = `regionSize` x 2, `relationRadius` = `regionSize` x 2.33.

**Starting tier, population, buildings:** `applyTemplate` (`Founding.java:161-187`) clears the buildings and copies the
template's **fixed** population and buildings (population is not rolled, `:172`); a missing tier template silently falls
back to `hamlet` (`:163-167`); it gives 7 days of food, 20 wood, 20 stone, goods = population x 2. Templates from
`TG: content.py:193-198` `TEMPLATES`, written by `TG: gen_content.py:840-843` into `DATA: settlement_templates/`:

| Tier | Population | Buildings | Town Hall | `SettlementTier` minimums (`CN: settlement/SettlementTier.java:12-15`) |
|---|---|---|---|---|
| hamlet | 3 | 6 | 1 | pop 0, buildings 0, TH 1 |
| village | 8 | 9 | 2 | pop 10, buildings 6, TH 2 |
| town | 18 | 19 | 3 | pop 25, buildings 12, TH 3 |
| city | no template | | | pop 50, buildings 20, TH 4 |

Village and town templates start **below** their tier minimum and keep the tier only through the 70% hysteresis in
`CN: sim/Economy.java:280-300` (8 >= 7, 18 >= 17.5): a town that loses one person drops to Village the next simulated day.
`applyTemplate(s, content, CITY)` today would give the hamlet template with tier CITY, and the first simulated day would
demote it to Hamlet (3 < 35). The schema already allows `"city"` (`mods-src/colonynations/schemas/settlement_template.schema.json`).

**How the invariant breaks today:** tier rolls are independent, so per joiner P(joiner tier > capital tier) =
0.6 x 0.4 + 0.3 x 0.1 = **0.27** (defaults); with three joiners (`maxSettlements` 4 at reach 1) 0.6 x (1 - 0.6^3) +
0.3 x (1 - 0.9^3) = **0.55** of factions. Out-populating at founding happens only through a higher tier (population is
fixed per template). Later drift also breaks it — the capital is simulated like any town and can shrink while a joiner
grows — but the spec's invariant covers only generation (spec 2.1), so drift is allowed.

**Growth, and whether the capital gets priority:** `CN: sim/WorldSim.java:37-89` `catchUp` runs `Economy.simulateDay` per
settlement up to `maxCatchUpDays` (planner with personalities, goal need weights and the strategy defence factor `:43-46`;
morale from projects, policies, ministries, events and `Institutions.town` `:55-57`; `Economy.Mods` production, build,
consumption, growth `:60-67`). `CN: sim/Economy.java:134-243` runs one day: produce, consume, morale; growth `:214-223`
(`growthAccumulator += (max(0.25, pop) x 0.01 x morale/100 + 0.05) x (1 + mods.growth)`, capped by housing and the outpost
cap); abandonment below 2 people becomes RUIN (`:227-231`); construction one building at a time (`:247-276`); tier (`:239`).
`CN: sim/BuildPlanner.java:200-246` `choose` has **no capital priority** (it reads only the settlement, needs, tier caps
and outpost caps), and no faction-wide build queue exists: `Settlement.buildQueue` (`CN: settlement/Settlement.java:48`) is
declared and repaired but never read or written. Capital-only modifiers today: role `capital` goods and luxury x1.1 scaled
by connectivity, network on only (`DATA: settlement_roles/capital.json`; `CN: faction/Network.java:675-698, 704-720`);
`Institutions.town` (`CN: government/Institutions.java:296-333`): `demesne_labour` (Monarchy) and `church_estates`
(Ecclesiastical) +5% production in the capital (`ESTATE_OUTPUT` `:117`), `timar` (Sultanate) -5% in every other town
(`:118`), `subordinate_lords` morale in other towns; captive labour adds to the capital's output
(`CN: war/Captives.java:234-245`; `CN: sim/WorldSim.java:75-86`). Network migration (`CN: faction/Network.java:590-640`)
moves people to the town with the most free housing, no capital bias.

**What would have to change** (all pure Java in `Founding`, unit-testable):
1. **Clamp joiners** (smallest change, chosen as D-C9): in `Founding.found` after the nation is known (`:133-153`), cap a
   joiner's tier at the capital's current tier and re-apply the template; also cap population and building count at the
   capital's. No new RNG draw, so the founding stream and the deterministic map stay as they are; works whether the capital
   is ABSTRACT or already REAL.
2. Or raise the capital while it is still ABSTRACT and never materialized (re-run `applyTemplate` at the joiner's tier);
   cannot work once the capital is REAL (its buildings are in the world), so option 1 is still needed as the fallback.
   Raising also changes `GovernmentDay.aiTownHall` at once: policy slots (`CN: government/Policies.java:47-50`) and open
   ministries.
3. Optional capital floor: a separate capital tier roll or minimum tier (config in a new `capitals` section; defaults from
   Scott or labelled game balance). A City capital needs `TG: content.py` `TEMPLATES["city"]` (the schema allows it) and
   the hamlet fallback at `Founding.java:163-167` fixed or guarded. D-C9: no city template is required for Phase 1; a
   capital tier floor is optional later.
4. Templates below their tier minimum (village 8 < 10, town 18 < 25): a capital at the edge drops a tier after one bad day;
   a capital template or a population at or above the minimum avoids this.
5. Growth priority (spec 2.1 "grow fastest through priority in the government's build queue"): nothing exists to extend;
   the cheapest hook is a capital term in `WorldSim.catchUp`'s `Economy.Mods` (build, growth) next to `Institutions.town`,
   or a capital weight in `BuildPlanner`; both are game balance. The Works ministry already feeds
   `Ministries.effect(gov, "build")`, faction-wide.
6. Existing saves: Scott's TEST world already has factions. The invariant applies to new foundings only; re-templating
   existing capitals would change real colonies' records (Rule 6). D-C9: existing worlds are NOT retroactively changed
   (refresh never demotes); flagged for Scott.
7. Tests: `mods-src/colonynations/src/test/java/com/aexm/colonynations/nation/FoundingTest.java` has no tier test today
   (`:18`, `:34`, `:67`); add "no joiner exceeds the capital" over many seeds.

## 11. Colony Nations' capital code today

### 11.1 Writers of `Nation.capital` (`CN: nation/Nation.java:29`)

| Where | What |
|---|---|
| `CN: nation/Founding.java:238` | AI nation founded: the first site |
| `CN: faction/Factions.java:477` | `newPlayerFaction` (`:469-491`): the first colony. Also used by `dailyLeaves` (`:447`, the leaver's first owned holding) and `PlayerNations.register` (`CN: nation/PlayerNations.java:91`) |
| `CN: faction/Factions.java:533` | `loseSettlement` (`:519-539`): `nextCapital` with the lost one as the old capital, else `end` |
| `CN: faction/Factions.java:615` | `checkCapitals` (`:593-620`): the capital is not held (gone, not in `settlements`, RUIN, or another faction's) |
| `CN: nation/PlayerNations.java:143-146` | Colony deleted with factions off: the old rule, `settlements.get(0)` or null |
| `CN: faction/Factions.java:687-690` | `end` (`:682-695`, package-private) keeps the id on purpose ("older code reads a nation's capital without a null check") |
| `CN: outpost/Outposts.java:529-539` | New outpost: `leaderName` copied from the parent; does not write the capital |

### 11.2 The capital rule in detail

- `checkCapitals` (`CN: faction/Factions.java:593-620`) runs for every live nation; `held` = the capital exists, is in
  `n.settlements`, is not RUIN and is still this nation's; otherwise `nextCapital(state, n, cap)`; with none it calls `end`
  (no settlements left destroys the faction, D-C4); with one it moves the capital, records `FactionEvent.CAPITAL`
  (`CN: faction/FactionEvent.java:16`; lang `colonynations.faction.history.capital` "The capital moved to %1$s") and adds a
  `CAPITAL_CHANGED` change (`:40`). **Not covered:** occupation in war — a capital held by an enemy (`War.occupied`) stays
  the capital.
- `nextCapital` (`:627-651`) goes over `holdings` (standing settlements), skipping the old capital and settlements naming
  another nation, as one loop keeping two candidates (`best`, `bestOutpost`): the best non-outpost wins; with none, the
  best outpost (Outposts D-O19 = D-C3). `CAPITAL_ORDER` (`:659-668`): higher tier, then higher population, then smaller
  straight `distanceSq` to the old capital (`Long.MAX_VALUE` across dimensions or with no old capital; `:653-679`), then
  older `foundedDay`, then id. Spec step 3 (connectivity) is missing; step 4 asks for cost distance and gets straight
  distance. D-C8 gives the target order (tier, population, `Settlement.connectivity`, `CapitalPath` cost, outposts last).
- `loseSettlement` (`:519-539`) is the same rule for a settlement already removed from the state (a player colony deleted).
- The effects spec 1.3 asks for are **missing** (R-F12): no Legitimacy or Stability shock, no leader move or succession, no
  "huts stay" rule, no rebuild discount. The only stat change on a membership event: `dailyLeaves` takes
  `leaveStabilityPenalty` (5) off Stability directly (`:433-436`), not through `GovStats.shock`. R-F11, R-F12 and Q-F10 are
  all still open (`mods-src/colonynations/docs/factions/risks-and-questions.md:20, 21, 53`).
- Callers: `CN: core/FactionService.java:91` (server start) and `:114` (every dawn, right after `dailyLeaves` at `:113`);
  `CN: core/MineColoniesHooks.java:44-53` (colony deleted: `PlayerNations.colonyDeleted`, then `checkCapitals`, then
  `post`). `FactionService#post` posts `CapitalChangedEvent(faction, old, new)` (`CN: core/FactionService.java:329-344`,
  event at `:337`, old = `c.who()`, new = `c.other()`; `CN: api/event/CapitalChangedEvent.java`, javadoc cites spec 08 1.3).
  It has no listener inside Colony Nations — only tests (`.../gametest/.../FactionGameTests.java:92, 270`;
  `.../test/.../faction/FactionsTest.java:174, 217`; `.../test/.../outpost/OutpostsTest.java:468`). D-C14: the event stays
  and keeps firing.

### 11.3 Readers of the capital, by package

From `grep -rn -i capital` over `CN:` (353 lines, 69 files); doc-only mentions left out.

| Where | What it does with the capital |
|---|---|
| `CN: api/INationsApi.java:242-243`, `CN: api/NationsApi.java:464`; `CN: api/INationsApi.java:54-60, 87, 234`, `CN: api/NationsApi.java:262` | `NationInfo.capitalSettlementId` (no separate `capital(...)` or "is capital" query; `settlementRole` returns `capital`, `INationsApi.java:62-63`); connectivity to the capital; `Adjacency.capitalDistance` |
| `CN: faction/Factions.java:148-165` | `colorAvoiding`: hue gap from factions whose capital is within 2,000 blocks |
| `CN: faction/Network.java:111-116, 212-230, 388-416, 675-719` | `nodes`: capital first; `connectivity` from the capital (none: 0 everywhere); AI roads one end on the capital's road network, paid from the capital's stock; capital role for the capital only — an outpost turned capital keeps role `outpost` (not assignable, `:711-714`) |
| `CN: faction/Goals.java:152-171, 496-500`; `CN: core/FactionService.java:229`; `CN: command/NationsCommands.java:364` | Goal basis = leader, government, capital; a new capital forces a goal review (`CAPITAL`, lang `goal_reason.capital`); capital terrain for goals |
| `CN: faction/FactionDirectory.java:99-111` | `home`: distances measured from the viewer's capital |
| `CN: nation/Founding.java:193-219, 253-272`; `CN: nation/Succession.java:157-161` | `joinable` distance to the capital; AI neighbours within `relationRadius` of the capitals know each other at founding; new ruler writes `capital.leaderName` (`Settlement.leaderName` is written but never read anywhere else) |
| `CN: government/GovernmentDay.java:58-63` | `aiTownHall` = capital tier's `minTownHallLevel` (hamlet 1 to city 4): AI policy slots and ministries. Callers `:144` (ministries), `:165` (policy review), `CN: core/GovernmentService.java:1809`, `CN: command/NationsCommands.java:429` |
| `CN: core/GovernmentService.java:1812-1813, 785-800, 140-160, 313-330, 349, 412-414` | AI government screen opens council seats by the capital's **Town Hall building level** (not the same as `aiTownHall`, which uses tier); player faction: Town Hall level, staffed seats and owner online read from the capital colony only (`playerTownHall`, `playerContext`); older saves: government from the capital's climate and style; ransom and tribute to a player faction go by PAY caravan to its capital colony; captives shown living in the capital |
| `CN: government/Treasury.java:22-31, 43-67` | `funds`/`spend`: treasury currency, then the capital's `Market.purse` (AI capitals only) |
| `CN: government/Institutions.java:296-333, 365-372, 380-386, 561-590, 633-660`; `CN: government/Sultanate.java:159-163`; `CN: government/Reforms.java:160-175`; `CN: government/Ministries.java:88-95`; `CN: government/Policies.java:17, 47-50` | Estates +5% in the capital, timar -5% elsewhere, retinue by the capital's famine, famine relief from the capital, cattle raids from and on capitals; devshirme exempts the capital and City-tier towns; candidate governments use the capital's climate and style; ministries and policies use `aiTownHall` |
| `CN: war/Wars.java:78, 835-862, 960-965, 1017-1022, 1025-1030, 1196-1209, 1436-1450` | `CAPITAL_WON = 25` (`SIEGE_WON` 15); AI war review: rivals whose capital is within `warDistance` (4,000 blocks, `CN: config/NationsConfig.java:440-441`) of its own; abstract siege won on the defender's capital +`CAPITAL_WON`, town into `occupied`; `siegeTarget` = weakest free town, **the capital last**; climate penalty vs the attacker's capital; reparations (`applyTerm` `stockShare`) from the loser's capital to the winner's; `raidTarget` = player colony nearest the AI's capital |
| `CN: war/Sieges.java:264-273`; `CN: core/WarService.java:489-575, 226, 253-256`; `CN: war/War.java:26, 31, 107-110` | Player capture of an AI town: +`CAPITAL_WON` if the AI capital, occupation only (`:39-40` "Nothing in the world changes hands"); `captureStep` (hold the Town Hall area `captureSeconds`, then `Sieges.captured`) never changes `Nation.capital`; raid spawn toward the AI capital; `occupied`/`occupiedByDefender` cleared at peace (`CN: war/Wars.java:1161-1162`) |
| `CN: war/CaptiveCitizens.java:133-142`; `CN: core/CaptiveKeeper.java:78-90`; `CN: war/Captives.java:234-245` | `site`: captives live in the holder's capital if REAL, has a colony and is still the holder's; the keeper visits each faction's capital; captive labour applies only to the capital |
| `CN: diplomacy/Diplomacy.java:208-215`; `CN: diplomacy/AiDiplomacy.java:529-539`; `CN: diplomacy/Subordination.java:215-240` | Evaluator's needs from the capital's stocks; weekly AI trade between capitals; `release_vassal` = vassal whose capital is nearest the winner's |
| `CN: core/DiplomacyService.java:82, 580-586`; `CN: core/NationsViews.java:279-284, 426-436`; `CN: core/TalkService.java:590`; `CN: core/ProjectService.java:202, 270-277`; `CN: core/TradeViews.java:55`; `CN: core/TradeService.java:261-265`; `CN: core/EventService.java:170-178` | Envoys travel capital to capital (distance and days shown); diplomacy, projects, caravans and player events fall back to the capital colony |
| `CN: territory/TerritoryInputs.java:166`; `CN: territory/Influence.java:83-90`; `CN: core/TerritoryAdjacency.java:44, 124, 169-247, 256-316`; `CN: territory/CapitalPath.java:14, 46`; `CN: territory/BorderEffects.java:18, 98-104`; `CN: command/TerritoryCommands.java:201` | Strength x `capitalBonus` (1.5, `CN: config/NationsConfig.java:586`); `queueCapitalPaths` every dawn for capital pairs within `capitalPairChunks` (80), `capitalDistance` map; A* over sampled chunks; proximity term `exp(-capitalDistance / capitalScale)`; command prints the distance |
| `CN: power/threat/ThreatDay.java:384-400` (`fallbackProximity`; `Threat.java:14` is only a doc comment); `CN: data/ThreatDef.java:41-45` | Fallback proximity (territory off): straight capital distance; `proximityFallback.capitalWeight` 0.30, `capitalScale` 40 |
| `CN: outpost/Outposts.java:107-118` (`main` `:108`), `:214, 335-339` (`main` `:228, :352`), `:496` (`main` `:521`); `CN: core/OutpostService.java` | `full`: non-outpost holdings, the capital included; failure `NO_CAPITAL` when the capital is missing, a ruin or not the faction's; founding cost paid from the treasury, then the capital purse; `OutpostService` has no direct capital read |
| `CN: core/FactionPanelService.java:301-309, 311-347, 374-392, 205, 856-862, 895-959, 1006-1010`; `CN: core/FactionService.java:488-493` | "Heard of": where the capital lies, rounded; Overview "Capital: %1$s. Founded on day %2$s." — the day is the **faction's** `foundedDay`, not when the capital was set; Settlements tab kind "capital", row style `GOOD`; distance; in-person diplomacy at the capital; audience envoy leaves from your capital (`audience_no_capital`); leader line names the capital; `/colonynations faction` info "Capital %3$s" |
| `CN: core/TerritorySync.java:341`; `CN: network/TerritoryPalettePayload.java:43-55`; `CN: ui/ScreenTerritoryMap.java:269-283`; `CN: config/TerritoryClientConfig.java:38` | Map marker `capital` flag; schematic map capital marker radius 4 (settlements 3), gold frame `0xFFFFD24A`, label always shown — **no crown icon or texture exists** (no `*crown*` or `*capital*` file in resources); client `showMarkers` |

### 11.4 Player factions

- Capital choice: `PlayerNations.register` (`CN: nation/PlayerNations.java:49-98`): the owner's first registered colony
  founds the faction (`newPlayerFaction`, capital = that colony); later colonies join with the capital unchanged (`:59-72`,
  `:94-97`; new faction at `:89-92`). For colonies made before the mod, the order is whatever
  `IColonyManager.getAllColonies()` returns (`CN: core/MineColoniesHooks.java:82-88` `registerExisting`).
- **No selection UI or command** (Q-F10 open): the `faction` command has only info, invite, accept, leave and stay
  (`CN: command/NationsCommands.java:94-103`); the panel has no capital action. Panel actions are strings dispatched in
  `CN: core/FactionPanelService.java:225-262` (`pin`, `map:`, audience, War Room), so "set capital" would go there.
- **Player settlement records are stale.** Tier is set to HAMLET at registration (`CN: nation/PlayerNations.java:85`) and
  never updated (`Economy.tierFor` runs only for simulated towns); population and buildings sync only through
  `WarService.syncPlayerColonies` (`CN: core/WarService.java:179-193`), only when `war.againstPlayers` is on (`:149-152`)
  and the colony is loaded. So for a player faction `CAPITAL_ORDER` reduces to population (often 0 or stale), then straight
  distance, then founding day; the Faction panel also shows player towns as Hamlets. The Town Hall level is read live, but
  only for the capital colony (`GovernmentService.playerTownHall`). D-C8's caveat and fix: sync tier and population for
  player colonies daily in Phase 1 (cheap, read from `IColony`).
- Colony deleted (`CN: core/MineColoniesHooks.java:41-55`): an AI colony becomes RUIN (`CN: nation/PlayerNations.java:125-130`)
  and `checkCapitals` follows; a player colony record is removed (`:131`) and `loseSettlement` follows (`:137-141`) when
  factions are on. MineColonies' own "abandoned colony" state is not hooked anywhere; only deletion is.
- Multiplayer membership (`CN: faction/Factions.java:289-466`): invite Sovereign or Lord (`:310-326`); `accept` (`:333-372`,
  a sole-member faction brings its settlements and ends; the joined faction's capital does not change); `requestLeave`
  (`:375-396`, the Sovereign must stay); `dailyLeaves` (`:413-466`, after the 3-day cooldown the leaver takes every
  standing settlement they own into a new faction whose capital is `owned.get(0)` — list order, not the best; if one was
  the old faction's capital, `checkCapitals` at `FactionService.java:114` picks the next); `groupPlayerFactions`
  (`:545-585`) merges older one-faction-per-colony saves into the oldest faction, which keeps its capital. Ranks:
  `FactionService.syncRanks` writes MineColonies ranks (Officer or Friend); nothing capital-specific.

### 11.5 Leader and succession

- AI leader: `Nation.leaderName`, `leaderSeed`, `leaderSince`, `successions` (`CN: nation/Nation.java:33-38`), set at
  founding from the capital's generated leader name (`CN: nation/Founding.java:125, 239`). There is no leader entity or
  citizen in any colony.
- Council seats: six MineColonies jobs (`council_leader`, steward, envoy, marshal, works, spiritual), each a
  `CouncilSeatModule` added to **every** Town Hall's `BuildingEntry` (`CN: council/CouncilJobs.java:26-80`;
  `CN: council/package-info.java`; attached in `CN: ColonyNations.java:78`). For a player faction only the **capital
  colony's** seats count (`CN: core/GovernmentService.java:786-833`, `staffed` `:821`) — a capital change silently moves
  which colony's council counts, and a spec 08 "leader moves" rule for players means the LEADER seat in the new capital's
  Town Hall.
- Succession: `CN: nation/Succession.java:109-113` `succeed(state, content, n, day, rng, s)`; `:119-182`
  `succeed(..., Successions.Outcome forced)` (forced: a revolution or coup). Callers `CN: core/AiService.java:218`,
  `CN: government/GovEvents.java:520`, `CN: government/Reforms.java:480`; the daily roll (`:69-106`) is AI-only
  (`:85-86`, `!n.isAi() || n.ended()`); `LeaderChangedEvent` is posted only from `CN: core/AiService.java:174`. Nothing
  models a leader being "captured or killed" (spec 1.3), so the hook for that is `succeed(..., forced)` (D-C10).
- `GovStats.shock(GovState, stat, delta)` (`CN: government/GovStats.java:92-98`) clamps to 0..100; stat names
  "legitimacy", "stability", "authority". Callers: `CN: war/Wars.java:708, 1142-1145, 1212-1213`;
  `CN: war/Captives.java:297, 646`; `CN: government/GovEvents.java:479`; `CN: government/Institutions.java:416, 556`;
  `CN: government/Successions.java:124-125, 180`; `CN: government/Sultanate.java:330-331, 378-380`;
  `CN: government/Reforms.java:263, 337, 413, 423, 443, 482-483`.
- Capital-loss data per government: **none.** The only text is the Sapa weakness `TG: government.py:175` ("Losing the
  capital is a severe shock"), a display string in `weaknesses` with no number and no citation, read by no code.
  Historical Basis cites Sapa S1-S5 (`docs/government/historical-basis.md:255-302`); none is tied to that weakness. Spec
  08 needs a per-government shock table — data with `basis`, or labelled game balance (D-C10's `capitalLoss` field; the
  Sapa "severe" value is partial: capture of the RULER at Cajamarca plus civil war and smallpox, not the city alone).
- Mitma: `TG: government.py:172` (source S4), status `("waits", "08")` at `:535` (`INSTITUTION_STATUS` `:525-550`;
  `FACTIONS_MODULES` `:552-553` names 08 "Capital Settlements"). Historical Basis line 283: mitma waits for "settlements
  that change hands, modules 05 and 08"; the Outposts design 10.4 keeps it waiting for spec 08 (an outpost of at most 8
  people is not the settlement the institution describes). Built in the capture phase (D-C18).

## 12. War placeholders

- `TG: war.py`: casus belli `claim` (`:21`, 365 days, justification 0.8, goals `border_settlement` and `capture_capital`,
  source `settlement_lost`); war goal `capture_capital` (`:31-32`, V 80, minScore 60, term `cede_settlement`,
  `available: False`, "Capital Settlements (08)"); war goal `border_settlement` (`:29-30`, unavailable, "Territory borders
  (03) and Outposts (05)"); peace term `cede_settlement` (`:46`, cost 40, no effects, unavailable, "Outposts (05) and
  Capital Settlements (08)"). Written by `write` (`:183-210`) into `DATA: war_goals/`, `casus_belli/`, `peace_terms/`
  (checked: `capture_capital.json`, `cede_settlement.json`, `claim.json` match).
- **Nothing raises `settlement_lost`.** Sources are raised only through `Wars.fromSource` (`CN: war/Wars.java:353-363`),
  called by `onIncident` (`:366-370`) and `onTreatyBroken` (`:372-376`); a new `onSettlementLost(holder, target)` would
  follow that pattern.
- Unavailable terms and goals are safe: `applyTerm` returns at `CN: war/Wars.java:1180` for an unknown or unavailable term
  (`:1175-1224`); `terms` (`:1067-1080`) offers a goal's term only if the goal is available; declaring with an unavailable
  goal is refused (`:572`); AI planning skips them (`:667`); `validate_data.py` `war_checks` (`TOOLS: validate_data.py:400-428`)
  requires "an available goal needs an available term" (`:416`); `Content.build` drops dangling war references in Java too
  (`CN: data/Content.java:395-415`).
- Planned by Outposts (design 10.4 on `main`; since moved to its Phase 5a, D-O18): `border_settlement` and
  `cede_settlement` become available **for outposts only**; ceding a full settlement or a capital waits for spec 08;
  `capture_capital` stays unavailable; `claim` gets its source for lost outposts. Spec 08 and spec 05 therefore share
  `cede_settlement`: its effects must branch by what is ceded; whoever gets there first builds the shared parts and
  messages the other thread before touching them (D-C19). Also planned (design 10.3): `warDistance` measured from the
  nearest of capital and outposts (`CN: war/Wars.java:862`).

## 13. Data pipeline, save, config, API, commands, network

- **Generators**: each module is a `TG:` file with tables, a `LANG` dict and `write(data, lang, write_json)` (e.g.
  `TG: outposts.py:83-89`, `TG: war.py:183-210`). `TG: gen_content.py:798-912` `main` imports them (`:11-27`), calls each
  `X.write(...)` (`:818-830`), writes the core tables including `settlement_templates` (`:840-843`) and one sorted
  `en_us.json` with every key (`:906`). Run: `python3 -I tools/textgen/gen_content.py <mod dir>`. Panel lang keys for
  capitals live in `gen_content.py`'s own tables (e.g. `colonynations.panel.capital`). CI does **not** rerun the generator
  or check for drift; it runs only `validate_data.py` (`.github/workflows/colonynations.yml:29-32`).
- **Validator** (`TOOLS: validate_data.py`): `FOLDERS` (`:20-32`) maps each data folder to
  `mods-src/colonynations/schemas/<name>.schema.json`; `main` (`:617-633`) validates every file, then the module checks
  (`:652-663`: `role_checks` `:127-136` "exactly one capitalOnly role", `territory_checks` `:145-176`, `outpost_checks`
  `:228-250`, `war_checks`, `strategy_checks`, `goal_checks`, `policy_checks`, `gov_event_checks`, `government_checks`),
  then templates: known buildings and a town hall (`:683-686`). A new module adds a schema, a `FOLDERS` entry, a
  `capitals_checks(...)` function and a call in `main` (D-C14).
- **`basis` anchors**: the pattern in `territory_checks` (`:149-164`) and `strategy_checks` (`:253-283`) reads
  `docs/government/historical-basis.md`, splits on `<a id="basis-..."></a>`, requires the cited label as a line
  `- <label> ` inside that section and a row `| <gov> |` in the module's own section. JUnit on the same file:
  `.../test/.../government/GovernmentContentTest.java:31-75`, `.../test/.../faction/GoalsTest.java:83-97` (cite format
  `basis-[a-z_]+ [SG]\d+`), `GovEventsTest.java:63`, `PoliciesTest`, `LeaderLinesTest`. Capitals' section is **21**
  (cross-thread agreement), anchor `basis-capitals` after `basis-outposts` (`:1051`); section 21 lives in this folder's
  [historical-basis.md](historical-basis.md) with a stub in the government file (same pattern as Religion's section 20).
- **Java loading** (`CN: data/Content.java`): add the folder to `FOLDERS` (`:29-33`) and the javadoc (`:19-23`), a
  `public final Map<String, XDef>` field (`:36-81`), its copy in the constructor (`:83-120`), a builder map (`Builder`
  from `:167`) and a `case "folder" -> put(...)` in `Builder.add` (`:206-331`; unknown folders reported at `:323`);
  optional cross-checks in `build` (`:344`) and `crossCheck` (`:536`). `CN: data/NationsDataLoader.java:48-66` loads every
  folder in `FOLDERS` from any namespace in pack order; nothing else to register. Default accessors follow
  `outpostRules()` (`:140-160`).
- **Save**: `CN: persist/WorldState.java:25` `SCHEMA_VERSION = 2` ("Increase when the layout changes..."); additive maps
  `power` (`:73`) and `outposts` (`:87-91`, "Record version 1; the schema stays 2"; `CN: power/PowerRecord.java:15`,
  `CN: outpost/OutpostRecord.java:10`). Codec `CN: persist/WorldStateJson.java`: `migrate` (`:60-75`, a 2-to-3 step goes
  at `:72`); `repair` (`:120-217`; power `:154-156`, outposts `:211-213`); each record carries `VERSION`, `version` and
  `repair()` (`CN: outpost/OutpostRecord.java:10-12, 49-58`). A `CapitalRecord` map (`WorldState.capitals`, D-C14) is one
  field, three `repair` lines and a `WorldStateJsonTest` round trip; version 1, schema stays 2.
- **Config** (`CN: config/NationsConfig.java`, one server spec): section pattern `b.push("outposts")` ... `b.pop()`
  (`:695-716`), fields at `:49-57`, a static `outpostSettings()` building pure settings with defaults while unloaded
  (`:872-881`); `CN: core/OutpostService.java:30-33` `applySettings()` puts it into the static every tick
  (`CN: core/NationsService.java:276`), so pure code reads it. Module switch pattern: `factions()` (`:729-732`) = loaded
  and enabled and its flag. The `factions` section (`:496-545`) already says "Off: ... no capital transfer". The
  `capitals` section follows this pattern (D-C14).
- **API** (`CN: api/INationsApi.java`, records `:165-246`; implementation `CN: api/NationsApi.java`): events extend
  `NationsEvent` (`CN: api/event/NationsEvent.java`), posted on `NeoForge.EVENT_BUS` on the server thread. Two patterns:
  pure code returns `Change` lists a service posts (`FactionService.post`), or the service posts directly
  (`CN: core/OutpostService.java:111` `OutpostFoundedEvent`).
- **Commands**: `CN: command/NationsCommands.java:81-191` registers `/colonynations` (player subtrees
  `requires(CommandSourceStack::isPlayer)`, admin `admin(...)`/`hasPermission(2)`); module nodes attached at `:189-191`
  (pattern `CN: command/OutpostCommands.java:33-41`); hooked in `CN: ColonyNations.java:55`.
- **Network**: `CN: network/NationsNetwork.java:23-70` registers payloads on the mod bus (`CN: ColonyNations.java:48`),
  protocol "1", `optional()`. The Faction panel already round-trips action strings (`RequestFactionDetailPayload` ->
  `FactionPanelService.detail` -> `FactionDetailViewPayload` with `NationsViewPayload.Row(text, action, label, style)`),
  so a capital selection can be a panel action with no new payload.

## Needs a Mixin?

None of the items above needs one.

| # | Mixin? | Why not |
|---|---|---|
| 1 | No | Registries, builders, modules and AI base classes are public (some core classes). |
| 2 | No | Own packs in the jar; building keeps its pack. |
| 3 | No | Format fully readable; generator writes NBT. |
| 4 | No | Bake materials into blueprints; no swap hook needed. |
| 5 | No | Put racks, beds, furnaces and tags in the blueprints. |
| 6 | No | `canPlaceAt`, `requestUpgrade`, `getRequirements`, `getStateForPlacement`, `setPlacedBy` are overridable on the addon's own classes. Only a per-colony hide of MineColonies' **own** huts or of other mods' huts would need one (not proposed). |
| 7 | No | Living module + research; a per-colony cap above the global config would need one (not proposed). |
| 8 | No | MineColonies already skips unknown types. |
| 9 | No | `canPlaceAt` override. |
| 10 | No | Founding, transfer and all capital effects are Colony Nations' own code. |

## Corrections to the draft plan

Checked against the code on 2026-12-07 (the draft plan is in the cloud project's notes, not in the repo).

- **Connectivity is computed.** The plan said `nextCapital` skips connectivity because it is "not yet computed";
  `Settlement.connectivity` has existed since spec 02 Phase 3 (`CN: settlement/Settlement.java:71`) — only the comment at
  `CN: faction/Factions.java:623` is stale. Caveat: after a loss it was measured to the capital that was lost (R-F11);
  D-C8 uses the last measured value.
- **PRs #61 and #62 are merged.** The survey read code at `0993bcc`; `main` moved to `77e67d2` (PR #61, Outposts Phase 1b
  part 1) while it ran, and PR #62 (part 2, player charter) has merged since (merge `9d88cee`). PR #61 touched none of the
  capital code, `WorldState`, `Content` or the war data; it changed `NationsConfig` (the `outposts` section only, adding
  `capEnforcement` and `undoExtraHuts`, `main` `:58-59, :718-726`), `MineColoniesHooks` (four new building/citizen event
  subscriptions routed to the new `CN: core/OutpostColonies.java`; the delete handler and the capital rule unchanged),
  `OutpostRecord` (additive `realHuts`, `placeHutsOff`; `VERSION` stays 1), `Outposts` (new `huts`, `claimFree`; line
  numbers moved, section 11.3), `Materializer` and `TownKeeper`, and built the `PLACE_HUTS` + undo precedent (section 6).
  Phase 1 must re-check `CN:` line numbers against the then-current `main`.
- **Historical Basis section is 21, not 17.** Section 17 is now "Tribute and vassal treaties" and 18 is Outposts
  (`docs/government/historical-basis.md:1004, 1052`); the threads agreed 18 Outposts, 19 Emerald Economy, 20 Religion,
  21 Capitals (`.claude/rules/factions.md`). Section 21 lives in this folder's [historical-basis.md](historical-basis.md)
  with a stub anchor `basis-capitals` in the government file.
- **Population is not rolled.** It is the tier template's fixed number (`CN: nation/Founding.java:172`); a joiner
  out-populates the capital at founding only through a higher tier (section 10).
- Smaller corrections: `nextCapital` is one loop keeping two candidates, not two passes, and already passes outposts over
  while a full settlement remains (D-O19); the plan missed the `checkCapitals` callers `CN: core/FactionService.java:91`
  and `:114`, and its `PlayerNations.java:139` call is `Factions.loseSettlement`, not `checkCapitals`; only two casus
  belli raisers exist (`Wars.onIncident`, `Wars.onTreatyBroken`); player settlement records never get a real tier and sync
  population only in war-against-players (section 11.4).

## For the risk register

**No Mixin is needed** for any item above.

**`UNVERIFIED` items** (fallbacks named in the sections):
- a citizen entity with no work AI, beyond the error log;
- in-game listing and placing of a jar pack generated offline;
- whether the blueprint `name` value matters anywhere;
- DO component ids per block type, and how the builder requests a DO item with matching `textureData`;
- `getStateForPlacement` returning null refusing vanilla hand placement;
- hut blocks, block entities and their inventories disappearing on removal (vanilla behaviour);
- the `substring(0, -1)` throw on upgrading a hut with an empty path;
- vanilla/NeoForge handling of unknown blocks, block entities and items after removal; claim records left behind;
- client sync of "which colony is the capital" (none found);
- NeoForge 21.1 `@OnlyIn` stripping on a dedicated server;
- whether Domum Ornamentum tag `v1.21.1-1.0.231` is exactly CurseForge file 7789217;
- Palette Swap's data format (the mod is not in the pack).

**Risks (MineColonies / Structurize side):**
- Creative players bypass `canPlaceAt` (survival path and creative+shift); mitigate with `getStateForPlacement` null and
  the one-tick undo on `BuildingAddedModEvent`. The same hole exists for MineColonies' own Town Hall rule.
- Nested huts register without `canPlaceAt` and become children sharing the parent's pack and level limits; keep each
  capital hut its own blueprint, or design children on purpose.
- A living hut without the `BED` module NPEs in `EntityAISleep:166`.
- Generator naming: level = last character; all digits concatenate; `primary_offset` required for multi-anchor blueprints;
  omitted `mcversion` runs 1.12 fixers; a missing mandatory list throws.
- A pack named like an existing style replaces it entirely; use unique names.
- A missing level file silently drops upgrades (button disappears, builder orders dropped); the generator must emit levels
  1..5 for every hut in every pack (a CI check).
- A level-N hut needs a builder of level >= N (or 5); AI capitals need a level-5 builder for level 5.
- A hand-placed hut keeps `path = ""` and `WorkOrderBuilding.create` would call `substring(0, -1)` on upgrade
  (`WorkOrderBuilding.java:65-66`, `UNVERIFIED` in game); refuse hand placement.
- Removal loses the hut's own inventory; keep valuables in MineColonies racks and say so in the uninstall notes.
- Core classes used (`AbstractJob`, `AbstractEntityAIInteract`, `WorkerBuildingModule`, `LivingBuildingModule`,
  `BuildingModules`, `DefaultBuildingInstance`, `EmptyView`, `WorkerBuildingModuleView`, `DefaultJobView`,
  `TileEntityColonyBuilding`): CI compiles against the pinned jar, so a MineColonies bump fails the build, not the game.
- Jobs and buildings registries are synced; client and server need the same addon (single player: fine).
- Cosmetic: `getRequirements` names the hut item with key `block.minecolonies.<hutName>` (`AbstractBlockHut.java:145`);
  add that key to the addon's lang file or override the line.
- Hand-placed racks are not registered (only builder/paste placement registers containers).

**Risks (Colony Nations side):**
- No world-generation step exists: the invariant must hold at join time, when the capital may already be real.
- ~27% of joiners out-tier their capital today; ~55% of three-joiner factions break the invariant.
- Village/town templates start below their tier minimum (hysteresis only); a missing `city` template silently falls back
  to the hamlet template.
- Player settlements are always Hamlet in the records and sync population only when war against players is on, so the
  transfer order ranks them mostly by distance (fix: daily tier/pop sync, D-C8).
- The council that counts for a player faction is the capital colony's: a capital move silently moves the government's
  Town Hall level and seats.
- Capture never moves the capital: occupation is abstract, clears at peace, and `checkCapitals` ignores it.
- Two inconsistent AI "Town Hall levels": `aiTownHall` from tier vs the screen's `levelOf("townhall")`.
- An outpost that becomes capital keeps role `outpost` and never gets the capital role bonus.
- `Settlement.buildQueue` and `Settlement.leaderName` are dead fields; a capital build priority is new code, not an extension.
- The panel's "Capital: X. Founded on day N" shows the faction's founding day, which reads oddly once the capital has moved.
- CI validates the data but does not regenerate it; generator drift is caught only by review.
