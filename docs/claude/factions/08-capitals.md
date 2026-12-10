# Capital Settlements (spec 08): as-built notes

Moved here word for word from `.claude/rules/factions.md` on 2026-12-10 so they are no longer attached to every
session that opens a Colony Nations file. Read this file before you change this module. Add new notes for this
module at the end of this file, oldest first, one bullet per phase or decision.

- Capital Settlements (spec 08) Phase 0 (docs only, version unchanged; cloud thread "Build Capital Settlements faction
  module", branch `claude/project-thread-votj4i`): `mods-src/colonynations/docs/capitals/` (ground-truth at MineColonies
  1.1.1420 / Structurize 1.0.840: addon huts and jobs through `BuildingEntry`/`JobEntry`, capital-only placement through
  the hut block's own `canPlaceAt` (MineColonies' one-Town-Hall mechanism), no Mixin needed for any question, no
  world-generation step (sites are founded as players explore, about 27% of joiners out-tier their capital today);
  design with designation, transfer order, shock bands, six capital huts, 15 core buildings with formulas and worked
  examples, the generation pipeline (offline Python first, runtime Java last); roadmap 0-7; decisions D-C1..D-C24,
  questions Q-C1..Q-C8, risks R-C1..R-C39) and Historical Basis section 21 in its own file
  `docs/capitals/historical-basis.md` (13 governments, C1-C247; stub `basis-capitals` in the government file). Sources
  corrected the spec: Embassy becomes the Envoy Hall (no model kept resident embassies), Old Kingdom Egypt and Classical
  Athens lose the Observatory (no evidence in period), Mining Free Town's Master Craft Quarter becomes a Monument
  Complex, Jarldom's and the Military Order's Arsenal has no shipyard, 12 sourced unlocks added (5-7 per government).
  Agreed with Religion: the Great Temple extends its temple building and clergy job. Next: Phase 1 (designation and
  transfer).
- Capital Settlements (spec 08) Phase 1 part 1 (0.45.0-capitals1; capitals design section 15.1): pure `capital/`
  (`CapitalRecord` version 1 in `WorldState.capitals`, schema stays 2; `Capitals`: transfer order tier, population,
  connectivity, cost distance among tied candidates, founding day, id, outposts last; founding invariant clamps a joiner
  to its capital in `Founding.found`; `city` template guard; selection window, player factions one change for 30 days;
  loss causes DESTROYED/ABANDONED/CAPTURED/LEFT; shock -15 L / -10 S times the government's band; growth x1.25 for a
  simulated capital). `core/CapitalService` (cost hook over `Outposts.pathCost`, dawn sync of player settlements from
  their colonies, records, succession on an AI capital captured, news). `Factions.nextCapital` uses the new order (agreed
  with Outposts). Field `capitalLoss {band, basis, fit}` in every government (`tools/textgen/capitals.py`), validator
  `capital_checks` (anchor `basis-capitals-shock` HB 21.14). Config section `capitals` (also `syncPlayerSettlements`).
  `/colonynations capital info|set|select|confirm`; API `capital`, `capitalInfo`; events `CapitalDesignatedEvent`,
  `CapitalLostEvent`, `CapitalTransferredEvent`. Tests `CapitalsTest` (15), pure suite 581/581 after merging main (Outposts 2a, Religion 2a); GameTests
  `CapitalGameTests` (batch `colonynations_capital`, X 296000 Z 60000). New D-C25, D-C26; R-C18 and R-C24 resolved.
  Next: Phase 1 part 2 (crown marks, selection in the Faction panel, clickable news).
