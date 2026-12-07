# Emerald Economy (spec 06): ground truth

Answers to spec 06's Phase 0 items 1 to 5 and to the extra checks (a new hut, the schedule, Colony Nations' own money
flows), read on 2026-12-07. Anything not read in source is `UNVERIFIED`; the last section gives each one's fallback.

Versions read: MineColonies **1.1.1420** (tag `v1.21.1-1.1.1420`, commit `eb1f788e`, CurseForge file 9624268); vanilla
1.21.1 data from misode/mcmeta branch `1.21.1-data` (commit `aacd2a4`, data_version 3955); this repository at `main`
`0993bcc` (Colony Nations `0.37.0-outposts1a`).

Companions: [design.md](design.md), [roadmap.md](roadmap.md), [risks-and-questions.md](risks-and-questions.md).

Path conventions:
- MineColonies: `api/`, `apiimp/`, `core/` = `src/main/java/com/minecolonies/...`; `src/` = its repository root.
  "Core class" = outside `api`.
- Vanilla data (section 4) is relative to `data/minecraft/` on the mcmeta branch.
- Colony Nations: `CN:` and `J/` = `mods-src/colonynations/src/main/java/com/aexm/colonynations/`; under
  `mods-src/colonynations/`: `T/` = `src/test/java/com/aexm/colonynations/`, `G/` = `src/gametest/java/.../gametest/`,
  `D/` = `src/main/resources/data/colonynations/colonynations/`, `TG/` = `tools/textgen/`; bare `docs/` and `tools/`
  paths are relative to it too.
- `CF:` = `mods-src/colonyfreight/`; `CF/` = its `src/main/java/com/aexm/colonyfreight/`; `CR/` = Colony Relations'
  `src/main/java/com/aexm/colonyrelations/`.
- Earlier ground truth, cited not repeated: `GT00` [../00-ground-truth.md](../00-ground-truth.md), `GT-gov`
  [../government/ground-truth.md](../government/ground-truth.md), `GT-out` [../outposts/ground-truth.md](../outposts/ground-truth.md),
  `GT-pow` [../power/ground-truth.md](../power/ground-truth.md), `CF-GT` [Colony Freight](../../../colonyfreight/docs/00-ground-truth.md).

## Summary

| # | Question | Answer |
|---|---|---|
| 1 | Citizen inventories, emeralds, tavern, recruits, wages | `InventoryCitizen` holds any item and lives in the citizen's data (readable unloaded). A worker dumps it into its hut and couriers take it to the warehouse unless the hut keeps the item. No citizen-to-citizen trade; only the cook hands over food. Recruits cost 10-12 emeralds from the player. No market, no wage. |
| 2 | Warehouse and requests | Emeralds are an ordinary item; public API covers racks, counts, inserts and `createRequest(Stack)`. Racks need loaded chunks (`WarehouseStore` loads them). Colony Freight has no reservation API. |
| 3 | Vanilla ore and villagers | 100 tries per chunk, size 3, Y -16 to 480 (cut at 320), 10 mountain and hill biomes, no matching vanilla tag. Terralith is in the pack: detect emerald biomes at run time. Villager rules: community wiki only; trade rebalance off by default. |
| 4 | Economy addons | Trade Post, War 'N Taxes, Lightman's Currency, Numismatics exist; **none is in the pack**. Colony Nations already falls back to emeralds. |
| 5 | Happiness | `getCitizenHappinessHandler()`. Addon modifier ids are **dropped on load** and hidden on the client; Colony Nations re-applies its own every minute. The food factor (weight 3) is a ready purchasing-power lever. |
| 6 | New Market hut | Possible without a Mixin, as Colony Freight did. Blueprints are needed per style. `minecolonies:mint` is a crop. |
| 7 | Schedule | No event for day, night or leisure; poll `isDay`, `getDay`, `getStatus`, `getLeisureTime`. |
| 8 | MineColonies money | **None**: no currency, wage, price, market, tax or upkeep. |
| 9 | Colony Nations' money today | 32 flows, mostly abstract; treasury = `treasury["currency"]` + the AI capital's purse; faucets from nothing and silent sinks; a hidden player treasury (section 9). |

## 1. Citizen inventories

- `api/inventory/InventoryCitizen.java:34`: 27 slots (`:44`) plus 4 armour; research `CITIZEN_INV_SLOTS` adds up to 27
  (`api/research/util/ResearchConstants.java:106`). `isItemValid` returns true (`:518-521`): **citizens can hold emeralds**.
- It is a field of `core/colony/CitizenData.java:126` (written `:1363`, read `:1482`); the entity only delegates
  (`core/entity/citizen/EntityCitizen.java:1008-1011`). Access: `ICitizen#getInventory()` (`api/colony/ICitizen.java:50`),
  then `insertItem` (`InventoryCitizen.java:412`) / `extractItem` (`:476`); changes mark the citizen dirty (`:526-532`).
  Visitors have inventories too (`core/colony/VisitorData.java:25`).
