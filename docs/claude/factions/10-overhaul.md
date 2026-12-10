# Settlement and Diplomacy Overhaul (spec 10): as-built notes

Moved here word for word from `.claude/rules/factions.md` on 2026-12-10 so they are no longer attached to every
session that opens a Colony Nations file. Read this file before you change this module. Add new notes for this
module at the end of this file, oldest first, one bullet per phase or decision.

- Settlement and Diplomacy Overhaul (spec 10, `docs/specs/factions/10_Faction_Settlement_Overhaul_Prompt.md`, Scott
  2026-12-08 07:50Z; cloud thread "Build faction settlement and diplomacy overhaul", branch
  `claude/project-thread-8q7wme`): Civilization / Total War model (regions and provinces, culture borders and buying
  chunks, site tiers and hut caps, Allegiance and Free Cities, Public Order, governors, Provincial Decrees, diplomacy
  with visibility, agendas, grievances, promises, Reliability and a deal screen, minor factions and envoys, Coalition
  Crises, sieges and capture choices). Package `com.aexm.colonynations.overhaul`, config section `overhaul` (one switch
  per system; `regions` off keeps 03's influence model, D-V1). Phase 0 docs `mods-src/colonynations/docs/overhaul/`
  (ground-truth, design sections 0-17, historical-basis = Historical Basis section 22 with sources V1-V89 (withdrawn and deleted by the corrected spec, D-V112),
  risks-and-questions D-V1..D-V18, R-V1..R-V14, Q-V1..Q-V7, roadmap phases 0-8). Scott 2026-12-08 08:38Z: full
  permission (self-merge green PRs) covers spec 10. Scott 08:40Z on the conflicts with his chat rules: D-V17 regions
  replace the expansion border while `overhaul.regions` is on (outposts keep 05's 30 chunks); D-V18 a faction's first
  settlement stays its capital wherever founded and its region becomes its province's capital site; one faction capital
  per faction. Spec 10's timers count game time (D-V15) until Q-L1 is answered. UI pages register in the Realm Ledger
  (spec 09); no new screen or key; no new Mixin (Q-V6).
- Spec 10 Phase 1 part 1 (0.106.0-overhaul1, PR #133, merged 569a718, CI green, 58 of 58 GameTests; overhaul design 1.4): regions and provinces.
  Pure `overhaul/region/` (`RegionGenerator`: parcels of `parcelChunks` 2, one site per `cellChunks` 48 cell by
  suitability, Dijkstra over 03's `TerrainRules.cost` within `maxRegionChunks` 40, islands, provinces of 2 x 2 cells;
  `RegionStore` + `RegionStoreCodec`, ownership `refreshOwnership`); server `overhaul/server/` (`RegionWorker` thread
  "Colony Nations regions", `RegionService` with its own tick listener, `RegionSavedData`
  `colonynations_overhaul_regions` per dimension, `RegionSampling` over `getBaseHeight` and the noise biome). Config in
  its own file `colonynations-overhaul-server.toml` (D-V20). Data `region_gen/` from `tools/textgen/overhaul.py`,
  validator `overhaul_checks`. Events `RegionClaimedEvent`, `ProvinceCompletedEvent`; `api/OverhaulApi`; commands
  `/colonynations overhaul region [x z]`, `perf`. D-V19 (edge rules), D-V21 (generation order), R-V15 (first cell
  cost), R-V16. GameTests `RegionGameTests` (X 700000; vanilla noise generator through `RegionService.testSource`);
  GameTest servers run with `-Dcolonynations.overhaul.autoPlan=false`; `RegionGameTests.pace()` sleeps 25 ms a tick
  while a test waits on the region thread (the GameTest server runs ticks back to back).
- Spec 10 Phase 1 part 2 (0.107.0-overhaul2 provisional; overhaul design 1.5): map lines. Pure `overhaul/map/`
  (`RegionLayer` block of 32 x 32 chunks: entries + run-length chunk list, at most 16 KB / 255 entries;
  `ClientRegionStore`; `RegionLines` colour rules), server `overhaul/server/RegionSync` (own budget D-V22:
  `overhaul.mapSync` 2,048 B/s, 32 KB burst, radius 6 blocks, 4 checks a tick; owners only on 03's palette, names only
  where explored via 03's `ExploredSavedData`, all in `everything`), payload `overhaul/net/RegionLayerPayload` on the
  module's own optional registrar `OverhaulNetwork`, client `overhaul/client/RegionMapClient` + `RegionMapScreen` (F6
  lines and names), client config `colonynations-overhaul-client.toml`. Additive calls in 03's
  `WorldMapTerritoryHighlighter`, `MinimapTerritoryHighlighter` and `ScreenTerritoryMap` (no Mixin changed).
  D-V22, D-V23, R-V17 (Xaero edges on a transparent centre `UNVERIFIED`), R-V18, R-V19 (needs Territory on for names
  and owners). `RegionLayerTest` (7); `RegionGameTests` checks the layer the server would send. The founding guard
  "region already settled" moved to Phase 2 with D-V17.
- Spec 10 Phase 2 part 1 (0.111.0-overhaul3; overhaul design 1.6): where a new settlement may stand.
  Pure `overhaul/region/RegionRules` (verdict UNKNOWN / NO_REGION = caller's old rule; SETTLED; FIRST; ADJACENT;
  OUTPOST; NOT_ADJACENT) and `RegionStore.neighbours`; `RegionService` sets `RegionRules.stores` while `overhaul.regions`
  is on. One branch each in `Founding.joinable`, `ExpansionBorderGuard.refusal` (any real player refused in a settled
  region), `Outposts.check` (border check and its cap skipped in a region; 05's 30 chunks again) and `SiteWatcher`
  (planning square set aside with reason `region`; near-spawn tries its next direction; a rescreen move into another
  settlement's region is not made); `/colonynations overhaul region` says whether you may found there. D-V24 (readings),
  R-V20 (towns planned before their cell is generated), R-V21 (closed).
  `RegionRulesTest` (7); `RegionGameTests` checks the verdicts on the live store.
- Spec 10 Phase 2 part 2 (0.113.0-overhaul4, PR #140, merge 2251727; overhaul design 2.4): culture borders replace 03's influence
  model while `overhaul.regions` and `overhaul.borders.enabled` are on. Additive hook in 03's `TerritoryEngine`
  (`OwnerSource`, `setOwnerSource`; `territory/OwnerWriteJob` copies the source's owners into `TerritoryMap`, no contested
  chunks, D-V30, agreed with the Outposts thread); 03's fields keep running for its terrain cache, `CapitalPath` and the
  outposts' site search. Pure `overhaul/border` (`BorderMap`, `BorderRecord` saved in `WorldState.overhaul.borders`,
  `ChunkSetCodec`, `Culture`, `MigrationRecord`); `overhaul/server/BorderService` (queue in the module's tick budget, the
  move from 03 once per dimension with `TerritoryBackupSavedData` = `colonynations_territory_v1_bak.dat`). Numbers in
  `region_gen/culture.json` (generated by `tools/textgen/overhaul.py`). The GameTest server sets
  `-Dcolonynations.overhaul.cultureBorders=false` (D-V28); `BorderGameTests` (batch `colonynations_borders`) runs borders
  in the nether only. D-V25..30, R-V22..25. `BorderTest` (15), `OwnerWriteJobTest` (2).
- Spec 10 Phase 2 part 3 (0.115.0-overhaul5; overhaul design 2.5): buying chunks. Pure `overhaul/border/Purchase`
  (price = ceil(buyBase x (1 + d/4)^2 x (1 + N/400)), N = every chunk held incl. overflow, D-V31; verdicts no_border,
  not_holder, not_generated, held, other_region, too_far, not_touching), `BorderMap.canBuy/price/buy/offer`,
  `BorderRecord.bought` (never in n). AI: one chunk a day per settlement after its culture day, score > 0.5 and price <
  10% of funds, `Treasury.spend(..., Category.LAND)` (D-V32). Player: Sovereign or Lord (`Outposts.mayCharter`, D-V33),
  `/colonynations overhaul buy` or Realm Ledger page `settlements/settlement` (`overhaul/ledger/SettlementPage`, action
  `buy:<x>:<z>`); emerald items from the inventory, then the capital's treasury storage, all or nothing (D-V34);
  booked by `MoneyLedger.playerSpent` (new; Economy thread approved, with `Category.LAND` and `economy.py` "land").
  Numbers in `region_gen/culture.json`; config `overhaul.borders.buying`. `PurchaseTest` (9); `BorderGameTests` stage
  BUY. R-V26 (AI rarely buys), R-V27.
- Spec 10 Phase 3 part 1 (0.117.0-overhaul6; overhaul design 3.3): site tiers and hut caps. Pure
  `overhaul/tier/SiteTiers` (FACTION_CAPITAL = `Nation.capital`, PROVINCE_CAPITAL = holder of its province's capital
  region, OUTPOST = 05, MINOR otherwise; null without a region), data `settlement_tiers/` (minor 15, others -1;
  `SettlementTierDef`, validator `tier_checks`), `BuildPlanner.siteCap` set by `WorldSim` (AI towns, D-V35), server
  `overhaul/server/TierCapService` for REAL settlements of a player's faction (`PLACE_HUTS` off at the cap and
  remembered in `OverhaulRecord.placeHutsOff`, exactly those back below it, no Officer switch-on, D-V36; one-tick undo of
  a hut above the cap, D-V37; MineColonies events subscribed from `OverhaulModule`'s common setup, `MineColoniesHooks`
  unedited). Config `overhaul.tiers` (`enabled`, `playerSettlementCaps`, `undoExtraHuts`), command `overhaul tier`, a
  line on the Ledger page `settlements/settlement`. `SiteTiersTest` (5); GameTest `TierGameTests` (X 830000, hook
  `SiteTiers.testTiers`, D-V38). R-V28..R-V30. Walls of AI province capitals come after Public Order.
- Spec 10 Phase 3 part 2 (0.118.0-overhaul7; overhaul design 4.3): Allegiance and Free Cities. `overhaul/OverhaulClock`
  (overworld game time / 24000, D-V15), pure `overhaul/order/` (`Allegiance` terms and step, `OrderRecord` in
  `OverhaulRecord.orders`, `OrderDay` once per overhaul day, `FreeCities` form and join rule, `MinorRecord` in
  `OverhaulRecord.minors`), `BorderRecord.lastSurplus`. Minor factions are AI nations with `Nation.minor` (D-V39); they
  found nothing (`Founding.joinable`, `AiSites.Skip.MINOR`, `CapitalKit.applies`, `SiteTiers`). Outposts have no
  Allegiance; a player's colony at 0 rebels unless `playerFreeCities` and the faction's FakePlayer owns it
  (`FreeCities.factionHeld`, D-V40); Free Cities join AI factions only (D-V41); a day run twice counts once (D-V42).
  Server `overhaul/server/OrderService` (REAL colony handed over as `OutpostFates.handOver`; Cession listener sets 40;
  hook `testInputs`). `FactionEvent.FREE_CITY`. Config `overhaul.allegiance`, command `overhaul allegiance`, Ledger line.
  `AllegianceTest` (8); GameTest `AllegianceGameTests` (X 850000). R-V31..R-V35.
- Spec 10 Phase 3 part 3 (0.118.0-overhaul7; overhaul design 5.3): Public Order. Pure `overhaul/order/PublicOrder`
  (terms of 5.1: Hap, Food from CN food days or a player colony's mean saturation, Tax from 06's AI coin tax +
  storehouse shares or the player's wage rate, Gar, Conq, Capt, Rel from 07's conquest risings; Dec and governor 0;
  step 0.2 max 10; m = 1 + min(0, PO)/200; bands below -50; rebellion at -100) and `OrderDay.province` (PO per province
  AND faction, key `dim|province|faction` or `s|id`, D-V43; bands strike the lowest O, D-V46; rebellion once per key per
  `rebellionCooldown` via `OverhaulRecord.orderRebellions`, D-V47; a repeated day skips the pass). `OrderRecord` gains
  `order`, `orderTarget`, `po` (O starts 0, new Free City 0, D-V44). `WorldSim` multiplies simulated production and
  captives' labour by `PublicOrder.outputFactor` (0 while rebelling; core buildings unscaled, D-V45). Server
  `OrderService`: BAND = MineColonies raid under `WarService.launchRaid`'s rules else abstract (defence -10%, stocks
  -2%); hook `testNoRaid`; news `colonynations.overhaul.order.band`. Config `overhaul.order` (`enabled`, `rebelBands`,
  `rebellions`). `PublicOrderTest` (11); GameTest `PublicOrderGameTests` (X 870000). R-V36 (REAL colonies' MineColonies
  output untouched), R-V37, R-V38; R-V34 resolved for simulated towns.
- Spec 10 Phase 3 part 4 (0.120.0-overhaul8; overhaul design 6.3): governors. Data `governor_offices/` (13, from
  `tools/textgen/overhaul.py` `GOVERNOR_OFFICES`, schema, `data/GovernorOfficeDef`, validator `governor_checks`; the Historical Basis
  check and the departure notes were removed by the corrected spec, D-V112). Pure `overhaul/order/Governors` +
  `GovernorRecord` in `OverhaulRecord.governors` keyed `province:<dim|province|faction>` or `settlement:<id>`;
  `OrderRecord.province`/`provinceSeat` written by `Governors.keys`; `Governors.day` runs first in `OrderDay.run` (ends
  GONE/LOST/VACANT, pays `Treasury.upkeep` `Category.UPKEEP`, AI appoints on `Ministries.councilDay`, `aiMax` 2).
  Councillors only (D-V51). Share 1 province / 0.5 settlement, larger applies (D-V53): `Allegiance` +10, `PublicOrder`
  +15 x share, `WorldSim` economy x1.10, growth x1.15, building defence +0.20 (simulated only, R-V39), `Culture`
  culture and temple factors (`BorderService`), 07 devotion +5 (`ReligionDay`, Religion thread's file), seat VACANT via
  `Governors.seatsAway` in 01's `GovernmentDay`. Server `OrderService` holders/news, hook `testStores`; command
  `overhaul governor [appoint|dismiss]` (op 2, R-V41); Ledger settlement line. Config `overhaul.governors`.
  `GovernorsTest` (9); GameTest `GovernorGameTests` (X 880000). D-V49..D-V53, R-V39..R-V41.
- Spec 10 Phase 3 part 5a (0.121.0-overhaul9; overhaul design 3.4): walls of AI capitals in simulated towns. Data
  `settlement_tiers/` `wallMaxLevel` (faction capital 3, province capital 2) and `wallPiecesPerDay` 4 (schema,
  `SettlementTierDef`, validator `tier_checks`). Pure `overhaul/tier/CapitalWalls` (`maxLevel`: AI, not outpost or
  player, Town+, tier data; `plan` = 05's `WallPlanner` on flat ground around a 2 x radius square, gate to the faction
  capital; `decide` = 05's D-O54 with fee x loop/36 via `Category.CONSTRUCTION`; `build` = `WallBuild.simulateDay`
  repeated to the tier's pieces; `rate` = 05's rating; `planBudget` one plan a server tick) + `CapitalWallRecord` in
  `OverhaulRecord.walls`. `WorldSim.catchUp` reads the tier once and adds `CapitalWalls.day` to defence for
  non-outposts. Config `overhaul.tiers.capitalWalls` (set in `TierCapService.tick`). Ledger settlement line and `tier`
  command line (`SettlementPage.wallLine`). Capital transfer: hook `Factions.preferredCapital` (null by default; set to
  `SiteTiers::provinceCapital` in `TierCapService.tick`, cleared in `off`, `clear` and `NationsService.clear`) makes
  `nextCapital` try free held province capitals first (agreed with Capitals and Outposts, D-V57). `CapitalWallsTest`
  (8). D-V54..D-V57, R-V42..R-V44.
- Spec 10 Phase 3 part 5b (same PR and version as 5a; overhaul design 3.5): walls of AI capitals that are real
  colonies. Server `overhaul/server/CapitalWallWorks` (ticked by `RegionService` after `TierCapService` while tiers
  run; cleared in `RegionService.clear`): every 100 ticks per `OverhaulRecord.walls` entry (REAL, AI, colony loaded) a
  simulated plan is planned again on real ground (footprint = buildings' corners + centre, 3 cells pad, square, at most
  40 cells else `KEPT`; one chunk read a tick, planner in 300 us slices; `WallPlace.carry` keeps the level, else the
  simulated plan is kept unpasted), then simulated pieces are pasted one at a time (`CreativeStructureHandler`, loaded
  cells only, 2,400-tick timeout). Copied from 05's `OutpostWalls`/`OutpostWallWorks` at the Outposts thread's wish
  (D-V58; message Outposts before changing `WallSite`/`WallPlace`). GameTest hook `CapitalWallWorks.testOnly`
  (null in play). GameTest `CapitalWallGameTests` (batch `colonynations_capitalwall`, X 890000). D-V58, D-V59,
  R-V45..R-V47 (R-V42 resolved).
- Spec 10 Phase 4 part 1 (0.123.0-overhaul10 provisional; overhaul design 7.1): Provincial Decrees. Data `decrees/` (24:
  the shared six and 18 government decrees, every government at least one; from `tools/textgen/overhaul.py` `DECREES`,
  schema `decree.schema.json`, `data/DecreeDef` in `Content.decrees`, validator `decree_checks`: upkeep and drawback on
  every decree (Rule 9), the source, status and `gameCost` checks were removed by the corrected spec, D-V112). Pure
  `overhaul/decree/Decrees` + `DecreeRecord` in `OverhaulRecord.decrees` (key `<dim|province|faction>#<decree>`,
  `decreeCooldowns`): whole province via `RegionStore.provinceOwner` (`Decrees.Owners`), slots 1 + floor(Authority/34),
  10 Influence, revoke cooldown 10 days, terms copied into the record (D-V61), `Decrees.day` in `OrderDay.run` after the
  governors (ends GONE/GOVERNMENT/LOST/EXPIRED/INFLUENCE; emerald upkeep `Treasury.upkeep` `Category.UPKEEP`; AI issue on
  `Ministries.councilDay`, aiMax 2). Hooks `overhaul/OverhaulHooks` (`taxFactor` in 06's `Taxes.faction` and
  `playerColonies`, coin tax only, D-V63; `priceFactor` in `MarketDay` after `damp`, clamped; `devotion` = governors +
  decrees, called by 07's `ReligionDay`), exactly neutral with no decree; terms in `PublicOrder` (Dec, Hap, Gar, Food
  for real colonies D-V64, `bandChance(po, rebellion)`), `Allegiance` (target, Hap), `WorldSim` (growth, output,
  build, `Decrees.feed`), `BorderService` culture, `CapitalWalls.maxLevel` (`walls_minor`). Server `OrderService`
  (`decreeNews`, `owners`, `decreeTerms`, `decreeUpkeep`), command `overhaul decree [issue|revoke <decree>]`, Ledger
  settlement page Issue/Revoke (D-V62). Config `overhaul.decrees`. `DecreesTest` (13); GameTest `DecreeGameTests`
  (batch `colonynations_decree`, X 900000). D-V60..D-V68, R-V48..R-V51. Part 2: the 15 decrees needing new mechanics.
- Spec 10 Phase 4 part 2 (0.125.0-overhaul11 provisional; overhaul design 7.2): the 15 later decrees (39 in all, every
  government 2 or 3; `afforestation`, `scutage`, `ship_levy`, `reserve_rice`, `open_the_storehouses`,
  `mitma_resettlement`, `cleruchy`, `athenian_standards`, `hosting`, `demand_tribute`, `pledge_an_amt`,
  `lease_the_urbura` (status `thesis`), `war_levy_on_estates`, `border_reise`, `surgun_resettlement`). New keys in
  `Decrees`: `output_wood`/`output_ore` (`WorldSim` adds term x the day's output after the economy, D-V75), `defence`
  (`WorldSim` own defence), `famine`/`famine_from_capital` (`Decrees.feed` -> `relieve`, D-V73), `price` (every resource
  in `OverhaulHooks.priceFactor`, food x `food_price` too, D-V74; `MarketDay` comment updated), `levy` (06's
  `Taxes.townLine` from town purses, D-V70) and `rent` (`Category.TAX`) in `Decrees.income` each day, `pledge`
  (`DecreeRecord.lump`, `Category.OTHER`, repaid by `Treasury.upkeep` on revoke/lapse/expiry/government change, not
  LOST/GONE, D-V71), `plunder` (`Category.PLUNDER`) and `migrate` (simulated towns only, D-V72) once in `Decrees.once`.
  Scopes `_conquered` (`OrderRecord.captured` >= 0) and `_water` (`OrderRecord.water` from `Governors.water`: island or
  fish sum > 0); `Decrees.SCOPES`; targets `largest` (not the faction capital) and `smallest` (simulated). Fleets wait
  for Phase 7 (D-V69). `DecreesPart2Test` (11); no new GameTest. D-V69..D-V75, R-V52..R-V55.
- Spec 10 Phase 5 part 1 (0.129.0-overhaul12; overhaul design 8.8): Reliability, grievances, declared
  friendship and denouncement. Pure `overhaul/diplomacy`: `DiplomacyRules` (static volatile `settings`, off by default;
  hooks `treatyBroken` before 01's counter, `treatyKept`, `warDeclared`, `threat`, `aiHoldsBack`, `refusal`,
  `treatyValue`), `Reliability` (start 60, migrated once from 01's counters, levels oath_breaker..honourable, V_rel 0.3 x
  (R - 50)), `Grievances` + `GrievanceScore` (rules from data `grievance_rules/`, decay 0.98, continuing 0.995,
  third-party FIXED modifier `grievances_seen`, casus belli `grievances` at 60), `Denouncements` + `Denouncement`
  (check verdicts, open borders withdrawn, -20, formal war after 10 days, AI target), `DiplomacyDay` (once per overhaul
  day, catch-up 30), `DiplomacyRecord` in `OverhaulRecord.diplomacy`. 01 edits: `Treaties` (`offered`, hooks),
  `ProposalEvaluator` (reasons UNRELIABLE, NEEDS_FRIENDSHIP, DENOUNCED; `hard`, `overrule`; system treaties skip
  `allowedTreaties`), `Diplomacy.evaluate`/`AiDiplomacy.value` (value term + refusal, never on renewals), `Wars`
  (check "friends", declare, review hold-back, ultimatum/demand threats), `NationsViews`/`DiplomacyService` lists.
  Data: treaty `declared_friendship` (`TreatyDef.system`), casus belli `formal_war` and `grievances` (`war.py`),
  `grievance_rules/` (11; `overhaul.py`), validator `grievance_checks`. Server `overhaul/server/DiplomacyService`
  (ticked from `RegionService` after the clock; `testSettings`; `GrievanceAddedEvent`; chat news), Ledger page
  `diplomacy/leader[/<id>]` (`overhaul/ledger/LeaderPage`, Denounce twice), command `overhaul diplomacy ...`,
  `OverhaulApi` queries, config `[overhaul.diplomacy]`; GameTest server property
  `colonynations.overhaul.diplomacyRules=false`. `OverhaulDiplomacyTest` (8; design 8.4's 42.15 corrected to 42.11);
  GameTest `OverhaulDiplomacyGameTests` (batch `colonynations_odiplomacy`, X 910000). D-V76..D-V88, R-V56..R-V62.
- Spec 10 Phase 5 part 2a (0.131.0-overhaul13; overhaul design 8.9): visibility levels and leader agendas. Pure
  `overhaul/diplomacy/Visibility` (static volatile `settings`, levels 0..4 per pair both ways, `intel`/`intelFor` feed
  04's band through `ThreatDay` and the new `Perception.level(def, Intel base, treaties, spy)`; `exchange` delegation 5 /
  embassy 15 (Envoy Hall both sides, `DiplomacyRecord.envoyHalls` counted by the server), AI answers by opinion, AI pays
  `Category.GIFT`, a player a due; `expel` from denouncements and war; `day`, `aiExchange` on review days, AI with AI
  only) and `Agendas` (public by 02 goal, hidden drawn from `leaderSeed` weighted by traits; 18 conditions +
  `treaty:<id>`; FIXED modifier `colonynations.overhaul.agenda.modifier.<agenda>|<leader>` +-0.5 a day to +-15;
  `knows` = own, embassy, or `DiplomacyRecord.revealed` while the same leader rules; gossip to 04 allies). Data
  `agendas/` (21, `overhaul.py`, schema `agenda.schema.json`, `data/AgendaDef`, validator `agenda_checks`). Config
  `[overhaul.diplomacy]` visibility, agendas, delegationCost, embassyCost, gossipChance, aiExchanges; GameTest hook
  `DiplomacyService.testVisibility`. Leader page: level line, exchange buttons, "not seen" below Delegation, agenda
  rows. Commands `diplomacy visibility|exchange|agendas`; API `OverhaulApi.visibility`, `agendas`. `OverhaulVisibilityTest`
  (10); GameTest `OverhaulVisibilityGameTests` (batch `colonynations_ovisibility`, X 920000). D-V89..D-V98, R-V63..R-V66.
- Spec 10 Phase 5 part 2b (0.133.0-overhaul14; overhaul design 8.10): promises. Pure `overhaul/diplomacy/Promises`
  + saved `Promise` (`DiplomacyRecord.promises`, `requests`, `asked`): kinds border (no new settlement/outpost within 32
  chunks of the asker's border: 03's map via `Pressure.owners`, else settlements within 32 x 16 + radius), missionaries
  (07's missions recalled, none sent), outpost (named outpost given up within 20 days). AI answers at once (grudge 40,
  opinion 25/40, BoP lead 10/20); a player's faction answers on the leader page within 5 days, silence refuses; one
  request per pair in 30 days. Refused: grievance `refused_promise` 10. Broken (player only; AI keeps them through
  `Founding.joinable`, `Outposts.check` failure `PROMISE`, `Missions.targets`, outpost abandoned with reason "promise"):
  grievance 25, Reliability -10, 01 casus belli `broken_promise` (war.py), `api/event/PromiseBrokenEvent`. Kept: +2. War
  lapses. AI requests on review day offset 7. Config `[overhaul.diplomacy]` `promises`, `promiseDays` 60, `aiPromises`;
  hook `DiplomacyService.testPromises`. Leader page rows and actions `ask_<kind>`, `promise_yes`, `promise_no`; commands
  `diplomacy promise|answer|promises`; `OverhaulApi.promises`. D-V99..D-V105, R-V67..R-V70. `OverhaulPromisesTest` (9),
  GameTest `OverhaulPromiseGameTests` (batch `colonynations_opromise`, X 930000).
- Spec 10 Phase 5 part 3a (0.135.0-overhaul15; overhaul design 8.11): the deal screen. Pure `overhaul/diplomacy/Deals`:
  U' = U (01's `Diplomacy.evaluate`, already with part 1's terms and the agenda opinions) + emeralds x v (config
  `emeraldUtility` 0.25, D-V106: from 01's gift rule, the valuation table has no utility scale); W = clamp(50 + 2.5 U',
  0, 100); terms TERMS, RELATION (agenda share 0.25 taken out), AGENDA, SECRET, NEEDS, RISK, BAR, RELIABILITY,
  GRIEVANCE, PAYMENT, OTHER (`colonynations.overhaul.deal.term.<id>`). Soft refusal -> COUNTER asking payment +
  ceil(-U'/v) when <= `maxPayment` 100 and within means (AI funds; a player's faction owes a due, so only with
  `EconomySettings.enabled`); saved `DiplomacyRecord.counters`, no cooldown, `counterDays` 10, re-judged on accept,
  pruned in `DiplomacyDay`. Signing: `Treasury.pay` proposer -> `Account.faction(ai)`, Category GIFT (`Deals.signed`).
  01 hooks: `Diplomacy.propose(..., payment)`, `AiDiplomacy.decide` (`Deals.aiOffer`: <= half own gain, <= quarter of
  funds), core `DiplomacyService.proposeDeal` (envoy with `Envoy.amount`), `acceptCounter`, `arrive` now public,
  `answerText` counter line. Realm Ledger page `diplomacy/deal/<fid>[.<treaty>]` (`overhaul/ledger/DealPage`, linked
  from the leader page): bars, reasons, actions `propose_<treaty>_<pay>` (0 or 5/10/25/50/100) and `accept_<treaty>`,
  Sovereign or Lord; 01's `proposalPreview` and insight decide what shows. Commands `diplomacy deal|counters`. Config
  `[overhaul.diplomacy]` `deals`, `emeraldUtility`, `maxPayment`, `aiPayments`, `counterDays`; hook
  `DiplomacyService.testDeals`. D-V106..D-V111, R-V71..R-V73 (R-V9 resolved). `OverhaulDealsTest` (7), GameTest
  `OverhaulDealGameTests` (batch `colonynations_odeal`, X 940000).
- Spec 10 corrected spec (0.137.0-overhaul16; overhaul design 0.1): Scott replaced spec 10 on 2026-12-08 17:36Z. The module
  is exempt from Rule 1 (no Historical Basis citations or `UNVERIFIED` history labels, no presentation limits; adults-only
  romance stays). Removed: `docs/overhaul/historical-basis.md` (government file section 22 withdrawn), decree
  `sources`/`status`/`gameCost` and their notes, governor `departure`/`sources` and notes, the validator's Rule 1 checks,
  the governor departure chat line. Phase 7 capture rules changed (design 12): Raze kills by default (`razeOutcome`
  casualties or refugees), Sack kills part (Raiding and Tribute goal or `canSack`), Loot/Sack/Subjugate take captives,
  Liberate frees them. `OverhaulClock` now counts day time (Scott's Q-L1 answer: a slept night is a day; D-V113, R-V74,
  R-V14 closed). Repo spec copy `docs/specs/factions/10_...` replaced with the corrected one. D-V112, D-V113.
- Spec 10 Phase 5 part 3b1 (0.139.0-overhaul17 provisional; overhaul design 8.12, D-V114..D-V117, R-V75, R-V76):
  treaty `military_access` (content.py, schema system enum, validator; outposts `treatiesAllow`), names "Defensive
  Alliance"/"Military Alliance" (ids unchanged). Pure `overhaul/diplomacy/Alliances` (config
  `overhaul.diplomacy.militaryAccess`/`allianceTypes`, static `settings`, off = neutral): `grantsAccess` (access treaty,
  alliance, vassal treaty for the lord), `accessReach` (05 `Staging.reach`), bonds in `DiplomacyRecord.bonds` (levels at
  30/90 days; AI type by goal; player picks on the leader page, restart at 1), hooks `TradeService` (economic),
  `Network.day` knowledge (research), `OverhaulHooks.devotion` + Agendas/Promises missionaries (religious), `Wars.side`
  (military). Command `diplomacy alliance`. `OverhaulAlliancesTest` (9); pure suite 1,114 of 1,114.
- Spec 10 Phase 5 part 3b2 (0.140.0-overhaul18 provisional; overhaul design 8.13, D-V118..D-V120, R-V77, R-V78):
  pure `overhaul/diplomacy/Pacts` (config `overhaul.diplomacy.clientRelations`/`warCoordination`/`recurringPayments`,
  static `settings`, off = neutral): `clients` (vassal client takes 0.5 of its lord's opinion of met factions, fixed
  modifier `colonynations.overhaul.modifier.master`), help requests in `DiplomacyRecord.help` (`ask`, AI allies answer
  at once; `engagement` called by `Wars.engage` adds the other half of accepted allies' strength once and names the
  siege target via `Pacts.target`; spent requests kept 10 days; losing AI sides ask in `Pacts.day`), recurring plans in
  `DiplomacyRecord.plans` (`Deals.installments`, `Diplomacy.propose(..., payment, installments)`, `Envoy.installments`,
  deal page "<pay>r" rows; paid by `Treasury.pay` GIFT every 10 days, ends with the treaty). Leader page plan and help
  rows; commands `diplomacy deal ... recurring`, `plans`, `request`. `OverhaulPactsTest` (12).
- Spec 10 Phase 5 part 3c (0.141.0-overhaul19 provisional; overhaul design 8.14, D-V121..D-V124, R-V79, R-V80, Q-V8):
  pure `overhaul/diplomacy/Confederation` (config `overhaul.diplomacy.confederation`/`confederationRule`/
  `confederationChance`): `check` (AI only, not minor, culture group via new optional `CultureDef.group` or government,
  alliance or larger's vassal treaty >= 90 days, Friendly both ways, peace, no third lord, smaller <= half the people),
  `merge` (treaties end or pass, `Factions.moveSettlement` for each settlement, captives, treasury, `checkCapitals` ends
  the smaller; changes via `drain()`, posted by overhaul server `DiplomacyService.postMerged`, which hands REAL colonies
  over with `OrderService.handOver`), `day` every 30 days. Command `diplomacy confederate <a> <b> [now]`.
  `OverhaulConfederationTest` (8).
- Spec 10 Phase 5 part 3d (0.143.0-overhaul20 provisional; overhaul design 8.15, D-V125..D-V127, R-V81, R-V82; Scott
  answered Q-V8 "Yes, let my faction absorb them", 2026-12-08): `Confederation.check(state, content, player, ai, day)`
  -> `checkPlayer` (no kin rule, the AI's standing toward the player, `refuse.player_off`/`player_standing`; people of
  a player's real colonies through hook `Confederation.livePeople`); `merge` into a player's faction calls `own`: real
  colonies and outposts `playerOwned` + `ownerUuid` Sovereign at once, towns without a colony wait in
  `DiplomacyRecord.absorbed` until `Confederation.settle` (server `DiplomacyService.settleAbsorbed`, every tick while
  the list is not empty). Server hand-over: `OutpostFates.handOver` for outposts, else `OrderService.handOver`. Leader
  page "Absorb" + confirm, Sovereign only. Config `overhaul.diplomacy.confederationPlayer` (true).
  `OverhaulAbsorbTest` (6).
- Spec 10 Phase 6 part 1 (0.144.0-overhaul21 provisional; overhaul design 9.5, D-V128..D-V130, R-V83, R-V84): data
  `minor_factions/` (5 templates: government, weight, small and large bonus, resource, tiers; `data/MinorFactionDef`,
  `Content.minorFactions`, schema, validator `minor_faction_checks`). Pure `overhaul/order/MinorFactions`: `chosen`
  (floorMod(roll(seed, region), minorPerRegions) == 0), `minorSite` (in a province, not its capital site, neutral),
  `found` (ABSTRACT town + minor AI faction, `MinorRecord.origin` `world`). `worldgen/SiteWatcher.planMinors` plans
  them through the usual checks under keys `minor|<dim>|<region>` (`MinorFactions.KEY`); `plan()` calls
  `MinorFactions.found` for those keys. `FreeCities.government` draws from `MinorFactions.governments`;
  `FreeCities.joinDay` never moves a world minor. Config `overhaul.minors.worldMinors` (true), `minorPerRegions` (6).
  Command `/colonynations overhaul minors`. `OverhaulMinorFactionsTest` (7). Part 2: envoys, suzerains, levies; part 3:
  Coalition Crises.
- Spec 10 Phase 6 part 2 (0.145.0-overhaul22 provisional; overhaul design 9.6, D-V131..D-V134, R-V85, R-V86): pure
  `overhaul/order/MinorEnvoys` (tokens floor(Influence/25) every 10 overhaul days, cap 8 unplaced, in
  `OverhaulRecord.envoyTokens`; `send`/`check`/`recall`; envoys in `MinorRecord.envoys`; +5 opinion modifier
  `colonynations.overhaul.envoy.modifier`; `suzerain` = most and >= 3, ties keep the current; `levy` 1 guard per 3
  people, max 4, 8 emeralds each via `Treasury.pay` MERCENARIES, 10 days, every 30; `levyStrength` added in
  `Wars.engage` then `levyUsed`; `aiPlace`/`aiScore`). Runs at the end of `DiplomacyDay.run`. Leader page rows and
  actions `envoy_send`, `envoy_levy`. Config `overhaul.minors.envoys|aiEnvoys|levies`; GameTest hook
  `DiplomacyService.testEnvoys`. Command `overhaul minors envoy|levy <faction> <minor>`. `OverhaulEnvoysTest` (7),
  GameTest `OverhaulEnvoyGameTests` (X 950000).
- Spec 10 Phase 6 part 3 (0.146.0-overhaul23 provisional; overhaul design 9.7, D-V135..D-V137, R-V87): `MinorEnvoys.apply`
  rewrites `GovState.envoys` (new 01 field, like `GovState.capital`; read in `GovStats.target`/`influencePerDay` and
  `Wars.factor` "warStrength"; "defense" in `Wars.engage` for the defender; "emeralds" paid on grant days, TRADE) and
  `OverhaulRecord.envoyCulture` (added in `BorderService.culture`). `tradeFactor` (x0.95 at 1 envoy, x(1-v) per
  "prices") and `ownResource` (suzerain) used in `TradeService.terms`/`personTerms`; `Market.Terms` gained component
  `own` (old constructors keep null; `withOwn`). Leader page rows `envoy_offers`, `envoy_yours`.
  `OverhaulEnvoyBonusTest` (5).
- Spec 10 Phase 6 part 4 (0.147.0-overhaul24 provisional; overhaul design 10.3, D-V138..D-V140, R-V88/89): Coalition
  Crises. Data `crises/` (4), pure `overhaul/diplomacy/Crises` + `Crisis` (`DiplomacyRecord.crises`, `crisisWatch`,
  `crisisSeq`, transient `crisisNews`), run by `DiplomacyDay` after envoys; `Crises.razed` is Phase 7's hook. Ledger
  page `diplomacy/crises` (`CrisisPage`, actions `join_|support_|out_<id>`), API `CrisisStartedEvent`,
  `CrisisResolvedEvent`, config `overhaul.crises.enabled|maxCrises`, hook `DiplomacyService.testCrises`, commands
  `overhaul crises [start <trigger> <target> [victim]]`. `OverhaulCrisesTest` (8), GameTest `OverhaulCrisisGameTests`
  (X 960000). Phase 6 complete.
- Spec 10 Phase 7 part 1 (0.148.0-overhaul25 provisional; overhaul design 11.3, D-V141..D-V144, R-V90/91): siege camps
  between AI factions, pure `overhaul/siege/SiegeCamps` + `SiegeRecord` in `OverhaulRecord.sieges`. Hooks in `war/Wars`:
  `engage` (target may be null'd by `SiegeCamps.assault` -> field battle; `campOrTarget` keeps the camp's town),
  `day` (`SiegeCamps.prune`, then per running war `SiegeCamps.day` before the engagement; surrendered towns go through
  new package-private `siegeWon(..., "siege_surrendered")`, which a won assault also uses). Config `[overhaul.sieges]`
  enabled/lapseDays via `OverhaulConfig.siegeSettings` (off on GameTest servers), set each tick in
  `DiplomacyService.tick` (GameTest hook `testSieges`). Command `overhaul sieges`. `war/OverhaulSiegesTest` (8),
  GameTests `OverhaulSiegeGameTests` (X 970000, next 980000).
- Spec 10 Phase 7 part 2a (0.149.0-overhaul26 provisional; overhaul design 12.1, D-V145..D-V150, R-V92/93): capture
  choices for AI captures. Data `capture_options/` (`CaptureOptionDef`, `Content.captureOptions`, validator
  `capture_checks`), pure `overhaul/capture/Captures` (refusal, weight, choose, apply, refugees, share). Hook in
  `Wars.siegeWon`: after `Cession.capture`, AI vs AI only, `Captures.choose`; 01's `Captives.take` only if
  `takesCaptives`; `Captures.apply` after the log line. `OrderRecord.harm` + `PublicOrder.harm` (timed O term),
  grievance rule `sack`. Config `[overhaul.capture]` enabled/razeOutcome/razePlayerColonies,
  `DiplomacyService.testCapture`; command `overhaul capture`. `OverhaulCaptureTest` (8), GameTests
  `OverhaulCaptureGameTests` (X 980000; next 990000).
- Spec 10 Phase 7 part 2b (0.151.0-overhaul27 provisional; overhaul design 12.2, D-V151..D-V153, R-V94/95): Liberate
  (`OverhaulRecord.origins` filled by `Captures.noteOrigins` in `Wars.day`; restores the ended founder, `Captures.drain()`
  posted in `WarService.announce`) and Subjugate (`OverhaulRecord.subjugations`; `Wars.day` makes the `vassal_treaty`
  peace). `Wars.siegeWon` public. `OverhaulRecord.razedBy` + `Captures.razedBy` for 08's loss cause (Capitals maps it).
  GameTest `lootSackAndSubjugateTakeCaptivesLiberateFreesThem` (ids cncc_*).
- Spec 10 Phase 7 part 2c (same PR as 2b; overhaul design 12.3, D-V154/155, R-V96): Sack/Raze/Liberate of REAL AI
- Spec 10 Phase 7 part 3 (0.152.0-overhaul28 provisional; overhaul design 12.4, D-V156..160, R-V97..99): AI sieges of player colonies (SiegeCamps.besiegeColony, nearest colony only; config overhaul sieges.playerColonies, indemnity 0.2) end in the surrender term Wars.surrendered (Kind SURRENDERED: indemnity = 30-day income x indemnity paid as REPARATIONS due, town held by the AI); player's capture choice (CaptureChoice in OverhaulRecord.choices, Captures.offer/decide/expire, Occupy after capture.decideDays 3; no captives for players) on Ledger page war/captures (CapturePage), sieges page war/sieges + tracker kind siege (SiegePage, cover lines in TownHallPages.war); DiplomacyService.tellSieges raises one CRITICAL alert per camp (SiegeRecord.told). Tests OverhaulPlayerSiegeTest (5), GameTest OverhaulPlayerSiegeGameTests X 1,020,000 (next 1,030,000).
- Spec 10 Phase 8 part 1 (no version change; overhaul design 18, D-V161 Grand Council skipped by Scott, R-V100, R-V101): `faction/OverhaulSoakTest` (12 AI factions, 6 minors, 200 days x 3 seeds, determinism) runs `OrderDay.run` + `DiplomacyDay.run` on `FactionSoakTest` through the new `FactionSoakTest.Layer` hook (null by default; the layer's factions join `ids`). Results: 0 crises, 0 Free Cities (lowest non-capital Allegiance 55.6; break-away at 0), 3-4 promise asks a run, 0-5 wars, worst spec 10 day 12.7 ms, money conserved.
- Spec 10 Phase 8 part 2 (no version change; overhaul design 18.2): `OverhaulSoakTest#twoHundredDaysWithRegionsAndProvinces` with a synthetic region grid (`OverhaulSoakTest.grid`, 1,196 regions, 299 provinces; region site = absolute chunk of the cell centre) set as `RegionRules.stores`; ownership refreshed daily. Factions grew 1-4 regions in 200 days (the soak's random founding rarely lands next to a held region), 0 provinces whole, 0 Free Cities; worst day 14.1 ms.
- Spec 10 Phase 8 part 3 (0.153.0-overhaul29; overhaul design 14.4, D-V162): public API completed: `api/OverhaulOrders` (pure: `AllegianceInfo`, `OrderInfo` from a WorldState) behind `OverhaulApi.allegiance/publicOrder`; events `AllegianceCollapsedEvent` (OrderService FREE_CITY), `DecreeIssuedEvent` (OrderService.decreeNews, key split "dim|province|faction"), `SettlementCapturedEvent` (`Captures.apply` queues `Captured`, max 256, `DiplomacyService.postCaptures` posts). Registration calls not built (datapack). Completion report `docs/overhaul/completion-report.md`.
- Spec 10 Phase 8 part 4 (0.155.0-overhaul30 provisional; overhaul design 1.7, 18.3, D-V163, D-V164, R-V102..R-V104): after Scott's in-game soak (2026-12-09: 51 one-town factions, borders never started). Pure `overhaul/region/Expansion` (due every `intervalDays` 10 staggered by id; best neutral neighbour region by suit, distance, id; not minor-reserved, not promise-forbidden; `expands`, `mayStill`), `Founding.foundFor` (faction's culture, joins without the roll), `SiteWatcher.planExpansion` (keys `x:<dim>|<region>|<faction>`, requests the site's cell via `RegionService.request`, waits 48,000 ticks; `consider` uses `minDistance` 200 for these keys; `found` rejects "faction" when `mayStill` fails). Config `overhaul.expansion` (enabled, intervalDays, minDistance; off when regions off or autoPlan false). `BorderService.migrate` waits at most `overhaul.borders.migrateWaitDays` 1 (`MigrationRecord.waitOver`). `ExpansionTest` (8).
  colonies. `Captures.realHands` (set by `DiplomacyService.tick`), `changesColony`, `RealJob` + `drainReal()`;
  `DiplomacyService.postCaptures(svc)` (from `WarService.announce`) posts `Captures.drain()`, hands liberated REAL
  colonies over (`handOver`), runs `overhaul/server/CaptureColonies` (kill = removeCivilian; raze = moveSettlers to real
  receivers + `Removal.emptyOut`, colony kept). GameTest `OverhaulRealCaptureGameTests` (X 1,010,000; next free 1,020,000).