- Capital Settlements (spec 08) Phase 1 part 2 (0.47.0-capitals1b; capitals design section 15.2): own 8x8 crown glyph
  (`tools/art/crown.py` -> `textures/font/crown.png`, font `colonynations:icons` U+E000, `CapitalService.crown()`), shown
  on the Faction panel's capital line, in a short row under the capital in the settlements tab and on the capital's Town
  Hall Government page (only in short rows: `WindowNations.fit` flattens rows longer than three lines, R-C40). Own
  faction's Settlements tab: the Sovereign's "Make capital" / "Confirm" while the window is open (panel actions
  `cap:select:<id>`, `cap:confirm`, D-C27). Capital news ends with "[Show]" -> `/colonynations capital show <faction>` ->
  `OpenFactionPanelPayload` -> the client opens the Faction panel on that faction's settlements. GameTest 6
  `theFactionPanelOffersTheCapitalChoice`. Next: Phase 2 (capture and cession; message Outposts before `cede_settlement`).
- Capital Settlements (spec 08) Phase 2 part 1 (0.50.0-capitals2a; capitals design section 15.3): a capital an enemy
  holds in a running war (`War.occupied` / `occupiedByDefender`) passes to a free settlement of the faction
  (`Factions.checkCapitals`/`nextCapital`: free full, free outposts, then held ones; stays if none is free); loss cause
  `CAPTURED` by the occupier (`Capitals.occupier`), succession for AI factions. Shared peace term `cede_settlement` in
  `war/Cession` (built by Capitals as agreed with Outposts): goal `capture_capital` cedes the capital the winner captured
  in the war, else the current one; faction record only; AI to AI only, never REAL/MATERIALIZING (R-C42), never the
  last settlement, outposts only via `Cession.outpostRule` (refuses until Outposts 5a; role kept); `Cession.LISTENERS`
  for Outposts' claim grievance; `Wars.makePeace` and `Wars.ultimatum` call it, `Wars.feasible` falls back to
  humiliation, `Wars.check`/`best` skip an uncedable capital; `WarService.announce` posts `Cession.drain()` and checks
  capitals after siege/capture/liberation/peace/ultimatum; `WarService.peace(w, term, winner)` for GameTests and admins.
  `tools/textgen/war.py`: `capture_capital` and `cede_settlement` available, `border_settlement` still not;
  `capture_capital` justified by `claim` (no source until Outposts 5a) and, by Scott's D-C28 (card, 2026-12-07), also
  without a casus belli as a war of conquest (`Wars.NO_CB_GOALS`; AI wars come more often). `CessionTest` (7),
  pure 589/589; GameTest 10 `aCapitalIsCapturedAndCededButAPlayerColonyIsNot` (real player colony keeps owner and rank).
  D-C28, D-C29, R-C42, R-C43. Merged as PR #74 (merge 33ae865, CI green).