- **Workers dump into their hut**: `INVENTORY_FULL` (`core/entity/ai/workers/AbstractEntityAIBasic.java:223-224`),
  `dumpOneMoreSlot` (`:1228`, transfer `:1273`); the **whole stack** goes unless the hut keeps it
  (`core/colony/buildings/AbstractBuilding.java:1053-1096`); couriers take the rest
  (`core/entity/ai/workers/service/EntityAIWorkDeliveryman.java:285-287`). **Emeralds in a worker's inventory end up in the warehouse.**
- Keeping items is API: `IAltersRequiredItems#alterItemsToBeKept` (`api/colony/buildings/modules/IAltersRequiredItems.java:11-17`,
  applied `AbstractBuilding.java:1146`) or `IHasRequiredItemsModule` (`:1141-1144`).
- The only citizen-to-citizen transfer: the cook serves food (`core/entity/ai/workers/service/EntityAIWorkCook.java:240`).
  Player to citizen needs the entity loaded (`core/network/messages/server/colony/citizen/TransferItemsToCitizenRequestMessage.java:93-98`).
  On death the inventory goes to a grave (`core/colony/managers/GraveManager.java:297`).
- **Design consequence:** a purse of real emeralds in a worker's inventory leaks to the warehouse. Keep per-citizen
  balances in Colony Nations' save; MineColonies has no addon data slot on a citizen (GT-gov section 9).

## 2. MineColonies currency, market and wages: none

- A grep for `currency|coin|wage|salary|upkeep|\btax|price|merchant` finds only story text
  (`core/generation/defaults/DefaultStoriesProvider.java:123-128`) and a javadoc (`api/colony/requestsystem/request/IRequest.java:26`).
  No trader visitor: only a class comment (`core/colony/buildings/modules/TavernBuildingModule.java:52`).
- **Every emerald use:**
  1. **Recruit cost.** Rarity 8 (`core/generation/defaults/DefaultRecruitmentItemsProvider.java:82`); count 5 × (10 − rarity)
     = 10 (`core/datalistener/RecruitmentItemsListener.java:145`) plus 0-2 (`TavernBuildingModule.java:208-210`). Taken from
     the **player's** inventory and destroyed (`core/colony/interactionhandling/RecruitmentInteraction.java:159-163`).
     API hook `IVisitorData#setRecruitCosts(ItemStack)` (`api/colony/IVisitorData.java:16, 23`): an addon can price recruits.
  2. **Warehouse upgrade:** 1 emerald block from the player, +9 slots per rack, at most 3 times
     (`core/network/messages/server/colony/building/warehouse/UpgradeWarehouseMessage.java:35-46`; `core/colony/buildings/workerbuildings/BuildingWareHouse.java:165-179`).
  3. **Research:** combat 1 to 64 (`core/generation/defaults/DefaultResearchProvider.java:1209-1285`), Deep Pockets 64,
     Loaded 128, Heavily Loaded 256 (`:1776-1792`); paid from the University and the player (`core/research/GlobalResearch.java:183-208`).
  4. **Quest rewards:** 1 emerald (`src/main/resources/data/minecolonies/colony/quests/romance/atokenofapp.json:127-134`;
     `.../general/cookies.json:242-247`).
  5. **Sources:** Sifter meshes (`core/generation/defaults/workers/DefaultSifterCraftingProvider.java:112, 130-140, 144-154`),
     Miner lucky ore tiers 4-5 (`core/generation/defaults/DefaultLuckyOreLootProvider.java:55-65`), Nether worker XP
     (`core/entity/ai/workers/production/EntityAIWorkNether.java:610-613`).
  6. **Recipe:** shape tool (`core/generation/defaults/DefaultRecipeProvider.java:659-665`).
  7. **Tags, icon:** `core/generation/defaults/DefaultItemTagsProvider.java:201, 243-244`; `DefaultAdvancementsProvider.java:223`.
- Other: construction costs blocks only; no upkeep; citizens consume only food (`api/util/constant/CitizenConstants.java:66, 144`);
  KPIs via `IColony#getStatisticsManager()` (`api/colony/IColony.java:453`).
- **Conclusion:** nothing keeps an emerald balance, so the module conflicts with nothing.

## 3. Warehouse and request system

- **Colony Nations already does it:** `CN: core/WarehouseStore.java` (`of` `:36-63`, `announceArrival` `:138-157`) reads
  every rack, inserts and extracts, then calls `IRequestManager#onColonyUpdate` (GT00 section 7).
- API: `getServerBuildingManager().getWareHouses()` (`api/colony/IColony.java:213`;
  `api/colony/managers/interfaces/IRegisteredStructureManager.java:182`); `IBuildingContainer#getContainers()`
  (`api/colony/buildings/IBuildingContainer.java:56`); `AbstractTileEntityRack#getInventory()` (`api/tileentities/AbstractTileEntityRack.java:279`);
  `IBuilding#getItemHandlerCap` (loaded racks only, `core/tileentities/TileEntityColonyBuilding.java:622-660`);
  `api/util/InventoryUtils.java` counts (`:254`, `:919`) and removal (`:2504`, `:3024`); requests `IBuilding#createRequest`
  (`api/colony/buildings/IBuilding.java:294`), `IRequestManager` (`api/colony/requestsystem/manager/IRequestManager.java:58, 67, 79, 144, 176`),
  `Stack` (`api/colony/requestsystem/requestable/Stack.java:79-162`).
- Resolver priorities building 200, warehouse 150, crafting 125, player 0 (`api/util/constant/RSConstants.java:11-16`); an
  emerald request is served by the warehouse when stocked (`core/colony/requestsystem/resolvers/core/AbstractWarehouseRequestResolver.java:72, 171-184`).
- **Emeralds are like any item**; nothing in racks, couriers or resolvers mentions them.
- **Loaded chunks are needed:** racks not loaded are skipped (`core/tileentities/TileEntityWareHouse.java:48, 78, 110, 196, 223`);
  `WarehouseStore.of` calls `level.getChunkAt(pos)` (`:55`); couriers run only in ACTIVE colonies. This matches the spec's
  "abstract when unloaded, physical when loaded".
- **Colony Freight:** API `IColonyFreightApi` v1 (`CF/api/IColonyFreightApi.java:18-43`). **No reservation API**:
  `CF/storage/ReservationBook.java:8-16` is internal, rebuilt each Dispatcher pass. IMC offers `freight_dock` to
  `colonynations` (ignored today; `CF/integration/Companions.java:23-50, 88-97`). **Discrepancy events:**
  `FreightStockEvent.Discrepancy` (`CF/api/event/FreightStockEvent.java:25-34`) reports items that left without a courier
  task, so Colony Nations' direct emerald extractions would appear as discrepancies (`UNVERIFIED` in game).

## 4. Vanilla emeralds in 1.21.1

**Ore (data).**

| Item | Value | File:line |
|---|---|---|
| Placed feature | `count` 100 per chunk; `height_range` trapezoid **-16** to **480**, no plateau; `minecraft:biome` filter | worldgen/placed_feature/ore_emerald.json:5-6, :12-21, :24 |
| Configured feature | `minecraft:ore`, **size 3**; `emerald_ore` in `stone_ore_replaceables`, deepslate variant in `deepslate_ore_replaceables` | configured_feature/ore_emerald.json:2-5, :7-24 |

- Peak at 232 (arithmetic); the world top 320 cuts the triangle.
- **The 10 biomes:** cherry_grove.json:75, frozen_peaks:73, grove:73, jagged_peaks:73, meadow:73, snowy_slopes:73,
  stony_peaks:73, windswept_forest:67, windswept_gravelly_hills:67, windswept_hills:67 (features step 6).
- **No vanilla tag matches.** `is_mountain.json:3-8` (6) + `is_hill.json:3-5` (3) = 9; **grove** is in `is_forest.json:8`.
  Set = `#is_mountain` + `#is_hill` + `grove`. `c:` tags `UNVERIFIED`.
- **Wiki 320 vs data 480:** the Minecraft Wiki ("Emerald Ore", community wiki, current version) gives the same biomes
  and "100 times per chunk", but "-16 to 320"; 320 is the world top, so both agree in effect. It adds that the quantity
  "peaks around level 90".
- Other sources: chest loot (buried treasure, shipwreck, desert pyramid, villages, trial chambers; `loot_table/chests/`)
  and vindicators and evokers (wiki).

**Terralith (in the pack).** The 2026-12-02 manifest lists Terralith 2.6.2, TerraBlender, Lithostitched and Terralith
ReStoned (section 5; also `docs/territory/ground-truth.md:84, :99`).
- Stardust Labs wiki: Terralith "does not modify the ore distribution in Vanilla biomes" and "Emerald peaks appear with
  more Emerald Ores".
- **2.6.2's data is `UNVERIFIED`**; proxy GitHub branch `1.20`: 10 Terralith biomes list `ore_emerald` (alpine_grove,
  blooming_plateau, haze_mountain, painted_mountains, rocky_mountains, snowy_cherry_grove, stony_spires, volcanic_crater,
  volcanic_peaks, windswept_spires); `emerald_peaks` has none but an `emerald_geode` (Y 110 to 290); the 10 vanilla
  biomes stay; `placed_feature/ore_emerald` is not overridden.
- **Runtime detection is needed.** Verified in the repo: `BiomeSource#getNoiseBiome` -> `Holder<Biome>`
  (`CN: worldgen/TerrainProbe.java:44`), `Holder#tags()` (`:46`). `UNVERIFIED`: `Biome#getGenerationSettings()`,
  `BiomeGenerationSettings#features()`, `#hasFeature`, `BiomeSource#possibleBiomes()`, and whether NeoForge reflects biome
  modifiers. An `ore_emerald`-only check misses the geode.