- Capital Settlements (spec 08) Phase 2 part 2 (0.60.0-capitals2b, renumbered from 0.53.0 after Outposts PRs #75 (0.55.0), #79 (0.56.0) and #80 (0.59.0) merged first; 0.57.0 and 0.58.0 stay unused; capitals design section 15.4): the Sapa Empire's
  institution `mitma` is a mechanic (`capital/Mitma.java`; institution audit row `mechanic`, 63 mechanic / 7 waits after Religion's temple exemption).
  A `Cession` listener (`CapitalService` adds it at start, `CapitalService.stop()` removes it): when a treaty gives an
  AI faction with `mitma` a simulated town, floor(people x `capitals.mitmaShare` 0.25) leave for its other simulated
  non-outpost towns (same climate first, else any; farthest first, in turn) and as many settlers come from its most
  populous towns (each keeps 5, `Mitma.DONOR_FLOOR`); history event `INSTITUTION`. Config `capitals.mitma`,
  `capitals.mitmaShare`. Source S4 of `basis-sapa_empire` (Davidson et al., Genes 12(2):215, 2021, sections 3.1-3.3).
  `MitmaTest` (4), pure 632/632; GameTest 11 `theSapaEmpireResettlesATownItGainsByTreaty` (war of conquest -> peace -> mitma). D-C18 built, D-C30, R-C44. Next: Phase 3 (generator, `tools/capitalgen/`).
- Capital Settlements (spec 08) Phase 3, the building generator (0.62.0-capitals3; capitals design sections 15.5 and
  15.6), in `tools/capitalgen/` (Python, offline). Part 1: Structurize blueprint reader/writer (`nbt.py`, data version
  3955), palettes of the three Q-C4 themes read from MineColonies' hut blueprints and committed
  (`palettes/medievaloak|nordic|original.json`, roles D-C31, D-C32; CI step "Capital palettes match the pinned
  MineColonies jar" re-reads the jar the build used, R-C45, and also `attested.json`), FNV-1a 64 seed + SplitMix64 in
  Python and Java (`capital/gen/GenRandom.java`, shared `vectors.json`, `GenRandomTest` 2), block light and paths
  (`model.py`, R-C29; stairs no longer count as air), checks V1-V7 (`validate.py`). Part 2: `archetypes.py` (26: a
  `default` per hut and 20 government forms cited to HB 21 "Forms", D-C35), `huts.py` (workers, work blocks, beds,
  racks, plot caps as long/short/height, budgets), `grammar.py` (box, round, yard, platform, pond; roofs; arcades,
  tiers, piers, wells, crests), `blocks.py` (materials from the palette, only blocks MineColonies' own blueprints use,
  D-C34; no Domum Ornamentum yet, D-C33), `layout.py` (hut, items, lights), `generate.py` (seeds, attempts, crop,
  export). `gen_capitals.py . --check` (CI step "Capital generator self-tests, shared vectors and blueprint digests")
  runs 13 self-tests and generates all 390 blueprints (6 huts, 26 forms, 3 packs, 5 levels), each passing V1-V7,
  against `digests.json` (same bytes every run). Shipping the packs, the preview command and the paste GameTest moved
  to Phase 4 (D-C36). Phase 4 continues below.
- Capital Settlements (spec 08) Phase 4 part 1, the six capital huts (0.65.0-capitals4a; capitals design 15.7, check
  list for Scott 15.8; Phase 4 split D-C37: part 2 effects, housing, per-government names, upkeep; part 3 the player
  Treasury with spec 06). `capitalhut/` registers Palace, Envoy Hall, Treasury, Exchange, Luxury Workshop and Feast
  Hall (blocks `colonynations:blockhut<hut>`, block entities and buildings `colonynations:cn_<hut>`, max level 5, one
  worker module each, jobs steward, herald, treasurer, factor, artisan, host sharing `JobCapital` and a minimal AI;
  game choices D-C40). Pure `capital/CapitalHuts` (names, paths, forms, packs, workers, `check`/`standing`). Placement
  only in the placing member's player-faction capital, never in an outpost (D-C43), one of each, through `AbstractBlockHut#canPlaceAt` (build tool,
  hand placement, reactivation; D-C38, D-C41); `requestUpgrade` refused outside the capital; take-down net on
  `BuildingAddedModEvent` (`core/CapitalHutKeeper`, D-C39); build tool greying from a small optional payload
  (`network/CapitalHutPayload`, `ui/CapitalHutClient`, D-C42); config `capitals.capitalHuts`. `gen_capitals.py` now
  ships the 390 blueprints as packs "Colony Nations Capitals: Medieval Oak / Nordic Spruce / Minecolonies Original" in
  `src/main/resources/blueprints/colonynations/capitals_<theme>/` (`--check` covers them). `/colonynations capital
  preview <hut> <form> <level> <pos> [theme]` (op 2). Tests `CapitalHutsTest` (4); GameTests `CapitalHutGameTests`
  (batch `colonynations_capitalhut`, X 380000 Z -20000: all 390 blueprints load from the jar; GameTest 6 refusals,
  net, paste of a Feast Hall that registers and hires). Risks R-C47 (no effect yet), R-C48, R-C49, R-C50. Phase 4
  part 2 followed.
- Capital Settlements (spec 08) Phase 4 part 2, the huts' government effects (0.71.0-capitals4b, PR #87 merged 5773094; capitals design
  15.9, decisions D-C44 to D-C50, risks R-C51, R-C52; Phase 4 re-split: part 3 the player Treasury, Treasury and
  Exchange effects, luxury goods and charged upkeep with spec 06; part 4 housing, per-government names, Q-C8 review).
  Pure `capital/HutEffects` (staffing share from the worker module, Palace Authority and Legitimacy, level-5 policy
  slot, Envoy Hall Influence and envoy haste, Luxury Workshop happiness factor, Feast Hall festival every 30 days,
  upkeep figures) and `core/CapitalHutDay` (dawn run into `GovState.capital` for player factions only, happiness
  modifier `colonynations_capital` once a minute, "Hold a festival" on the Government page with 10 x L warehouse food,
  page rows; upkeep shown, not charged, D-C46). Shared, additive: `GovState.capital`, one term each in
  `GovStats.target`/`influencePerDay`, `Policies.slots(Nation, int)`, an `Envoys.send` overload, `WarehouseStore`
  count/extract by predicate. Tests `HutEffectsTest` (5); GameTest 6 gained a stage (dawn run reads a staffed Feast
  Hall; festival refusals). Next: Phase 4 part 3 with the Economy thread's player treasury, or Phase 5 (core buildings).
- Capital Settlements (spec 08) Phase 4 part 4, housing (0.75.0-capitals4d, PR #92 merged 1fb3206; capitals design 15.10, D-C51, R-C53):
  the Palace houses 2 x L and the Envoy Hall L residents through `capitalhut/CapitalLivingModule` (MineColonies'
  living module, `getModuleMax` = `CapitalHuts.beds`) and `BED`, listed before the worker module so the sleep AI finds
  residents' beds. GameTest 6 pastes an Envoy Hall that houses, raises the citizen cap and hires a herald. Part 3 (player
  Treasury) builds on Economy PR #90 (merged, 0.73.0); part 5 = per-government names.
- Capital Settlements (spec 08) Phase 4 part 5, the huts' names per government (same PR #92; capitals design 15.11,
  D-C52, D-C53, R-C54): 28 of 78 government and hut pairs take a culture name from HB 21 (Exchequer, Okanegura, Tholos,
  Divan, Remter...), each with its source in `tools/textgen/capitals.py` `HUT_NAMES`, which fails if a name's quoted
  text leaves the historical basis; the rest keep the generic names. `CapitalHuts.nameKey`; shown on the Government page
  only (MineColonies' windows name a building by its type). Next: Phase 4 part 3 with Economy 1b's `TreasuryStorage`
  and dues (on main since PR #90), then Phase 5 (core buildings; register the `great_temple` pilgrimage provider).
- Capital Settlements (spec 08) Phase 4 part 3, the player Treasury (0.77.0-capitals4c, PR #96; capitals design 15.12, D-C54 to
  D-C57, R-C55 to R-C57): `core/TreasuryHutStorage` (Economy's `TreasuryStorage`, id `treasury_hut`) counts a player
  faction's emeralds in its capital Treasury's racks once the Treasury is built (never the hut block; the warehouse
  before that), and the Treasury keeps emeralds against courier pickups. Hut upkeep is a due (`Treasury.upkeep`,
  category upkeep) once a day; owed more than `capitals.hutUpkeepGraceDays` (7) days, every hut works at s = 0. Tax,
  trade, price drift and storehouse numbers go into `GovState.capital` for Economy 2b, 4a and 4b. The Luxury Workshop
  makes 0.5 x L x s units a day of the luxury trade goods as items in its racks. GameTest 6 gained three stages. Next:
  Phase 5 (core buildings; register the `great_temple` pilgrimage provider).
- Capital Settlements (spec 08) Phase 5 part 1, core building rules and the AI side (0.80.0-capitals5a, PR #99, merged de69aea, CI green 45 of 45 GameTests; capitals design
  15.13, D-C58 to D-C63, R-C58 to R-C60): data `core_buildings/` (15) and `core_unlocks/` (13 governments, 77 unlocks)
  from `tools/textgen/capitals_core.py`, which copies HB 21's unlock tables row by row and fails if they drift; validator
  `core_checks`. Pure `capital/CoreBuildings` (frame, slots, fourth refused, cooldown, discount, AI score and 1.5x
  replacement) and `capital/CoreDay` (use: slot / idle / held / disabled; AI review every 10 days, one action; upkeep
  through `Treasury.upkeep`; effects into `GovState.capital` after the huts, town effects read by `WorldSim`; Balance of
  Power `capital_<type>`; Great Temple pilgrimage destination weight 2). Shared, additive: `Wars.factor` x (1 +
  warStrength), `Ministries.e` + council, `WorldSim.coreDay`, `Content` folders. `core/CoreBuildingKeeper` runs it from
  `CapitalHutDay.run`, posts `CoreBuildingEvent`; `/colonynations capital core <faction> [review]`; config `capitals.
  coreBuildings`, `slots`, `citySlots`, `replaceCost`, `replaceCooldownDays`, `coreReviewDays`. Tests `CoreBuildingsTest`
  (4), `CoreDayTest` (4); pure 748/748. Phase 5 part 2 in the same PR (design 15.14, D-C64, D-C65, R-C61, R-C62): the 15 core buildings as players' huts
  (`capitalhut/CoreHutBuildings`, `BlockHutCore`, `BuildingCore`, 19 jobs `colonynations:core_<job>` with `JobCore`
  and an office AI; the Great Temple is `BuildingGreatTemple extends clergy.BuildingTemple` with Religion's clergy
  module), pure `capital/CoreHuts` (names, jobs checked against the data, job slots, `place`/`admit`/`standing`/`bind`/
  `sync`/`removed`), `core/CoreHutKeeper` (`canPlaceAt`, take-down net one tick after `BuildingAddedModEvent`, removal
  on `BuildingRemovedModEvent`, dawn sync of level and workers; fees per level and the replacement cost are dues; an
  unbuilt hut is free to remove). Assets, recipes and names from `capitals_core.py` `write_huts`. `CoreHutsTest` (4),
  GameTest 7 `CoreHutGameTests` (batch `colonynations_corehut`, X 400000 Z -20000). No blueprints until Phase 6
  (R-C61).
- Capital Settlements (spec 08) Phase 5 part 3 (0.84.0-capitals5b, PR #102, merged b72a50a, CI green 45 of 45 GameTests; capitals design 15.15, check list 15.16, D-C66 to
  D-C69, R-C63): no new window or payload (D-C66). Pure `capital/CoreView` (slots, elsewhere, unlocks with
  `CoreBuildings.check`, `demolish` rules, `value` format, `PERCENT` keys) and `core/CoreViews` (rows; page `capital` =
  `CoreViews.TAB`, own faction only, not a tab button: `FactionPanelService.detail` accepts it and routes
  `cap:core:...` actions back to it through `CapitalService.panelAction(svc, player, uuid, action)` / `panelTab`; the
  capital's crown row (`CapitalService.settlementRows(..., mine)`) has the "Core" button; selection rows on the page use
  prefix `cap:core:`). "Demolish" = Sovereign only (D-C67), two presses `cap:core:ask:<slot>:<type>` then
  `cap:core:demolish:<slot>:<type>` (memory map `CoreViews.ASKING`, cleared with `CapitalHutKeeper.clear`, D-C68);
  `CoreHutKeeper.demolish` -> `CapitalHutKeeper.takeDown` -> `BuildingRemovedModEvent` -> `gone` (D-C69). Hut tab
  `capitalhut/CoreInfoModule` (no NBT; writes faction id + rows) + `ui/CoreInfoModuleView` + `ui/WindowCoreInfo`
  (`gui/core_info.xml`; "Open in the Faction panel" -> `WindowFactions.openOn(faction, "capital")`), producer
  `CapitalHutModules.CORE_INFO` (key `colonynations_core_info`, after the housing modules) on the Palace and every core
  hut. `CoreViewTest` (3); GameTest 7 stages PAGE and DEMOLISHED. Phase 5 complete; next Phase 6 (blueprints).
- Capital Settlements (spec 08) Phase 6 part 1, the core buildings' blueprints (0.86.0-capitals6, PR #104, merged
  52e65fe, CI green 47 of 47 GameTests; capitals design 15.17, D-C70 to D-C72, R-C64 to R-C66): one neutral `default` plan per core building (game
  choice, no historical claim; documented forms wait for part 2, D-C70). `tools/capitalgen`: `huts.py` `CORE_WORK`
  (jobs in the datapack's order, a work block per job, D-C71; `CAPITAL`, `CORE`, `work_block`, `work_blocks`,
  `is_core`), `layout.py` picks a work block per worker slot, `archetypes.py` `core_*` and `CORE_DEFAULTS`,
  `generate.py` `path_of` writes `core/`, `selftest.py` 14 self-tests. 225 blueprints (15 x 3 packs x 5 levels, V1 to
  V7 on attempt 0) in the capital huts' packs under `capitals_<theme>/core/<building without underscores>/default/`
  (D-C72); 615 digests, the 390 older ones unchanged. Java: `capital/CoreHuts.FORMS` and `path(core, form, level)`,
  `capital preview` takes the core ids, `CapitalHutsTest` (615 paths), GameTest `theCoreBlueprintsLoadFromTheJar`
  (batch `colonynations_coreblueprints`). R-C61 resolved.
- Capital Settlements (spec 08) Phase 6 part 2, documented forms of the core buildings (0.86.0-capitals6, same PR as
  part 1, PR #104; capitals design 15.19, D-C73, R-C67): a government form only where HB 21 quotes a
  physical description with a source id AND the government unlocks the building (`core_unlocks/<gov>.json`); sizes and
  part order are game choices. `archetypes.py` `CORE_FORMS` (functions `<gov>_<building>`): 21 forms, 315 blueprints (V1
  to V7 on attempt 0), 930 digests, the 615 older unchanged; not built: design 15.19. Self-test checks each form's
  building is unlocked (O5 as "basis-outposts O5"). `CoreHuts.FORMS` = default first, then governments; new
  `CoreHuts.form(core, government)` (else default; for Phase 7's AI builder); `CapitalHutsTest` 930 paths; GameTest
  `theCoreBlueprintsLoadFromTheJar` loads 540. No new codex text (D-C59). Phase 6 complete; next Phase 7.
- Capital Settlements (spec 08) Phase 7 part 1, the balance soak (tests and docs only, no version change; capitals
  design 15.20, D-C74, R-C68, R-C69): `FactionSoakTest.run(..., capitals, forcedGoal)` runs spec 08's pure day in the
  soak (after the wars `Cession.drain` + `Factions.checkCapitals` -> `Capitals.transferred` + `Succession.succeed` for a
  captured AI; at dawn before `GovernmentDay.run`: `Capitals.refresh`, clear `GovState.capital`, `CoreDay.run` with
  economy on). Test `twoHundredDaysWithCapitalsOn`: forced `capture_capital` wars day 31 plus `Cession.atUltimatum`
  captures day 120 (no AI war reaches score 60). Asserts slots <= 3 and only in the own capital, records follow capitals,
  captures are losses, cost < 20 ms. Static `Cession.PENDING` is drained before and after a capitals run. Merged as PR
  #107 (13975fe).
- Capital Settlements (spec 08) Phase 7 part 2 (0.91.0-capitals7; capitals design 15.21 to 15.23, D-C75 to D-C80,
  R-C70 to R-C73): pure `capital/gen/` (GenRandom, GenBlock, GenModel, GenPart, GenShell, GenGrammar, GenBlocks,
  GenLayout, GenValidate, GenNbt, CapitalGenerator, GenPalette, GenPack) reads `src/main/resources/capitalgen/*.json`
  written by `gen_capitals.py` (`--check` covers them and `tools/capitalgen/palette_vector.json`); Python arithmetic
  reproduced (floor mod/div, `GenRandom.pythonSum`, half-even rounding); `CapitalGeneratorTest` 930 of 930 byte for
  byte, `GenPackTest` (vector, write/reuse/fallback, shipped sources). `core/CapitalGenService`: one daemon thread for
  the game; wanted = player capitals' `IColony#getStructurePack()` minus `GenPack.SHIPPED`, "Colony Nations*" and
  0-hut packs (`GenPack.refusal`), every 1200 ticks from tick 200 (off when system property
  `colonynations.capitalgen.autoScan=false`, set for the GameTest run in build.gradle); writes
  `FMLPaths.GAMEDIR/blueprints/colonynations_capitals_<slug>_<6hex>/` via scratch `colonynations/capitalgen/`; registers
  with `StructurePacks.discoverPackAtPath(dir, false, mods, false, Constants.LOCAL)` on the thread; server thread only
  posts the `BlueprintGeneratedEvent`s the thread built (one per building and form, at most `EVENTS_PER_TICK` 8 a tick)
  and sets the final status after the last; the thread writes the log lines; `worstTickNanos`, `worstTickEvents`. GameTests waiting on a background thread must sleep a little each tick
  (the GameTest server runs ticks back to back). `NationsService` tick and `clear()`
  call it. Config `capitals.gen.runtime`, `capitals.gen.maxAttempts`; command `capital gen [<pack>]`, `preview` theme
  is a string and takes a registered runtime pack's source. GameTests `CapitalGenGameTests` (batches
  `colonynations_capitalpalette`, `colonynations_capitalgen`; no world position used). Merged as PR #110 (7f988b0).
  Spec 08's roadmap is complete.
- Capitals Q-C6 (Scott 2026-12-08, 0.94.0-capitals8, design 15.24, D-C81): `Factions.checkCapitals` calls
  `Capitals.noteOccupied` when occupation takes the capital (`CapitalRecord.takenCapital`/`takenWar`, first capital of the
  war kept) and `Capitals.liberatedCapital` first each run: freed in the same running war, still the faction's -> capital
  again; `Capitals.transferred` cause `liberated` (no shock, succession or discount); news `colonynations.news.capital.returned`;
  config `capitals.liberationReturns` true. Q-C4/5/7/8 answered with no code change (D-C82).
- Capitals 0.101.0-capitals9 (PR #123, merged 391f89d, CI 55 of 55; design 15.25, D-C84..D-C86, R-C74, R-C75): Scott 2026-12-08 asked that an AI
  faction's first settlement be its capital with all capital buildings at level 1 and 3 level-3 residences, and the
  leader living there in the highest Town Hall seat. Part 1: pure `capital/CapitalKit.apply` in `Materializer.start`
  (residences raised/added, then the six huts, ahead of the template's other buildings), blueprints via
  `settlement/CapitalKitBlueprints` (also `Construction`), net accepts AI capitals, runtime packs for AI capitals' styles,
  config `capitals.aiCapitalKit`; GameTest server runs with the kit off (`colonynations.aiCapitalKit=false`), GameTest
  `CapitalKitGameTests`. Part 2 (0.102.0-capitals10 provisional, design 15.26, D-C87, D-C88, R-C76): pure `capital/LeaderCitizen`,
  server `core/CapitalLeaderKeeper` (every 200 ticks): one capital citizen renamed to `Nation.leaderName` (old name in
  `CapitalRecord.leaderBornName`), in the council leader seat and living in the Palace; config `capitals.aiLeaderCitizen`.
  Merged as PR #124 (28c7d00, 0.102.0-capitals10). Leader skins (0.103.0-capitals11, PR #125 merged 2e65b95, design 15.27, D-C89..D-C91,
  R-C77, R-C78): pure `capital/LeaderLook` (65 looks `colonynations:leader_<culture>_<government>`, published colony ->
  look), `JobCouncillor#getModel` returns it for an AI capital's leader seat, client `ui/LeaderModelTypes` registers all
  65 as MineColonies model types on `ModModelTypes.CUSTOM`'s player-shaped model; 520 skins (64 x 64, male/female x 4
  tones) from `tools/art/gen_leader_skins.py` (CI `--check`); the keeper re-dresses a loaded leader; leader chosen by
  its name's sex (`NameList.leaderFemale`); config `capitals.aiLeaderLook`.
  Installed 2026-12-08 in the MineColonies Addons Test instance (see `docs/claude/handoff.md`).