**Villager trading** (Minecraft Wiki pages Trading, Villager, Wandering Trader; **community wiki, `UNVERIFIED` for 1.21.1**):
- "All transactions involve emeralds." Levels at 0, 10, 70, 150, 250 XP; at most 10 trades.
- Restock "up to twice per day"; demand raises the price by initial price × multiplier (0.05, gear 0.2) × demand.
- Reputation lowers prices (trading +4, curing 20 + 25); Hero of the Village 30% plus 6.25% per level.
- The wandering trader probably only sells in 1.21.1 (inference).
- **Trade rebalance** is the built-in datapack `trade_rebalance` (`data/minecraft/datapacks/trade_rebalance/pack.mcmeta`),
  **off by default**. Villagers Reborn (in the pack) keeps "all vanilla trades and behavior" (its CurseForge page).

## 5. Economy addons and pack membership

| Mod | Id | Facts |
|---|---|---|
| Trade Post for MineColonies (CurseForge 1288791, GPLv3) | `mctradepost` (gradle.properties:36) | Coin **`mctradepost:mctp_coin`** (en_us.json:650-652); config `tradeCurrency` (MCTPConfig.java:110), 1000 internal Tudarii per coin (:91). Marketplace, Trade Station, an "Outpost" building and "Citizen Incentives" salaries (overlaps specs 05 and 06). Requires MineColonies `[1.1.1411,)` (mods.toml:80-82), built on 1.1.1429. API `UNVERIFIED`. |
| War 'N Taxes (CurseForge 1129258) | `minecolonytax` (CI on 5.0.3, `J/war/WarAddons.java:12-21`; 5.1.2 `UNVERIFIED`) | NeoForge 5.1.2, file 9661491. Taxes every building, military upkeep, a per-colony tax balance (`/wnt claimtax`), EconomyProvider AUTO/ECONOMY_PLUS/SDM_SHOP/ITEM. License: CurseForge "All Rights Reserved" vs MIT (Modrinth, `docs/00-ground-truth.md:111`). |
| Lightman's Currency | `lightmanscurrency` | Apache-2.0, 1.21.1 NeoForge (Modrinth) |
| Create: Numismatics | `numismatics` | LGPL-3.0, 1.21.1, needs `create` |
| Villager Currency, Minecolonies Caravans, SDMShop | `UNVERIFIED` | Caravans: colonies trade with villagers |

**None is in the pack.** Repo: `docs/07-compatibility.md:3`, `docs/00-ground-truth.md:104`, `.claude/rules/colonynations.md:45`,
`docs/09-risks-open-questions.md:31, :37`. The manifest (branch `chore/repo-scaffold`, PR #6, 2026-12-02; 390 entries,
NeoForge 21.1.238, a snapshot) lacks Trade Post, War 'N Taxes, Lightman's, Numismatics, SDMShop, EconomyPlus, and has
Terralith 2.6.2, Create 6.0.10, Villagers Reborn 1.0.9b and MineColonies 1.1.1420. No CurseForge-wide search was run.

**What `trade.useTradePostCoins` does today** (`J/config/NationsConfig.java:324-330`): `currencyItem` =
`minecraft:emerald` (`:326`), `useTradePostCoins` = **true** (`:327`), `tradePostCoinItem` = `""` (`:328-330`).
`TradeService.currency()` (`J/core/TradeService.java:73-85`) uses the coin only when the switch is on **and** the id
names an existing item, else `currencyItem`, else emerald. So the default currency is the emerald. The item is read live:
changing it mid-save changes what every abstract balance means. Optional dependency `mctradepost`
(`src/main/resources/META-INF/neoforge.mods.toml:79`). The coin id now answers Q12.

## 6. Happiness

- API: `ICitizenData#getCitizenHappinessHandler()` (`api/colony/ICitizenData.java:140`): `addModifier`, `getHappiness`, ...;
  colony value `IColony#getOverallHappiness()` (`api/colony/IColony.java:205`).
- Formula: weighted mean over modifiers whose factor is not 1.0, × (1 + research), × 10, cap 10
  (`core/entity/citizen/citizenhandlers/CitizenHappinessHandler.java:139-158`). Defaults (`:52-86`): school 1, security 4,
  social 2, mysticalsite 1, **food 3**, homelessness 3, unemployment 2, health 2, idleatjob 1, slepttonight 1.5.
- Classes are `final`: `ExpirationBasedHappinessModifier(id, weight, supplier, period)` (`ExpirationBasedHappinessModifier.java:15, 35`);
  `ICitizenManager#injectModifier` adds one to every citizen (`api/colony/managers/interfaces/ICitizenManager.java:161`).
- **The whitelist:** `read` keeps only default ids and `VALID_HAPPINESS_MODIFIERS` (`api/util/constant/HappinessConstants.java:63-77`;
  `CitizenHappinessHandler.java:162-186`); other ids are **dropped silently**. A new modifier type does not help. The
  client applies the same filter (`core/colony/CitizenDataView.java:381`), so only the total shows. Reusing `quest`
  replaces MineColonies' own (`CitizenHappinessHandler.java:94-98`). Daily countdown runs only with a player near
  (`core/colony/Colony.java:637-648`).
- **Colony Nations' workaround:** every minute (`J/core/EventService.java:513-531`) `applyMoods` (`:534-569`) turns a
  colony's moods into factor clamp(1 + sum/10, 0, 2), and `setHappiness` (`:571-589`) puts one modifier
  `colonynations_diplomacy` (`:65`, weight 1) on every citizen. Colony-wide only; per-citizen purchasing power needs its own id.
- **Food diversity weight:** the food factor (`CitizenHappinessHandler.java:285-299`, weight 3) = mean of diversity (distinct
  foods of the last 10) and quality (MineColonies foods), each divided by home level and capped at 5
  (`core/entity/citizen/citizenhandlers/CitizenFoodHandler.java:112-128`). Market purchases of varied food raise it with no
  extra modifier and survive a reload. No "luxury" mechanic exists.

## 7. Schedule and leisure

- States IDLE, FLEE, EATING, SICK, SLEEP, MOURN, WORK, WORKING, INACTIVE (`api/entity/ai/statemachine/states/CitizenAIState.java:6-16`);
  decided every 10 ticks (`core/entity/ai/workers/CitizenAI.java:66, 135-262`). Sleep from day time 10600 (`:170-183`); WORK
  when `leisureTime <= 0` (`:250-257`). **No configurable work hours.**
- Leisure: `ICitizenData#getLeisureTime()` (getter only, `:466`); a random roll grants 3 minutes
  (`core/colony/CitizenData.java:1655-1670`), only while the entity is alive. A Market hut cannot be a leisure site
  (`core/colony/managers/RegisteredStructureManager.java:336, 359-365`); a decoration controller tagged `leisure` can.
- **No events.** No day, night, leisure or AI-state event (GT00 section 7). Poll `IColony#isDay()` (`api/colony/IColony.java:117`),
  `getDay()` (`:460`, advances only while ACTIVE, `core/colony/Colony.java:651-656`), `ICitizenData#getStatus()` (`:229`),
  `getLeisureTime()`.
- Notes' recommendation: settle citizen trade once a day per colony at dusk; simulate unloaded colonies in aggregate.

## 8. Registering the Market hut

- Registries `minecolonies:buildings` and `minecolonies:jobs` (`apiimp/CommonMinecoloniesAPIImpl.java:56, 58`), filled
  through an own `DeferredRegister` (CF-GT section 11). `BuildingEntry.Builder` (`api/colony/buildings/registry/BuildingEntry.java:55-127`).
- Hut block: `AbstractBlockHut` (`api/blocks/AbstractBlockHut.java:59`), override `getRegistryName()` (default
  `minecolonies:<hut>`, `api/blocks/AbstractColonyBlock.java:289-291`). The shared block entity type takes only
  MineColonies' huts (`apiimp/initializer/TileEntityInitializer.java:23`), so register an own type with
  `TileEntityColonyBuilding(BlockEntityType, BlockPos, BlockState)` (`core/tileentities/TileEntityColonyBuilding.java:138`, core class).
- Worker: `JobEntry.Builder` (`api/colony/jobs/registry/JobEntry.java:44-80`), `WorkerBuildingModule`
  (`core/colony/buildings/modules/WorkerBuildingModule.java:68-73`); hiring needs `canAssignCitizens()`
  (`api/colony/buildings/IBuilding.java:466-469`).
- **Precedent:** Colony Freight's Depot and Freight Dock (`CF: src/main/java/com/aexm/colonyfreight/building/FreightBuildings.java:35-75`;
  pack `CF: src/main/resources/blueprints/colonyfreight/freight/pack.json`); Colony Nations' council jobs
  (`CN: council/CouncilJobs.java:38-66, 132-160`). Unknown buildings and jobs are skipped on removal
  (`core/colony/buildings/registry/BuildingDataManager.java:66-77`).
- **Blueprints per style:** the build tool stores pack and path on the hut (`api/blocks/AbstractBlockHut.java:103-122`) and
  every upgrade reuses them (`core/colony/workorders/WorkOrderBuilding.java:65-68`), so a Market in each faction style
  needs a Market set in each style. MineColonies' 23 packs have none. Without a stored path an addon hut gets
  `"null1.blueprint"` (`core/colony/buildings/AbstractSchematicProvider.java:227-230`). Addon-jar packs loading in game is
  `UNVERIFIED` (CF `docs/05-blueprints.md`).
- **Name clash:** no MineColonies id is merchant, market, trader or treasury, but **`minecolonies:mint` is a crop block**
  (`core/blocks/MinecoloniesCropBlock.java:64`; `apiimp/initializer/ModBlocksInitializer.java:144`), which clashes with
  the spec's "Mint" in the UI and JEI. In this repo: `CN: trade/Market.java`, `merchant_republic`, institution `mint`.

## 9. Colony Nations today: the money map

"Abstract" = a number in the save; "physical" = item stacks.

**Balances**
- Faction treasury `J/nation/Nation.java:31-32`, only key `"currency"` (`J/government/Treasury.java:16`, `J/event/Events.java:68`); starts at 0; not null-repaired (`J/persist/WorldStateJson.java:172-185`).
- Town purse `J/settlement/Settlement.java:106-107` (`purse`, -1 = unset; `purseDay`); `Treasury` uses only the capital's.
- Player dues `J/government/GovState.java:85` `ransomDue`, `:132` `tributeDue` (paid as PAY caravans); janissary arrears `:107`.
- Goods `J/settlement/Settlement.java:41` `stock`; 6 resources (`J/settlement/Resource.java:6-13`); 1 unit = 16 items; cap `J/sim/Economy.java:105-108`.
- Caravans `J/trade/Caravan.java:46-75` (abstract while travelling). Player money: inventory and warehouse racks (physical).
- `J/settlement/HandOff.java:18-20`: stockpiles are never written into warehouses. **AI towns never hold physical emeralds.**

**The Treasury facade** (`J/government/Treasury.java`): `funds` `:23-32` = max(0, treasury) + AI capital purse (it
calls `Market.purse`, which credits income lazily: a read that writes); `income` `:35-41`; `spend` `:44-67` takes the
treasury, then the purse (AI only), never negative. A player faction has only the abstract treasury.

**Every flow** (F = faucet from nothing, S = sink, M = move, C = abstract <-> physical)

| # | Flow | path:line | Type and note |
|---|---|---|---|
| 1 | Purse regeneration | `J/trade/Market.java:39-42, 153-182` | **F**: lazy; starts cap/2; +1 + 0.25 × pop a day to cap 32 + 4 × pop (`:172-179`) |
| 2 | Player buys (remote) | `J/core/TradeService.java:378-410`, pay `:850-870` | M, C: inventory then warehouse -> purse (may pass cap); extract unchecked `:867` |
| 3 | Player sells (remote) | `J/core/TradeService.java:412-456`, give `:884-900` | M, C: purse -> inventory at once; town carries caravan risk |
| 4 | In-person trade | `J/core/TradeService.java:461-505` | M, C |
| 5 | Contract BUY delivery | `J/core/TradeService.java:588-610` | M, C: daily, warehouse emeralds -> purse |
| 6 | Contract SELL delivery | `J/core/TradeService.java:611-644` | M, C: purse -> PAY caravan -> warehouse |
| 7 | Caravan arrival | `J/core/TradeService.java:673-783`; ground drop `:786-807` | M: racks; after 10 days dropped at the Town Hall (`level.getChunkAt` `:794`) |
| 8 | Caravan lost | `J/trade/Caravans.java:59-67, 155-157`; `TradeService.java:677-696` | **S**: risk 0.02 per 1000 blocks (`J/config/NationsConfig.java:332`); PAY risk 0 |
| 9 | Caravan intercepted | `J/war/Wars.java:1536-1582` | **S**: interceptor gets +3 war score only; PAY to the player interceptable within 600 (`:1563`; `NationsConfig.java:457`); wars before trade (`J/core/NationsService.java:385-386`) |
| 10 | Arrival, no colony | `J/core/TradeService.java:723-728` | **S** |
| 11 | Gifts | `J/core/DiplomacyService.java:539-561` (8/24/64 `:78`) | **S**: opinion only |
| 12 | Supply quest reward | `J/core/TalkService.java:691-732`; `J/quest/Quests.java:109` | **F**: purse not debited; stock uncapped (`:166-170`) |
| 13 | Tribute quest | `J/quest/Quests.java:76-84, 156-160` | **S** |
| 14 | Event "give" | `J/event/Events.java:763-771, 1042-1054`; `J/core/EventService.java:671-713` | M + **S** of what passes the purse cap (`:1052`); `town == null` credits nobody (`:766`) |
| 15 | Event "receive" | `J/event/Events.java:772-789, 1057-1069`; `J/core/EventService.java:740-746` | M + **F** of any shortfall (purse clamped at 0, full PAY caravan) |
| 16 | Captive ransom | `J/war/Captives.java:376-406` (12 each `:53`) | M via `Treasury.spend` (`:391`); **S** if a player holder has no government (`:396`) |
| 17 | Dues to players | `J/core/GovernmentService.java:316-357` | M, C: PAY caravan to the capital warehouse; waits without a real colony (`:325-327`) |
| 18 | Tribute and vassal treaties | `J/diplomacy/Subordination.java:304-333` | M: min(max, share × funds) every 30 days (`D/treaties/tribute_treaty.json`, `vassal_treaty.json`) |
| 19 | Bandwagon tribute | `J/power/strategy/StrategyEffects.java:232-252` | M: AI to AI, 0.05 × funds max 20 |
| 20 | Armament upkeep | `J/power/strategy/StrategyEffects.java:205-214` | **S**: 0.2 × armament × max(1, holdings) |
| 21 | Peace term `tribute` | `J/war/Wars.java:1184-1196` | M: 20% of loser treasury, **bypasses Treasury**; `reparations` moves stock (`:1197-1211`) |
| 22 | Jizya | `J/government/Sultanate.java:144-157, 234` | **F**: pop × 0.3 × 0.25 × 0.15 a day (`:45-47`) |
| 23 | Janissary pay, donative, revolt | `J/government/Sultanate.java:250-254, 357-372, 375-387` | **S** |
| 24 | Metics tax | `J/government/Institutions.java:488-496` | **F**: 0.002 × pop (`:130`) |
| 25 | Hired companies | `J/government/Institutions.java:481-487` | **S**: 0.5 a day at war (`:138`) |
| 26 | Feud compensation | `J/government/Institutions.java:607-631` | M: 10 (`:152`) |
| 27 | Cattle raid, famine relief | `J/government/Institutions.java:595-601, 634-671` | M of food (raid uncapped `:665`) |
| 28 | Joint projects | `J/core/ProjectService.java:436-486, 504-534, 659-695` | M of **goods only**; FUND lost = S |
| 29 | Production, consumption | `J/sim/Economy.java:141-171` | F/S of goods; clamp at cap destroys overflow (`:163`) |
| 30 | Admin `trade purse` | `J/command/NationsCommands.java:151, 694-706` | F/S (op) |
| 31 | BoP FUNDS / INCOME (D-P9) | `J/power/PowerSources.java:115-117`; `J/power/PowerRecord.java:122-145` | read only, but realizes purse income |
| 32 | Outposts | fee: `J/outpost/Outposts.java:457, 508`, op command only (`J/command/OutpostCommands.java:127-139`); plans `docs/outposts/design.md:199-203`, D-O25 `docs/outposts/risks-and-questions.md:108-110` | **S**: AI fee live since 1a (for example 82); upkeep 0.5 a day and player emerald payments planned |

**Prices:** `J/trade/Prices.java:12-90` (market 0.5 to 2.0, relation 0.90 to 1.40, sell = buy × 0.8 `:24`);
`D/trade_goods/*.json` (30, generated `TG/gen_content.py:843-845`), **no emerald entry**. Market values any 16 items as 1
unit; Projects value by price (`J/project/Projects.java:84-91, 175-183`): two valuations.

**Chunk loads:** `WarehouseStore.of` (`J/core/WarehouseStore.java:55`) on every trade, daily contract, arrival, weekly
project upkeep, event and Town Hall view (`J/core/EventService.java:662, 675`; `J/core/TradeViews.java:125, 269`), plus
`TradeService.java:794`. No ticket kept.

**Player side:** the abstract treasury is never shown; it fills only from peace `tribute` and tribute to a lord without
government (`J/diplomacy/Subordination.java:323-333`). Payments come from inventory then warehouse (remote buys, events),
inventory only (in person, gifts, quests) or warehouse only (contracts, project upkeep: automatic after a signature).
The panel shows "Treasury: not measured yet" for everyone (`J/core/FactionPanelService.java:470`; `TG/gen_content.py:767`).

**Tax policies:** `light_taxes`, `heavy_taxes` (`TG/policies.py:16, 24-28`; `D/policies/heavy_taxes.json`) change
stability, morale, legitimacy and Influence only (`J/government/GovStats.java:44, 64`; `J/sim/WorldSim.java:60`). **No
emeralds or goods move; real colonies' happiness is untouched.**

**Institutions waiting for 06** (status `("waits","06")` in `TG/government.py:533-545`; audit `docs/government/institution-audit.md`):

| Institution | Government | Def | Audit | Basis |
|---|---|---|---|---|
| `ration_economy` | pharaonic_throne | `TG/government.py:144` | `:47` | S4 Royal Ontario Museum; Palermo Stone (`docs/government/historical-basis.md:244`) |
| `no_internal_market` | sapa_empire | `:170` | `:55` | S1 Arp, MJE 2022 (`historical-basis.md:292`) |
| `mint` | mining_free_town | `:313` | `:87` | S1 Wikipedia "Kutná Hora" (`:571`) |
| `mine_wages` | mining_free_town | `:315` | `:89` | S5 Bulín 1956 (`:576-578`) |

`T/government/GovernmentContentTest.java:74-103` fails if audit and data disagree. Historical Basis section 17 is taken
(`historical-basis.md:1004`); the next free number is 19. Other hooks: R-F21 (`docs/factions/risks-and-questions.md:30`), D-P9, D-O25.

**Plumbing pointers:** config `J/config/NationsConfig.java:255-717` (sections with `b.push`, `power` `:668-693`);
daily order `J/core/NationsService.java:366-394` (governments `:390`, power `:391`, then `OutpostService.onNewDay` `:392`);
schema 2 (`J/persist/WorldState.java:25`), migrations `WorldStateJson.java:60-74`; data folders `J/data/Content.java:29-33`
and `Builder.add` `:206-323`; generator `TG/gen_content.py:818-830`; validator `tools/validate_data.py:20-32, 652-663`;
API `J/api/INationsApi.java` (no treasury or trade query yet); commands `J/command/NationsCommands.java:190-191`; panel
tabs full at 5 (`J/ui/WindowFactions.java:51`); soak `T/faction/FactionSoakTest.java` runs no trade and reports no money
(`:76-89`); Colony Relations has **no Generous trait** (`CR/api/Trait.java:9-22`).

### Surprises (cite as "ground truth 9.x")

- **9.1** Faucets from nothing: purse regeneration (1), quest rewards (12), event shortfall (15), jizya (22), metics (24).
  The purse refills forever, so supply outgrows sinks unless spending keeps up.
- **9.2** Silent sinks: gifts (11), tribute quests (13), event excess (14), lost and intercepted caravans (8, 9), no
  colony (10), ransom to a player without government (16), AI upkeep and pay (20, 23, 25), the outpost fee (32).
- **9.3** Peace `tribute` bypasses `Treasury` and the purse (21); against a player it takes 20% of about 0.
- **9.4** The player's abstract treasury is hidden and stranded.
- **9.5** `Treasury.funds` writes state, so D-P9 "income" counts purse refill.
- **9.6** Chunk loads on daily paths (`WarehouseStore.java:55`, `TradeService.java:794`) break spec Rule 5.
- **9.7** Ransom and tribute PAY caravans to the player can be intercepted and destroyed (9).
- **9.8** Two incompatible goods valuations.
- **9.9** Unchecked extractions: `TradeService.java:600, 867`; `EventService.java:702-710` takes goods before currency.
- **9.10** `useTradePostCoins` defaults to true though Trade Post is absent (harmless while the coin id is empty).
- **9.11** The faction panel has no free tab.
- **9.12** Direct rack extractions would show as Colony Freight discrepancies; Colony Freight has no reservation API.

## UNVERIFIED and fallbacks

1. Addon-jar blueprint packs load in game. Fallback: paste the Market in code as `Materializer` does; test the pack in game.
2. Adding blueprints to another mod's pack. Fallback: one Colony Nations pack per style.
3. Jobless citizens never dump their inventory. Fallback: per-citizen balances in Colony Nations' save, not items.
4. Right-click hut placement fully blocked in survival. Fallback: decide in the phase that needs it.
5. The `"null1.blueprint"` path. Fallback: always store a pack and path.
6. Leisure frequency (about 120 minutes at home level 1). Fallback: settle trade once a day at dusk.
7. Client recruit dialog after `setRecruitCosts`. Fallback: decide in the phase that needs it.
8. Step 6's name; per-position biome filter. Fallback: decide in the phase that needs it.
9. `c:` tag membership of the 10 biomes. Fallback: no tag; runtime detection.
10. Terralith 2.6.2's data, other biome modifiers, global datapacks. Fallback: runtime detection plus a data list of extra placed features (for example `terralith:mountains/emerald/emerald_geode`).
11. NeoForge generation-settings API names. Fallback: `TerrainProbe`'s verified `getNoiseBiome` + `Holder#tags()` with a configurable biome list.
12. Villager rules in 1.21.1; wandering trader selling only. Fallback: decide in the phase that needs it.
13. Vanilla despawn of ground-dropped caravan goods. Fallback: decide in the phase that needs it.
14. Trade Post API; War 'N Taxes 5.1.2 id, default item, hooks; ids of Caravans, Villager Currency, SDMShop; other addons. Fallback: decide in the phase that needs it.
15. Colony Freight discrepancies from rack extractions in game. Fallback: decide in the phase that needs it.
16. Whether a weaker player can become a tribute payer. Fallback: decide in the phase that needs it.

## Notes on the sources

- The code survey predates Outposts 1a (PR #60); its line numbers in `NationsConfig.java`, `Settlement.java`,
  `NationsService.java`, `NationsCommands.java`, `Content.java`, `gen_content.py`, `validate_data.py` and the Outposts
  docs were re-pinned to `0993bcc`. `WarehouseStore.of` is `:36-63`; `TradeService.currency()` is `:73-85`.
- Flow 32 is no longer only planned: the AI founding fee is code since 1a.
- War 'N Taxes' license disagrees between sources; `docs/00-ground-truth.md:111` also doubts a NeoForge 1.21.1 build that
  `WarAddons.java` and CurseForge confirm.
- The manifest has 390 entries; `CLAUDE.md` says about 378 mods from the same day's audit.
