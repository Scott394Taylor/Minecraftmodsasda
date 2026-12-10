# Outposts (spec 05), with the expansion border: as-built notes

Moved here word for word from `.claude/rules/factions.md` on 2026-12-10 so they are no longer attached to every
session that opens a Colony Nations file. Read this file before you change this module. Add new notes for this
module at the end of this file, oldest first, one bullet per phase or decision.

- Outposts (spec 05) Phase 0 (docs only, version unchanged): `mods-src/colonynations/docs/outposts/` (ground-truth at
  MineColonies 1.1.1420 / Structurize 1.0.840, design, roadmap 0-5b, risks R-O1..R-O24 and decisions D-O1..D-O28) and
  Historical Basis section 18 `basis-outposts` (O1-O32). D-O1 Scott (decision card 2026-12-07 01:19 UTC): outposts keep
  MineColonies' normal initial claim (9 x 9 chunks by default); the spec's 2 chunks are Colony Nations' own footprint
  (wall, influence); hub capped at Town Hall 3; no claim trimming. D-O2: a real colony with a FakePlayer owner, cap
  through `PLACE_HUTS` plus an undo safety net, no Mixin. Open for Scott (defaults kept): D-O8 (Builder's Hut counts
  toward the 3-hut cap), D-O23 (Shogunate one-castle rule). Merged as PR #59 (merge c4b405e).
- Outposts Phase 1a (0.37.0-outposts1a, PR #60, merge 0993bcc, 2026-12-07 ~02:25 UTC, CI green): pure record and rules; as-built notes in outposts design 2.2,
  3.4, 14 to 17; 3.2's worked example corrected to 24.5 and 39.5 (`CapitalPath` charges each step the mean of its two
  chunks). `Settlement.kind` ("outpost" or null); `outpost/OutpostRecord` in `WorldState.outposts` by settlement id
  (version 1, schema stays 2; no wall plan until Phase 2a). Pure `outpost/Outposts`: `Settings` = config section
  `outposts` (static volatile, set each server tick by `core/OutpostService.applySettings`, reset in
  `NationsService.clear`); counting rule `counts` (not townhall, a child, postbox or stash); `allowed`, `levelCap`
  (townhall -> `hubMaxLevel` 3, else the list's `maxLevel`; tavern and gatehouse never), `populationCap`; `check(...)`
  with failures DISABLED, ENDED, NO_CAPITAL, PLAYER_FACTION, NO_PARENT, TOO_FAR, TOO_CLOSE, FOREIGN_TERRITORY, LIMIT,
  CLAIMED, PARENT_REAL, SETTLERS, MATERIALS, FUNDS (lang `colonynations.outpost.fail.<id>`); parent = cheapest own
  non-outpost standing settlement by cost distance (`CapitalPath`, at most 20,000 chunks; unknown -> straight chunks,
  R-O25); `found` spends 40 + 1.0 x d + 20 x k through `Treasury`, takes 3 people, 30 wood, 20 stone, 15 food from the
  parent (which keeps 5), makes a HAMLET ABSTRACT settlement (role `outpost`, townhall 1, radius 40, culture name,
  purpose `resource`), history `outpost`; `refresh` (load and each dawn) rebuilds kind and record from the role and
  replaces a lost parent (D-O32). Data `outpost_rules/`, `outpost_buildings/` (by government, `default` fallback) from
  `tools/textgen/outposts.py`, schemas, validator `outpost_checks`; lang keys 3,792. `BuildPlanner.government` caps an
  outpost at 3 counted huts of allowed types, `Economy` stops growth at 8, `Factions.nextCapital` takes an outpost only
  when no full settlement remains (D-O19), `Materializer` skips outposts until 1b. Server `core/OutpostService` (cost
  from `TerritoryEngine.cost`, claims via `IColonyManager#getClaimData`, radius `initialColonySize`); API `outposts`,
  `outpost` -> `OutpostInfo`, `isOutpost`, `OutpostFoundedEvent`; `/colonynations outpost list|info|found` (op 2, no
  `[parent]`). Only AI factions with a simulated parent found (D-O30); no upkeep until Phase 3 (R-O26). D-O29 (module off:
  outposts keep their caps) is open for Scott, default kept; D-O31 defaults. `OutpostsTest` (14); pure suite 493 tests,
  492 passed: `FactionSoakTest#twoHundredDaysWithFiveForcedWarsAndCaptives` hit its timing limit (74.2 ms against 50 ms)
  in the full run and passed alone (worst day 26.69 ms).
- Outposts Phase 1b part 1 (0.39.0-outposts1b, PR #61, merged 77e67d2, CI green, GameTest `aFourthHutIsRefused` passed; 0.38.0 is reserved for the Emerald
  Economy thread's first code PR): real AI outpost colonies; as-built notes in outposts design 3.6, 5.2 to 5.4, 6 and
  15 to 18; roadmap row 1b split into part 1 and part 2. `settlement/Materializer`: the two 1a guards are gone
  (`forceStart`, `candidate()`); `chooseCentre` for an outpost tries only `ALTERNATIVES` offsets with |dx|, |dz| <= 48
  (`OUTPOST_SHIFT`), never `FAR`, and instead of `minColonyDistance` (500) needs the whole claim square free
  (`Outposts.claimFree(OutpostService.claims(), dim, x >> 4, z >> 4)`, radius `initialColonySize` 4, in-memory
  `getClaimData`, shared with `check` rule 6), then `OutpostColonies.afterSettle`. New `core/OutpostColonies`
  (MineColonies public API only, no Mixin): `BuildingAddedModEvent`, `BuildingRemovedModEvent`,
  `CitizenAddedModEvent`, `PlayerEnteringModEvent` through `guarded` in `MineColoniesHooks.register`;
  `NationsService.tick` calls `OutpostColonies.tick` after `OutpostService.applySettings()`, `clear()` calls
  `OutpostColonies.clear()`. `countedHuts` (over `getServerBuildingManager().getBuildings()`, `Outposts.counts`) ->
  `OutpostRecord.realHuts`, after each building event, at server start and every 1,200 ticks. Pure `outpost/HutCap`:
  `permissions` (at `buildingCap` 3 every rank with `PLACE_HUTS` off and remembered in `OutpostRecord.placeHutsOff`;
  below it remembered ranks plus Officer back on; `capEnforcement` off: only remembered ranks back), `verdict` (KEEP,
  NOT_ALLOWED, OVER_CAP), `full`, `excess`. Undo one tick after a hut entered (queue, newest first; REAL outpost,
  `capEnforcement` and `undoExtraHuts` on; never while MATERIALIZING): `IBuilding#destroy()`, `Level#removeBlock`, a
  fresh `ItemStack(hutBlock)` to the nearest colony member within 64 blocks, else dropped at the hut; lang
  `colonynations.outpost.undo.over_cap`/`.not_allowed`. The undo is event-driven: the minute recount and the start
  count never take a hut down. "Move in" (`BuildingTownHall.MOVE_IN`) off after the paste and at every count, never
  back on. Population: one tick after `CitizenAddedModEvent` in a REAL outpost, free citizens above `populationCap` 8
  -> the newest removed (`removeCivilian`); simulated parent +1, real parent nobody (`people_sent`, `people_left`).
  `core/TownKeeper` moves in min(population, populationCap) for an outpost, without the beds limit. Status line
  `colonynations.outpost.status` to members on a count change and on entering. `Outposts.huts` = `realHuts` when
  counted, else the simulated list (API `countedHuts`, `outpost list|info`); `OutpostRecord` version stays 1, schema
  2; `OutpostService.claims()`, `claimed(...)`. Config `outposts.capEnforcement`, `outposts.undoExtraHuts` (true,
  true); uninstall: `capEnforcement = false`, load the world once, then remove. 5 new lang lines from
  `tools/textgen/outposts.py`; lang keys 3,797. `HutCapTest` (8); pure suite 501 tests, 501 passed (sandbox
  2026-12-07). GameTest `OutpostGameTests#aFourthHutIsRefused` (batch `colonynations_outpost`, X 248000, Z 30000,
  timeout 600 ticks), CI pending at the time of writing. D-O33 (homeless staff; question for Scott: one residence per
  outpost, counting toward the cap), D-O34 (which ranks get `PLACE_HUTS` back), D-O35 (real centre at most 48 blocks
  off), D-O36 (extra people), R-O27 (the build tool's own refusal not exercised; in-game check for Scott), R-O28
  (uninstall; "move in" stays off).
- Outposts Phase 1b part 2 (0.40.0-outposts1b2, PR #62, merged 9d88cee, CI green, 20 of 20 GameTests): player charter; as-built
  notes in outposts design 3.4, 3.5, 5.5 and 6. Government bookmark row "Outposts (n of N)" (page `gov:outposts`, not
  for AI factions; `GovernmentService.outpostsPage`, button `gov:outpost_found`; `GovernmentService.view` overload with
  the `ServerPlayer`, the 3-argument view passes null). `Outposts.mayCharter`: SOVEREIGN or a LORD (no members: owner;
  never AI). `OutpostService.hubSpot` 2 to 4 blocks in front of the player. `Outposts.check` with `Outposts.Charter`:
  new failures RANK, PARENT_SIMULATED, HUB_ITEM; SETTLERS (real people minus 3 >= 5), FUNDS (`Outposts.emeraldItems`,
  cost rounded up); no materials check. `OutpostService.foundForPlayer`: record first (`Outposts.foundReal`), then
  `createColony` (null -> `Outposts.unfound`, nothing taken), then emerald items and one Town Hall hut item, then the
  hut through `AbstractBlockHut#onBlockPlacedByBuildTool` (path (a), R-O13; path (b) not used), ranks, `afterSettle`,
  `OutpostColonies.moveSettlers` (3 people, citizen-move fallback), history, `OutpostFoundedEvent`. Level cap: pure
  `HutCap.levelRefused`; `OutpostColonies.levels` removes BUILD/UPGRADE work orders above the cap every 200 ticks
  (R-O11 resolved, `IWorkOrder#getTargetLevel`). Design 6 step 3 (one person per empty job) deferred to Phase 3.
  Lang: `colonynations.outpost.fail.rank`/`parent_simulated`/`hub_item`, `outpost.level_refused`,
  `outpost.charter.*`, `gov.menu.outposts`, `gov.outposts.*`. `OutpostCharterTest` (5), 5 of 5 after a fix; pure suite
  506 tests ran with 2 failures in the new test, both fixed (full suite not re-run). GameTest
  `OutpostCharterGameTests#aPlayerFoundsAnOutpost` (batch `colonynations_outpost`, X 264000, Z -40000, timeout 400)
  passed. D-O37 (hub spot), D-O38 (settlers chosen and what the move loses), D-O39 (emerald items rounded up, paid
  after the colony exists), D-O40 (real parent only), R-O29 (up to 10 s above the cap).
- Outposts Phase 2a (0.43.0-outposts2a, PR #67, merged 2026-12-07 (merge 5b2dbc1), CI green, 24 of 24 GameTests; branch `claude/project-thread-y3grm8`, commits 4944c85
  feature and cfeeb26 merge of main with Emerald Economy 1a PR #65; Economy holds 0.41.0, Religion reserves 0.42.0 PR
  #66): wall planning only, no block placed; as-built notes in outposts design 7.2 to 7.5, 14, 16 and 17. Pure
  `outpost/wall/`: `Piece` (NONE cliff, STRAIGHT, CORNER, INNER_CORNER, GATE, SLOPE1-3; `run()` for STRAIGHT, GATE,
  slopes), `WallTerrain` (per cell height, roughness, water, blocked, building), `WallPlanner` (PENALTY 1000,
  MAX_CHANGES 200, CLIFF_DROP 4, MAX_STEP 4; cost = loop cells (cliff 0, forbidden 1000, else 1 + 0.5 x roughness) +
  0.5 x |dh| per 4-adjacent non-cliff loop pair (1000 at |dh| >= 4) + 0.05 x |R| + 0.5 x inner corners; need cells =
  buildings + 1-cell margin, margin on the grid edge -> blocked "building_edge"; start = bounding rectangle of need
  cells, no buildings 3 x 3 centre; add a 4-adjacent cell inside [1..n-2] or remove a non-need cell, 4-connected, no
  holes, best change; `work(deadlineNanos)` resumes the scan in fixed grid order, so any budget gives the same plan;
  `plan(...)`: pieces and facings, "blocked"/"forbidden" when a forbidden cell or step >= 4 remains, gate score =
  dot(outward, R centre -> target) - 0.2 x largest step, ties nearest the ray, no target south, second gate past 90
  degrees, towers every CORNER + floor(L/spacing) per run longer than spacing at round((k+1) L/(count+1)) - 1, nearest
  STRAIGHT), `WallPlan` (Gson, VERSION 1: status, reason, origin, cell, size, day, buildingsHash, real, gateTarget
  road/faction_road/parent/none, cost, changes, region, bounds, loop, gates, towers; `inside()` by flood fill,
  `repair()`), `WallSite` (footprint (2 x `footprintChunks` + 1) chunks, 80 x 80 blocks, 16 cells of 5; median ground,
  roughness max - min, deepest fluid; building +-7 blocks with no corners, D-O42; order-free `buildingsHash`;
  `targets` nearest road block to the centre, then one more than 90 degrees away, else open faction road ends, else
  parent). `OutpostRecord.wall` (null before the first plan, repaired on load; record version 1, schema 2). Data
  `outpost_rules`: `wallCell` 5 (4..8), `towerSpacing` 8, `roadBlocks` ["minecraft:dirt_path"]. Config `outposts`:
  `wallPlanning` (true), `wallPlannerMicros` (300, 50..5000). Server `core/OutpostWalls` (after `OutpostColonies.tick`
  in `NationsService` tick, cleared in `clear()`): every 1,200 ticks and at start queues missing or stale plans, one
  job at a time; real job when a REAL outpost's colony exists and all footprint chunks are loaded (`getChunkNow`, never
  loads), one chunk a tick, `TerrainProbe.groundTop` through trees, fluid depth from OCEAN_FLOOR, outside the claim
  (`IColony#isCoordInColony`) or a non-hut block entity (`LevelChunk#getBlockEntitiesPos`, R-O33) -> blocked, road
  blocks within ROAD_RING_CHUNKS 3; buildings from `IBuilding#getCorners()` (equal -> +-7); estimate job from
  `TerrainCache.height`, roughness 0, ocean deep, rivers dry (D-O45); gate targets from the hub (D-O44); log
  "[colonynations] outpost <name>: wall ..."; `request` refused once part of the wall is built. Command
  `/colonynations outpost wall <id> [replan]`; lang keys 3,837. `Outposts.found` spends as `Category.OUTPOST` (Emerald
  Economy's request). Not built (2b): `wall_styles/` (D-O46), segment blueprints, construction, levels, defense rating.
  Tests: pure suite 541 of 541 (sandbox 2026-12-07, after merging main); `WallPlannerTest` (20; design 7.5 exactly:
  cost 35.15, 0 changes, 36 loop cells, 6 tower slots), `WallSiteTest` (7), `OutpostsTest#aWallPlanSurvivesASaveRoundTrip`;
  a whole scan about 300 us warm, 2-14 ms cold (16 x 16 grid). GameTest
  `OutpostWallGameTests#theWallClosesAroundAllBuildingsAndTheGateAlignsWithTheRoad` (batch `colonynations_outpostwall`,
  X 272000, Z 40000, timeout 1600), green in CI after the D-O47 fix (plan ok, 38 loop cells, cost 51.4, 2 changes; gate at
  z 40008..40012 facing west, road at z 40007). Readings D-O41 (step per loop pair; start rectangle includes the
  margin), D-O42 (+-7 blocks), D-O43 (forbidden 1000, saved "blocked"), D-O44 (targets from the hub), D-O45
  (estimates), D-O46 (`wall_styles/` to 2b); risks R-O30 (water across the footprint blocks the plan), R-O31 (cliff one
  cell away rarely reached), R-O32 (fences read rough), R-O33 (`getBlockEntitiesPos` checked only by the CI compile).
  D-O47 (after the first CI run: a 2-cell pond and stacked chests trapped the single-cell climb at cost 3041.1): the
  climb also tries taking in a whole 4-connected patch of forbidden cells (plus holes) as one change.
- Outposts Phase 2b part 1 (0.48.0-outposts2b1, PR #71, merged 2026-12-07 (merge 44bd3c7), CI green, 32 of 32 GameTests;
  the events soak timing check failed once on a slow runner and passed on its one re-run; branch
  `claude/project-thread-y3grm8`, commit f36bf0d on main 5b2dbc1; renumbered from 0.46.0, 0.44.0 to 0.47.0 went to
  Religion 2a and Capitals 1): wall content and pure build rules,
  no block placed; as-built notes in outposts design 7.6 to 7.8, 12.2, 14, 17, 18. Jar pack "Colony Nations Walls" at
  `blueprints/colonynations/walls/` (62 files: 4 styles generic/valeborn/northfolk/stonehold x 2 levels palisade/stone x
  7 pieces + `<style>/towers/tower.blueprint`) from `tools/blueprints/gen_walls.py` (deterministic, `--check|--paths`,
  NBT writer copied from colonyfreight, Structurize 1.0.840 `BlueprintUtil.writeBlueprintToNBT` format; CI step "Outpost
  wall blueprints are up to date"). Geometry ours: 5 x 5 cell, wall on row z = 2 facing north, slopeN = 1 + N footing
  rows (D-O51), palisade logs 3 high on earth, stone 4 high with crenels, tower ring 7 high, non-wall blocks
  `structurize:blocksubstitution`. Materials per design 12.2 (stonehold level 2 bricks on stone, O1, O2). `wall_styles/`
  (4) from `tools/textgen/outposts.py`, schema, `data/WallStyleDef`, validator `wall_style_checks`;
  `Content.wallStyle(culture, government)`: government, else culture, else generic (D-O13); sunreach, jadecourt generic.
  `outpost_rules` gains `defense` {wall [0,4,8,8], tower 1.5, garrison 0.5}, `wallFees` [10,25,40], `wallPiecesPerDay`
  2. Pure `outpost/wall/WallBuild`: `need` (level 3 = tower slots only, D-O48), `level`, `canRaise` (one level at a
  time, D-O49), `order` (gate first, breadth-first, one arc, D-O50), `cost`, `rating`, `simulateDay` (D-O52). `outpost
  wall <id>` adds level and next-level lines (guards 0, readiness 1, D-O53); lang keys 3,916. `WallBuildTest` 7 of 7
  (design 7.7, 7.8 exactly); pure suite 563 of 563 (sandbox 2026-12-07). R-O34 (outpost-capital keeps role
  `outpost`, agreed with Capitals), R-O35 (blueprints unseen in game), R-O36 (discovery of `walls/`). Part 2: work
  orders, rotation, AI building and raising rule, paste, `Settlement.defense`, repair, window rows, GameTest.
- Outposts Phase 2b part 2 (0.55.0-outposts2b2, PR #75, renumbered from 0.51.0 because Religion 2b part 2 took 0.52.0 and 0.53.0, 0.54.0 are reserved; branch `claude/project-thread-y3grm8`, commit 0e97686 on
  main 44bd3c7; merged, merge d117b50, CI green, 34 of 34 GameTests): simulated AI wall building; as-built notes in
  outposts design 7.6 to 7.8, 14, 17, 18. Pure `outpost/WallDay`, called by `WorldSim.catchUp` once per simulated day
  after the economy for outposts: `decide` (D-O54: AI factions only, plan ok, nothing under way (`wallTarget` <= level),
  next level <= `wallAi.maxLevel[purpose]` (resource 2, defense 3, other 3), `canRaise`, funds >= `wallAi.reserve[next-1]`
  x fee (1, 2, 2); fee via `Treasury.spend(..., Category.OUTPOST)`, sets `OutpostRecord.wallTarget`), `build` (D-O52,
  D-O55: `WallBuild.simulateDay` overload with stocks [outpost, parent], parent only if it exists, is not the outpost and
  not player-owned; 2 pieces a day, each material from the outpost first, then the parent; stocks rounded to 2 places),
  `rate` (`wallLevel`, `defense` = round2(rating), readiness = `record.readiness` when >= 0 else 1), `guards` (D-O56: 1 per
  guard tower of level >= 1 + a barracks' level, at most the people; `BuildingModules.java:567-580`, `:548-560`). WorldSim
  adds the rating to `Settlement.defense`, which `Wars.power` reads. `OutpostRecord.wallTarget` (clamped 0..3; record
  version 1, schema 2). `outpost_rules` `wallAi` {reserve [1,2,2], maxLevel {resource 2, defense 3}}, `OutpostRulesDef.WallAi`.
  `outpost wall <id>`: "with N guards" (0 for a real outpost until part 3) and "Being raised to <level>: k of n pieces
  built"; lang keys 3,981. `WallDayTest` 6 of 6; pure suite all pass (sandbox 2026-12-07). R-O37 (built
  levels not pasted at materialization until part 3), R-O38 (no soak exercises WallDay until Phase 4). Part 3: work
  orders (`WorkOrderDecoration`, `RotationMirror.NOT_MIRRORED[facing]`), "raise wall" action, paste, real rating, repair,
  window rows, GameTest pasting the blueprints.
- Outposts Phase 2b part 3a (0.56.0-outposts2b3, PR #79, merged 2026-12-07 (merge bfd3001), CI green, 36 of 36 GameTests;
  the first CI run failed at 9 of 14 blocks on a pasted palisade gate, fix commit b4154e7: a blueprint dirt block over
  any `#minecraft:dirt` block counts as standing, as Structurize 1.0.840 `util/BlockUtils.java:369` does; branch `claude/project-thread-y3grm8` restarted from
  main after PR #75): construction in the world; as-built notes in outposts design 2.2, 7.6 to 7.9, 13, 14, 17, 18. Pure
  `outpost/wall/WallPlace` (`CELL` 5, `OFFSET` 2, `KEPT` "estimate_kept"; `fits` = cell 5, else not built; `anchor` = cell
  NW block + (2, h + 1, 2), h = median ground top; `rotation` = facing into `RotationMirror.NOT_MIRRORED`, Structurize
  `api/RotationMirror.java:22-35`; `path` (tower on level 3); `toPlace`, `placed`; `carry(old, fresh)` keeps the whole
  level, partial pieces rebuilt; `standing` >= 90%). Pure `outpost/WallRaise` (verdicts OK, RANK, AI, NO_PLAN, CELL,
  BUILDING, TOP, FUNDS; `fee` = `Outposts.emeraldItems(wallFee(next))` 10/25/40; Sovereign or Lord via
  `Outposts.mayCharter`; `raise` sets `wallTarget`, clears `wallStop`; `mayResume`/`resume`, no new fee). New
  `core/OutpostWallWorks` (never loads a chunk; ticked after `OutpostWalls.tick`, every 100 ticks): a player's outpost gets
  one `WorkOrderDecoration` at a time in build order (`StructurePacks.getBlueprintFuture`, `setBlueprint`,
  `addWorkOrder(order, false)`, as `DecorationBuildRequestMessage.java:145-181`); refused (outside the claim,
  `WorkManager.java:286-305`) -> `wallStop` "refused"; a vanished order is built when >= 90% of the blueprint's blocks
  (not air, not `structurize`) stand, else "removed"; unreadable -> "blueprint". Simulated pieces of a REAL outpost on
  real terrain (built > placed) pasted one at a time with `CreativeStructureHandler` + `StructurePlacer` +
  `PlaceStructureOperation` on `Manager.addToQueue` (given up after 2400 ticks, tried later). Dawn: guards
  (`IJob#isGuard`) into `OutpostRecord.guards` for every REAL outpost; player outposts rated. `OutpostWalls`: a
  simulated wall of a now-REAL outpost is planned again on real terrain and keeps its level (`WallPlace.carry`), else the
  old plan is kept ("estimate_kept", never pasted). `WallDay.guards` uses the real count; `build` never runs for player
  settlements; `WallDay.recorded`. `WarService.syncPlayerColonies`: defense = `Economy.defense` + the outpost's rating.
  Government page "Outposts": wall line, "blocked", "Being raised to X by the outpost's builder: k of n", no Builder's
  Hut warning (`ModBuildings.BUILDER_ID`), stop reason and "Resume" (`gov:outpost_wall_resume:<id>`), "Raise wall"
  (`gov:outpost_wall:<id>`: fee in emerald items from the inventory, D-O25; pieces; rating after, Rule 9). `OutpostRecord`
  gains `wallOrder`, `wallOrderCell`, `wallOrderLevel`, `wallStop`, `guards`; `WallPlan.Cell.placed` (record version 1,
  schema 2). `outpost wall <id>`: real guards; towers of tower slots at level 3. 22 lang keys
  `colonynations.gov.outposts.wall.*` (4,060 after merging main 0.52.0). `WallPlaceTest` 5, `WallRaiseTest` 2,
  `WallDayTest` 6 of 6; pure suite passed with 0 failures (sandbox, rerun after the `KEPT` change). GameTests
  `OutpostWallBuildGameTests` (batch `colonynations_outpostbuild`, X 320000 Z -60000): `theWallBlueprintsLoadFromTheJar`
  (R-O36), `aRaisedWallIsBuiltPieceByPieceThroughWorkOrders` (builder stood in for by pasting). D-O57 (player's builder
  builds, AI pieces pasted), D-O58 (90% rule, stop and resume), D-O59 (fee in emerald items, Sovereign or Lord), D-O60
  (carry at materialization, "estimate_kept"). R-O37 resolved by D-O60; R-O35, R-O36 partly (GameTest loads and pastes,
  unseen by Scott in game); R-O39 (no real builder in CI), R-O40 (pastes in view), R-O41 (blocks only, not states). Part
  3b: repair action, `outpost wall <id> raise|repair`, in-game check list (R-O39).
- Outposts Phase 2b part 3b (0.59.0-outposts2b4, PR #80, merged 2026-12-07 (merge 8368bfa), CI green, 36 of 36 GameTests; 0.57.0 and 0.58.0 left free for Capitals PR #77
  and Religion PR #78): wall checks and repair; as-built notes in outposts design 2.2, 7.6 to 7.9, 13, 14, 17, 18 (18.1
  in-game check list for Scott). Pure `outpost/wall/WallRepair` (`toCheck(p, skip)` = cells with placed > 0 in build
  order except the work order's cell; `standing`; `damage(p, i)` sets placed 0, built kept, true when it stood).
  `OutpostRecord` gains `wallOrderRepair` (only while `wallOrder` != 0) and `wallDamaged` (-1 never checked); record
  version 1, schema 2. `WallRaise.mayResume` also when pieces wait (`WallPlace.toPlace`), no fee; `mayCheck` (player
  faction, Sovereign or Lord via `Outposts.mayCharter`, plan ok, cell 5, a standing piece); `adminCheck` (NO_PLAN, CELL,
  BUILDING, TOP, OK; no fee, no rank, AI too). `core/OutpostWallWorks`: `requestCheck(svc, id, limit)` (REAL outpost,
  5-block plan, a standing piece; false if queued or nothing stands), `checking(id)`; one check at a time, one standing
  piece a tick, blueprint read again (`StructurePacks.getBlueprintFuture`, fresh each time, `StructurePacks.java:149-152`,
  `430-431`), rotated, 90% rule; below 90% -> `WallRepair.damage`, at most `limit`; skips unloaded cells (never loads),
  the work order's cell, a blueprint not read in 2400 ticks; a replan ends it; `wallDamaged` and a log line at the end.
  Player outposts: `orders()` puts back waiting pieces first, one order at a time at the built level ("Wall repair
  <piece>", `wallOrderRepair`), then raises; gone order -> 90% rule: placed again (log "damaged wall piece N put back"),
  else `wallStop` "removed"; no emeralds. Pastes for AI outposts only (`!s.playerOwned`). AI outposts (REAL, real
  terrain): dawn check with limit `wallPiecesPerDay` (2), re-pasted free. Count fix (dirt over `#dirt`) in `count()`.
  GameTest hooks `repairedCount()`, `testPasteFor` (static volatile String, null in play). Government page: repairs line,
  "is being checked" line, "Check wall" (`gov:outpost_wall_check:<id>`, last-check part once checked), action
  `checkWall` (Sovereign or Lord, no limit; check_started / check_refused / rank); stop texts "Wall work stopped: ...",
  resume "Resume work on <outpost>'s wall (nothing more to pay)". `/colonynations outpost wall <id> raise` (op 2,
  `adminCheck`, no fee) and `... repair` (check now, no limit); "Last wall check" line in `outpost wall <id>`. 12 lang
  keys (4,072). `WallRepairTest` (4), 11 of 11 with `WallRaiseTest` and `WallPlaceTest`; pure suite 628 of 628 (sandbox
  2026-12-07). GameTest `aRaisedWallIsBuiltPieceByPieceThroughWorkOrders` (timeout 6000) gains stages SECOND, SURVEY,
  REPAIR, REPAIR_PASTE, REPAIRED (gate broken to 9 of 14 blocks, check finds 1 damaged piece, repair order at the gate's
  anchor level 1, placed again; AUTOPASTE through `testPasteFor`). D-O61 (player repair through checks and builder
  orders), D-O62 (AI self-repair, materials not charged: simplification), D-O63 (a damaged piece keeps its level; R-O6:
  damage not read into the rating). R-O42 (repair may rebuild the whole piece, `UNVERIFIED`, on the check list), R-O43
  (simulated pieces of a player outpost would get builder orders; none expected). R-O39 open (check list); R-O35, R-O36
  partly. Phase 2b is complete with it. `WorkOrderDecoration` is now listed in `docs/00-ground-truth.md` section 7.
- Outposts Phase 3a (0.64.0-outposts3a, PR #81, merged (merge d98a5c2), CI green, 41 of 41 GameTests; branch `claude/project-thread-y3grm8`, commit cc30a6a on
  main 8368bfa, merged with main 636268b; renumbered to 0.64.0: Capitals PR #77 took 0.60.0, Religion PR #78 0.61.0, Capitals PR #82 0.62.0, Religion PR #83 0.63.0): supply and
  isolation; as-built notes in outposts design 8.4 and 15. Roadmap row 3 split into 3a, 3b (effects 10.1 to 10.3 and
  10.5), 3c (window, panel type and icon, map marker, payload GameTest, design 6 step 3) (D-O64); siege objectives (8.1
  rule 3), surrender and abandonment (9.2) belong to 5a. Pure `outpost/Supply` (record `Day(cutOff, changed, starving,
  sent, parentFood)`, interface `Owners`; `enemyChunks` on `TerritoryInputs.line`, both end chunks, keys via
  `Grid.x`/`Grid.z`; `cutOff` = network cut or enemy chunks >= 3; `start`: supplyDays 5, morale = settlement morale if
  > 0 (0..100) else 60, readiness 1; `day` = design 8.2: C < 0 read as 100, sent = cut or no parent ? 0 : 3 x C / 100,
  simulated parent caps it by max(0, food - population x 1.0) / (max(1, outpost population) x 1.0) and pays sent x
  outpost population x 1.0, real parent nothing (D-O16); starving = F < 1 and sent < 1; F' = clamp(F + sent - 1, 0,
  10); morale -5 starving, else -1 cut off, else 2 toward 60; readiness -0.1 starving (min 0.3) else +0.1 (max 1);
  `lowMoraleDays` below 20 in a row; `cutOffDays` 0 when connected; rounded to 2 places). `OutpostRulesDef.Supply`
  (start 5, sendCap 3, max 10, starveMorale 5, cutOffMorale 1, moraleRest 60, moraleStep 2, readinessStep 0.1,
  readinessMin 0.3, enemyChunks 3, lowMorale 20; clamped in repair) in `outpost_rules/default.json` from
  `tools/textgen/outposts.py`, schema updated. `OutpostService.onNewDay`: after `Outposts.refresh`, `supplyDay` for
  every outpost not a RUIN with a record and a faction not ended; parentSimulated = `WorldSim.simulated(parent,
  svc.isAwake(parent.id))`; network cut = `Settlement.cutOff` (dawn order factions -> governments -> religion -> power
  -> `OutpostService` -> `OutpostWallWorks`); enemy chunks only with territory on, owner at war (`Wars.atWar`), parent
  in the same dimension and an engine. On a flip: `api/event/OutpostCutOffEvent(settlementId, factionId, cutOff,
  enemyChunks)`, log "[colonynations] outpost <name>: cut off|reconnected (enemy chunks on the road N, stores D days)",
  online members of a PLAYER faction told (`colonynations.outpost.supply.cut_off` / `.reconnected`); first day below
  20: `.low_morale`. `faction/Network` no longer lowers an outpost's `Settlement.morale` by cutOffMorale.
  `WallDay.rate` reads `OutpostRecord.morale` when >= 0, else `Settlement.morale` (8.3: DR 8.25 at 65). Government page
  outpost rows and `/colonynations outpost info <id>`: "Supply: food for F days, garrison morale M, readiness R;
  <state>" (`colonynations.gov.outposts.supply`, `colonynations.command.outpost.supply`; state `.state_cut` warning or
  `.state_connected`), once `supplyDays` >= 0. 7 lang keys (4,079). `OutpostRecord` supply fields exist since 1a
  (record version 1, schema 2). GameTest hook `OutpostService.testCutOff` (static volatile Set<String>, null in play).
  `SupplyTest` (6, 6 of 6 with upkeep; design 8.3 exactly); pure suite 633 of 633 (sandbox 2026-12-07). GameTest
  `OutpostSupplyGameTests#theSupplyCutOffTriggersDecline` (batch `colonynations_outpostsupply`, X 340000 Z 80000,
  timeout 200; AI faction "cns_ai", simulated capital 400 blocks east, simulated outpost F 6, morale 65; cut by
  `testCutOff`: days 1-6 stores 5..0, morale 64..59, one event; days 7-10 morale 54..39, readiness 0.9..0.6; restored:
  second event, morale 41, readiness 0.7, the capital's food fell by at least sent x 4). D-O65 (enemy chunks: both
  ends, only at war with territory on, straight line), D-O66 (new record: 5 days, morale, readiness 1), D-O67
  (garrison's own morale and readiness; network no longer lowers it; rating reads it), D-O68 (players told; player
  outposts never surrender). R-O44 (enemy-chunk path only unit-tested), R-O45 (a real parent pays no food: free stores
  while C > 33.3; balance with Logistics). D-O69: AI outposts pay upkeep `cost.upkeep` 0.5 a day after the supply rule
  through `Treasury.upkeep` (`Category.OUTPOST`, arrears toward bankruptcy); an unpaid day costs 1 garrison morale and
  counts in `OutpostRecord.unpaidDays` (abandonment after 30 is Phase 5a); `SupplyTest` 6 of 6.
- Outposts Phase 3b (0.67.0-outposts3b, PR #86, merged (merge 386e31e), CI green, 43 of 43 GameTests; branch
  `claude/project-thread-y3grm8`, commit 508b152 on main d98a5c2; 0.65.0 = Capitals PR #84, 0.66.0 = Religion PR #85): effects;
  as-built notes in outposts design 10.1, 10.2, 10.3 and 10.5. Influence: `TerritoryInputs.outpostStrength(Content,
  Settlement, driveStrength)` = `effects.influence` 0.8 x driveStrength for an outpost while the module is on, else -1;
  `TerritoryInputs.build` uses it instead of `Influence.strength` (no tier, population, capital or Stability term);
  driveStrength after the drive modifier (D-O70). Pure `outpost/Pressure`: `near(state, content, B, A)` = B's standing
  (not RUIN) outposts pressing on A; 0 with the module off, B = A or null ids; territory on: a faction owning a chunk
  within `outposts.pressureChunks` (16, 1..64) chunks of the outpost's chunk, Euclidean circle, own faction removed
  (D-O71); territory off: a faction with a standing settlement in the same dimension within `effects.fallbackChunks` (30)
  x 16 blocks. One table per day (owner -> pressed -> count), rebuilt when the day, the number of outpost records or
  territory on/off changes (D-O72); `invalidate()`, `clear()` (in `NationsService.clear`). `Pressure.owners` set by
  `OutpostService.applySettings(svc)` each tick while `NationsConfig.territory()` (lambda over
  `svc.territory().dim(dim).engine.map.ownerAt(x, z)`), else null (R-O47: server thread only). Hooks:
  `ThreatDay.pair` offense outposts and `TerritoryAdjacency.view` outposts (feeds `BorderEffects.proximity` and the
  API's `Adjacency.outposts`) = `Pressure.near(state, content, b, a)` (were 0). Pure `outpost/Staging`: `reach` = min of
  capital distance and each standing attacker outpost in `there`'s dimension, used in `Wars.review` against
  `warDistance` (4,000), capitals-same-dimension condition kept (D-O73); `staged` = attacker outpost within
  `effects.stagingChunks` (30) x 16 blocks of a standing defender settlement in the same dimension; `interval` =
  max(1, round(base x `effects.stagingFactor` 0.75)) when staged: 5 -> 4 days, used in `Wars.day` for engagements only,
  peace talks keep the base half-way day (D-O74); inert with the module off. Wars edits told to the Capitals thread
  (outside `applyTerm` and `Cession`). Panel: `colonynations.panel.stat_settlements` second argument =
  `Outposts.outposts(state, n).size()` (was "0"). `outpost_rules/default.json` `effects` {influence 0.8, fallbackChunks
  30, stagingChunks 30, stagingFactor 0.75} from `tools/textgen/outposts.py`; `OutpostRulesDef.Effects` (stagingFactor
  clamped 0.1..1); schema updated. Config `outposts.supply` (true; gates `OutpostService.supplyDay`) and
  `outposts.pressureChunks` (16); `Outposts.Settings` gains both (9-argument constructor keeps old tests: true, 16). No
  lang keys (4,109). `EffectsTest` (6, all pass; `threatWorkedExample`: offense 0.450/0.500/0.550, proximity
  0.3479/0.3979/0.4479, threat 0.3770/0.3995/0.4220 for 0/2/4 outposts, +0.045 from 4); pure suite 664 of 664 (sandbox
  2026-12-07); no new GameTest. R-O46 (balance unmeasured until Phase 4 AI site selection), R-O47.
- Outposts Phase 3c part 1 (0.70.0-outposts3c1, PR #88, merged (merge ac7874c), CI green, 43 of 43 GameTests; branch
  `claude/project-thread-y3grm8`, commit 7f23da6 on main 386e31e; 0.68.0 = Religion PR #85): panel, map marker, payload GameTest, staffing; as-built notes in outposts design 6, 13 and 18.1. Phase 3c
  split in two (D-O75): part 2 is the Outpost window and `OutpostViewPayload`. Panel: in the `FactionPanelService`
  settlements tab a non-capital outpost shows kind `colonynations.panel.kind.outpost` in
  `colonynations.panel.settlement_row`; then `OutpostService.settlementRows(svc, rows, s)` adds a short row
  `colonynations.outpost.panel.mark` "%1$s Outpost of %2$s" (mark, parent name or "?") while the module is on (own row
  so the glyph survives `WindowNations.fit`, as the capital crown row). `OutpostService.mark()` = U+E001 in font
  `colonynations:icons` (`CapitalService.ICONS`), white. Icon: original 8x8 pixel art drawn as a character grid in
  `tools/art/outpost.py` (stone wall, dark gate, red flag), output `textures/font/outpost.png`; `font/icons.json` gains
  a second bitmap provider (ascent 7, height 8, U+E001), the crown entry unchanged. Map:
  `TerritoryPalettePayload.Marker` gains last field `boolean outpost` (after tier), set in `TerritorySync` by
  `Outposts.isOutpost(s)`; `ScreenTerritoryMap.drawMarkers` -> `drawOutpost` for a non-capital outpost (dark 7 px wall
  square, faction colour inside, backdrop when rounded, four light 2x2 corner towers, "~name" when rounded, at 3+ px
  per chunk); a capital outpost keeps the capital marker and kind, the mark row still shows (D-O77); visibility
  unchanged. GameTest: `TerritoryGameTests` sync step adds simulated outposts `cnt_outpost_a` (met faction, 64 blocks
  east of its capital) and `cnt_outpost_b` (heard-of faction); only the met one's marker is seen (outpost true, palette
  index 1); after meeting the second, its outpost is an approximate outpost marker; both removed in finally;
  `TerritorySync.Simulation` gains `markers`. Staffing (design 6 step 3): `OutpostColonies.staff(svc, s, colony)` once
  a minute in `recountAll` after `apply` for every REAL outpost with a colony; empty jobs = sum over counted huts of
  `IAssignsJob` `getModuleMax()` - `getAssignedCitizen().size()`; pure `Outposts.wantsPerson(people, cap, emptyJobs,
  idle)` = people < cap and emptyJobs > idle (D-O76); `Outposts.parentCanSend(content, parentPeople)` = parentPeople - 1
  >= `settlers.parentKeeps` (5). AI outpost: parent population - 1, outpost population = max(population, people) + 1,
  `TownKeeper` brings the person. Player outpost: REAL parent colony, `moveSettlers(state, parentColony, colony,
  colony.getCenter(), 1)` (citizen-move fallback, moving citizens stays `UNVERIFIED`). Members told
  `colonynations.outpost.staff_came` / `.staff_came_ai`. Verified against MineColonies 1.1.1420 (`IAssignsJob`,
  `IAssignsCitizen.java:34,46`, `IModuleContainer.java:220`, `IColony.java:56`). Lang keys 4,158 (4 new).
  `OutpostsTest#oneFromTheParentPerEmptyJob`; pure suite 669 of 669 (sandbox 2026-12-07). R-O48 (staffing not exercised
  on a server; in-game check), R-O49 (walled marker and glyph unseen in game; in-game check).
- Outposts Phase 3c part 2 (0.74.0-outposts3c2, PR #91, merged (merge 6316c5a), CI green, 43 of 43 GameTests (the territory timing
  GameTest failed once at p95 2302 us against its 2184 us limit and passed on the one rerun at 661 us); branch `claude/project-thread-y3grm8`, code commit
  e660a40, fix 4f1bded, merges of main c01f162 and after Religion PR #89 and Economy PR #90; main before it 0.73.0-economy1b (merge 3a8f15e)): the Outpost window; as-built notes in outposts design 13 and 18.1.
  Bookmark: `ui/TownHallTabs` loads `townhall_outpost_tab.xml` ("Outpost", stock MineColonies textures only) below the
  Nations and Government bookmarks only when `ui/OutpostClient.isOutpost(dimension, colonyId)`; it opens
  `ui/WindowOutpost` (extends `WindowNations`, first request `out`). New server-to-client
  `network/OutpostColoniesPayload(List<String> colonies)` (`colonynations:outpost_colonies`, at most 256
  "dimension|colonyId" entries, registered in `NationsNetwork`): `core/OutpostColonies.syncBookmarks` every 200 ticks
  sends each online player whose list changed (or who logged in again) `Outposts.colonyKeys(state, uuid)`, the REAL
  outposts of the player's own faction, sorted; nothing of other factions; cleared on logout (`ClientEvents`). Page:
  `core/OutpostWindow.view` served through `DiplomacyService.view` after its rank check (colony managers; the
  player's faction's own settlement), works with diplomacy off. Left: buildings n of 3 with level caps, guards and
  people of 8. Right: parent, wall rows and buttons (`GovernmentService.wallRows` takes an action prefix, "gov:" or
  "out:"), "Re-plan" (Sovereign or Lord) while no wall piece is built, supply, food sent up to sendCap x C / 100,
  influence reach `TerritoryInputs.outpostReach` (design 10.1 Dmax). Lang keys 4,224 (19 new,
  `colonynations.outpost.window.*`). `OutpostsTest#bookmarkListIsOwnRealOutpostsOnly`, `EffectsTest#outpostPageReach`;
  GameTest `aPlayerFoundsAnOutpost` also checks the bookmark list and the page rows; pure suite 686 of 686 after
  merging main (sandbox 2026-12-07). D-O78 (no `OutpostViewPayload`; the page reuses `NationsViewPayload`), D-O79 (no
  charter or abandon buttons until 5a), D-O80 (food sent is an upper bound), D-O81 (influence line in cost units);
  R-O50 (window unseen in game; in-game check design 18.1 step 10), R-O51 (bookmark up to 10 s late; at most 256).
- Outposts Phase 4 part 1 (0.79.0-outposts4, one version for all of Phase 4, PR #95, merged 2026-12-07 (merge
  b50dac1), CI green, 44 of 44 GameTests; branch `claude/project-thread-y3grm8`, commits 9689c2b feature and 67db326
  (a `start()` failure is logged, not thrown), docs 48ba2d8, merge 37c4cb5 of main 0.75.0 (Capitals PR #92, merge
  1fb3206)): AI site selection; as-built notes in outposts design 11 and 18. Roadmap row 4 split (D-O82): part 1 score,
  search, AI founding, first hut; part 2 soak (expansionist against secluded governments) and tick cost measured on a
  real server (GameTest); AI charters (design 11.4 last line, 9.4) move to 5a. Pure `outpost/SiteScore`: R, B, L, D per
  design 11.2, score per 11.3 = (wR E_w R + wL E_w L + wB E_m B + wD E_m D) / ((wR + wL) E_w + (wB + wD) E_m), weights
  0.30/0.20/0.25/0.25; purpose "resource" when the Works half of the numerator is larger, else "defense"; rel war 1,
  HOSTILE 1, UNFRIENDLY 0.8, COLD 0.6, NEUTRAL 0.4, CORDIAL 0.2, FRIENDLY/ALLIED 0, any tie (alliance,
  marriage_alliance, defensive_pact, vassal_treaty) 0, unmet faction 0.4; chance = clamp(0.3 x foundingReach, 0, 0.6)
  from `nation/Founding.foundingReach`. Pure `outpost/SiteSearch`: ring points on absolute 4-chunk grid multiples at
  Euclidean distance 12 to 30 chunks from each own settlement (152 per settlement, deduplicated), points within 12
  chunks of any own settlement skipped, spec 3.1 rules 3 and 4; R over the 7 x 7 chunks, a site skipped when its own
  chunk is unsampled or fewer than half (minSampled 0.5) of the 49 are sampled; `Job.step(deadline)` checks the time
  every 8 points; ranked by score, then x, then z; identical results for any slice size (tested). Pure
  `outpost/AiSites`: gate (Skip OFF, NOT_AI, ENDED, NO_CAPITAL, LIMIT, FUNDS, NO_HOME): funds >= 1.5 x `Outposts.cost`
  at 12 chunks; homes = ABSTRACT non-player settlements with population - 3 >= 5 in the capital's dimension; need = mean
  `Settlement.need(resource)` over ABSTRACT full settlements, 0.5 if none; seat E = stored `n.gov.effectiveness` for
  `Council.WORKS` / `Council.MARSHAL` (0.5 to 1.5, vacant 0.5), 1 with no government record. Server
  `core/OutpostSites`: queued on each AI faction's council day (`Ministries.councilDay`); founding roll before the
  search, seeded per faction and day (D-O83); search within `outposts.siteSearchMicros` (200, 50 to 5000) microseconds
  per tick, reads only `TerrainCache`/`TerrainRules` and the save, never loads or generates a chunk; foreign territory
  read every 2 chunks within ringMax + 24 of each settlement; tries up to 3 best sites with score >= 0.40 through
  `OutpostService.found`; site block = chunk centre, y = cached terrain height + 1; last 64 reports in memory only (not
  saved); a RuntimeException in a search is logged and the job dropped. First hut (`Outposts.firstHut`,
  `BuildPlanner.firstHut`, `WorldSim`): defense -> guard tower; ore or stone -> miner (D-O86); wood -> lumberjack; food
  -> fisherman; `OutpostRecord.resource` (new optional field). Data `outpost_rules/default.json` "sites" block from
  `tools/textgen/outposts.py`, `schemas/outpost_rules.schema.json` updated. Config `outposts.aiFounding` (true),
  `outposts.siteSearchMicros` (200). Command `/colonynations outpost sites <faction> [found]` (op): last report or a
  synchronous search, head line, up to 5 rows (chunk, score, R L B D, purpose), outcome reason. Lang keys 4,345 (data
  validated). `SiteSearchTest` (6); pure suite 742 of 742 (sandbox 2026-12-07). D-O84 (steep chunks count as hills),
  D-O85 (slope per chunk centre / 16; border sampled every 2 chunks), D-O87 (AI outposts need the Territory module);
  R-O52 (flat featureless land scores about 0.24, no AI outposts there), R-O53 (server path not tested in game until
  part 2; kill switch `outposts.aiFounding = false`), R-O54 (reports memory only).
- Outposts Phase 4 part 2 (same PR #95, 0.79.0-outposts4, merged, CI green; commit c52c69e): soak and in-game
  site search test; as-built notes in outposts design 11 and 18. Pure `outpost/AiSites` gains `terrain(TerritoryEngine)`
  and `context(state, content, n, dimension, engine, settings, day)` (both moved from `core/OutpostSites`) and
  `attempt(state, sites, ranked, dimension, terrain, Founder)` with records `Tried(check, outpost)`, `Attempt(outpost,
  site, outcome)` and interface `Founder` (server `OutpostService.found`, soak `Outposts.check` + `Outposts.found`);
  behaviour unchanged. D-O88 (a default): `AiSites.homes` requires the parent to hold the materials (30 wood, 20 stone)
  and the food of a founding (`Outposts.food`) besides the settlers, so a faction without them is skipped
  (`skip_no_home`) instead of searching and being refused (`refused_materials`; 22 of 67 searches in the first soak
  run). `SiteSearch.Job.step` checks the clock after every point (was every 8): worst slice 1.97 ms before, 1.08 ms
  after (first, cold run), 0.245 ms warm, against a 200 us budget. `OutpostAiSoakTest` (pure, 3): 24 AI factions (4
  each of military_order_state, sapa_empire, sultanate: tier high, founding 1.25; shogunate, clan_chiefdom,
  pharaonic_throne: low_consolidating, 0.75), valeborn culture, capitals 3,000 blocks apart, no goals, 120 days,
  synthetic terrain through a real `TerritoryEngine`; each day `EconomyDay.dawn`, `WorldSim.catchUp`,
  `Ministries.updateAi`, territory evaluation, `Outposts.refresh`, then on council days gate, roll, `SiteSearch.Job` in
  200 us slices, `AiSites.attempt`. Equal means (D-O89, a soak choice: capital topped up each dawn to settlers,
  materials, food and 3 x the founding cost): expansionist 24 outposts, 1,854 outpost-days, first on mean day 26.1;
  secluded 19, 1,333, day 56.7 (asserted high > low and first day high < low); 47 searches, 2,774 sites scored, mean
  search 0.62 ms, worst search 5.9 ms; purposes resource:food 42, resource:wood 1 (R-O56). Own economies (reported, only
  sanity asserted): expansionist 18, 693, day 77.2; secluded 17, 1,054, day 65.8; skip_no_home 65 against 40 (R-O55:
  the economies outweigh the founding drive; spec 05's "expansionist found more" holds only with equal means). Same
  seed twice, same results. GameTest `OutpostSiteGameTests#anAiFactionFindsAndFoundsAnOutpostSite` (batch
  `colonynations_outpostsite`, X 360000 Z 100000, timeout 400; AI faction "cns_sites", forest terrain cache within 36
  chunks; `OutpostSites.searchNow(act false)`, then new public hook `OutpostSites.queueForTest`; founded, purpose
  resource / wood, first hut lumberjack, worst tick < 2 ms x `RunnerSpeed.factor`), passed in CI (run 47896103969).
  Pure suite 746 of 746 (sandbox 2026-12-07). R-O53 updated (the GameTest ran green). R-O57: CI run 47893304391 on
  commit 3996dd1 had failed this GameTest with "worst tick 3.086 ms is over 2.272 ms". Cause: `OutpostSites.start()`
  built the search context (the foreign-territory scan around each home) in one tick. Fix (commit eb3f353, the last
  before the merge): `AiSites.ContextBuilder` builds it one scan row at a time, in the same 200 us slices as the
  search (`core/OutpostSites.Running.step`); the soak slices the same way. CI run 47896103969 on eb3f353 (green): 154
  points scored in 4.50 ms; the sliced search founded after 16 ticks, 3.47 ms in all, worst tick 1.611 ms (limit 2 ms
  x runner speed, calibration 1275 us, x 1.00); outpost Thalgard, first hut lumberjack. The worst tick is still 8 x
  the 200 us budget; the founding tick is counted in it and was not measured separately. An earlier green run (commit
  da5896c, 44 of 44) needed the test capital's wood need pinned (`lastNeed` wood 0.8), because the best score was
  0.390 < 0.40 with wood need 0. Pure suite after the fix: 763 of 763 (sandbox 2026-12-07).
- Outposts Phase 5a part 1 (0.83.0-outposts5a, PR #103, merged 2026-12-07 (merge b064bbf), CI green, 45 of 45 GameTests;
  branch `claude/project-thread-y3grm8`): outposts without a real colony change hands, are abandoned and chartered;
  as-built notes in outposts design 9.5. Feature commit on main b50dac1, then a merge of main de69aea
  (0.80.0-capitals5a); after it Capitals PR #102 took 0.84.0 (merge b72a50a) and Economy PR #101 took
  0.85.0-economy2b (merge 5b7e219); Capitals PR #104 took 0.86.0-capitals6 (merge 52e65fe), so part 2 is 0.87.0.
  Phase 5a split (D-O90): part 1 is outposts without a real colony (never materialized), on faction records only; part
  2 is real colonies (`IPermissions#setOwner`, ranks, citizens home, `captureStep` for players, outposts as siege
  objectives, `abandonMode` RUINS/REMOVE, `aiCapturesPlayerOutposts`, `playerSurrender`), the player's charter and
  abandon buttons, and the GameTests "capture transfers ownership" and "abandonment returns citizens and loses no
  items". New pure `outpost/Fates`: `Settings(capture, charter, charterDays, charterEmeralds)`, defaults true, true,
  10, 100 (static volatile `settings`). `mayTake(outpost, captor)`: module on, `capture` on, captor not ended, outpost
  standing (not RUIN), no real colony; every government may hold outposts until Phase 5b's forms (`allowsOutposts`,
  D-O91). `taken(state, outpost, from, how, day)`: the record gets `capturedFrom` and `heldSince` = day, the parent
  becomes the new owner's nearest standing non-outpost settlement (`Outposts.nearestParent`, D-O92), charter progress,
  `unpaidDays` and `lowMoraleDays` are reset, `wallTarget` is lowered to `wallLevel` and `wallStop` is cleared. `RULE`
  is the `Cession.outpostRule` while the module runs; `listener(contentSupplier)` is a `Cession.Listener`: for an
  outpost the loser gets every casus belli with source `settlement_lost` (that is `claim`) against the winner via
  `Wars.fromSource`, and the record is `taken` ("captured" for goal `siege`, else "ceded"). Surrender (design 9.2):
  `givesUp` = AI owner and `lowMoraleDays` >= 3; `surrenderTo(state, outpost, owner, nearChunks)` = of the factions at
  war with the owner that own chunks within 16 chunks, the one with the most chunks, then the smaller id, that
  `mayTake` (D-O94); `surrender(...)` moves the record with `Factions.moveSettlement`. Abandonment (9.3): `unpaid` =
  AI owner and `unpaidDays` >= 30; `abandon(state, outpost, reason, day)`: people and stocks go to the parent (else
  the owner's nearest standing non-outpost settlement; with none they stay), state RUIN, faction history
  `outpost_abandoned`; false for a real colony or a ruin (D-O93); reasons abandoned, surrendered, unpaid. Charter
  (9.4): `connected` (AI: a chain of finished `FactionRoad`s from the outpost to a standing non-outpost settlement of
  the faction, also through its other outposts; player faction: not cut off), `charterBlock` (off, ruin, real, road,
  days; days = day - `heldSince` >= 10), `charterCost` 100, `charter` (needs funds >= cost, pays through
  `Treasury.spend(..., Category.OUTPOST)`, clears `kind` and `role`, keeps the record with `OutpostRecord.charteredDay`
  (design 9.4: `Outposts.record` returns null for a non-outpost, `Outposts.chartered` gives the kept record,
  `Outposts.refresh` keeps it, `WallDay` rates the wall without raising it, `WorldSim` keeps its term in defense),
  history `outpost_chartered`),
  `aiCharter` (funds >= `charterFunds` 2 x cost; at most one per council day, lowest id first) (D-O95). `Change(kind,
  settlement, from, to, reason, paid, day)` records wait in `Fates.drain()`; kinds captured, ceded, surrendered,
  abandoned, chartered. `war/Cession` (agreed with the Capitals thread 2026-12-07; `capture_capital` behaviour and the
  order of `Cession.LISTENERS` unchanged; `Cession.reset()` still restores `NO_OUTPOSTS`): constants
  `BORDER_SETTLEMENT` and `SIEGE`; `cedes(goal)` (capture_capital or border_settlement); `target(...)` for
  `border_settlement` gives `nearestOutpost(state, winner, loser)`, the loser's outpost that `allowed` lets go,
  nearest (straight chunks, same dimension) any standing settlement of the winner, ties by id; `capture(state, winner,
  loser, s, day)`: AI against AI, an outpost that `allowed` lets go changes faction at once with goal `siege`; false
  otherwise. `war/Wars`: the two `CAPTURE_CAPITAL` goal checks (in `check` and `best`) now use `Cession.cedes(goal)`;
  at a won siege between AI factions `Cession.capture` is tried first, and only if it returns false the settlement
  joins `w.occupied` (D-O96: +15 siege score, no daily occupation points, no liberation by battle). Data:
  `tools/textgen/war.py` war goal `border_settlement` now `available: true` (was false, "Territory borders (03) and
  Outposts (05)"); `outpost_rules/default.json` new block `fate` {surrenderDays 3, surrenderChunks 16,
  abandonUnpaidDays 30, charterFunds 2} (`OutpostRulesDef.Fate`, `tools/textgen/outposts.py`,
  `schemas/outpost_rules.schema.json`). Config section `outposts`, new keys `capture` (true), `charter` (true),
  `charterDays` (10, 0..365), `charterEmeralds` (100.0, 0..100000); `NationsConfig.fateSettings()`. Server
  `core/OutpostService`: `applySettings(svc)` (every tick) sets `Fates.settings`, sets `Cession.outpostRule` to
  `Fates.RULE` while the module is on (else `NO_OUTPOSTS`), adds the listener once per server and posts pending
  changes (`postFates`); `clear()` (called from `NationsService.clear`) removes the listener. `fateDay(svc)` runs each
  dawn after `supplyDay` while the module is on, for AI outposts without a real colony: an unpaid one is abandoned
  ("unpaid"); one that gives up surrenders to `surrenderTo(... nearChunks(svc, s, 16))` if the owner keeps another
  settlement, else it is abandoned ("surrendered"); `Factions.checkCapitals` posted when an outpost became a ruin; AI
  factions on their council day (`Ministries.councilDay`) run `Fates.aiCharter`. `nearChunks`: with the Territory
  module, chunk owners in a Euclidean circle of the radius around the outpost's chunk (own faction left out); without
  it, factions with a standing settlement within the radius (1 each). API events (package `api/event`):
  `OutpostCapturedEvent(settlementId, fromFactionId, toFactionId, how)` (how: captured, ceded, surrendered),
  `OutpostAbandonedEvent(settlementId, factionId, reason)`, `OutpostCharteredEvent(settlementId, factionId, paid)`;
  log line `[colonynations] outpost <name>: <kind> ...`; online members of a player faction on either side are told
  (`colonynations.outpost.fate.<kind>`). `faction/FactionEvent`: `OUTPOST_ABANDONED` "outpost_abandoned",
  `OUTPOST_CHARTERED` "outpost_chartered". Lang keys 4,778 after merging main (7 new:
  `colonynations.faction.history.outpost_abandoned`, `.outpost_chartered`,
  `colonynations.outpost.fate.captured|ceded|surrendered|abandoned|chartered`). `war/OutpostFatesTest` (6, all pass):
  `border_settlement` cedes the outpost nearest the winner; without an outpost or with the rule off
  `border_settlement` is not offered; a siege takes an outpost instead of occupying it; a starving garrison surrenders
  to an enemy nearby, else abandons the outpost; an AI outpost unpaid for thirty days is abandoned; an AI faction
  charters an outpost with a road after ten days with twice the cost. Pure suite before merging main: 769 tests, 768
  passed; the 1 failure was a mistake in the new test (wrong war goal) and passed after the fix (6 of 6); after merging main
  and the charter fix (`WallDayTest#aCharteredOutpostKeepsItsWallAndItsTermInDefense`) 782 of 782 (sandbox 2026-12-07). No GameTest
  in part 1 (R-O59). D-O90 to D-O96; R-O58 (outposts are usually the weakest siege target, so AI wars may trade them
  often; unmeasured until the 5b soak), R-O59, R-O60 (the history line of an abandoned outpost does not say why); text
  in `mods-src/colonynations/docs/outposts/risks-and-questions.md`.
- Outposts Phase 5a part 2 (0.87.0-outposts5a2; PR #105, merged 2026-12-07 (merge 5e01593), CI green, 49 of 49
  GameTests (run 47940814590 on head 3f589bc); branch `claude/project-thread-y3grm8`):
  outposts with a real colony change hands and are abandoned; as-built notes in outposts design 9.6 (R-O61 fix in
  11.6, config in 16, tests in 18). Commits b2d989a (fix) and d2c8f37 (feature), then merge 39a94c2 of main b72a50a
  (Capitals PR #102, 0.84.0-capitals5b), merge 6732b7d of main 5b7e219 (Economy PR #101, 0.85.0-economy2b) and merge
  3f589bc of main 52e65fe (Capitals PR #104, 0.86.0-capitals6), which took 0.87.0. Phase 5a is now three parts (D-O99): part 3 = the player's charter and abandon buttons (Outpost window and
  Government page) and the charter of a real outpost (lifting the cap: `PLACE_HUTS` back to MineColonies' defaults,
  "move in" restored); then 5b. Pure `outpost/Fates`: `Settings(capture, charter, charterDays, charterEmeralds,
  aiTakesPlayers, playerSurrender, realColonies)`, defaults true, true, 10, 100, true, false, false;
  `withRealColonies(boolean)`; `realColonies` is not a config key (`OutpostService.applySettings` turns it on; pure
  tests and soaks keep part 1's rule). `mayTake(outpost, captor)`: module on, `capture` on, captor standing, an
  outpost, not RUIN, not MATERIALIZING; a real colony only with `realColonies`; a player's faction only a real outpost;
  an AI a player's outpost only with `aiTakesPlayers` (D-O97). `transfer(state, content, outpost, from, to, how, day,
  changes)`: `Factions.moveSettlement`, then `Factions.checkCapitals` (an outpost that was its faction's capital passes
  the capital on, as a cession does; agreed with the Capitals thread 2026-12-07), the loser gets the casus belli of
  source `settlement_lost` (`claim`), `playerOwned` = the new faction is a player's, `ownerUuid` = that faction's
  `ownerUuid` (its Sovereign) or null, then `taken`; an overload without `changes` queues them for
  `Fates.drainFactions()`. `surrender(...)` = `transfer` with how "surrendered". `capturedInWar(state, content, w,
  captor, loser, s, day)`: after a player's faction held an AI outpost's Town Hall area (`Sieges.captured` +15, +25 for
  a capital), the outpost is removed from `w.heldBy(captor)` and goes through `transfer(..., "captured")`; false (stays
  occupied) when `mayTake` refuses or it is the loser's last settlement. `givesUp`: AI owner, or a player's with
  `playerSurrender`; `lowMoraleDays` >= 3. `home(state, outpost)`: the parent while it is a standing non-outpost
  settlement of the same faction, else `Outposts.nearestParent`, else null. `abandon` refuses a non-outpost, a RUIN and
  a MATERIALIZING colony (was: any real colony); a real colony's people are moved by the server. War:
  `Sieges.outpostTarget(state, besieger, player)` (AI besieger, player target with more than one holding; of the
  player's outposts `mayTake` allows, the one nearest any of the AI's standing settlements, straight chunks, same
  dimension, ties by id; else null); `Sieges.besiegeOutpost(state, content, w, besieger, player, o, sb, so, u, day)`:
  `w.sieges++`, local = `Wars.power(o)` x `Wars.factor(content, player)`, held = 1.25 x local + 0.5 x max(0, so -
  local), P = `Wars.chance(sb, held)`; won (u < P): +15 (+25 the player's capital), `Fates.transfer(..., "captured")`
  (queued), log "outpost_taken", news SIEGE_WON, the player's colony loses no people; lost: -8, the AI loses people
  (`Wars.casualties` of its largest settlement, `LOSER_CASUALTIES`), the player takes captives (`Captives.take`), log
  "outpost_held", news SIEGE_LOST. `Wars.engage` AI-against-player branch: after the joint-project objective
  (unchanged), an AI besieger ahead (p >= 0.5 for it) besieges `outpostTarget` when there is one, else a battle as
  before; raids still alternate (D-O100). `Cession.allowed`: for an outpost the REAL and MATERIALIZING refusals are
  left to `Cession.outpostRule` (`Fates.RULE` = `mayTake`); other settlements unchanged (R-C42 still holds); agreed with
  Capitals 2026-12-07. `core/WarService`: CAPTURED calls `Fates.capturedInWar` after `Sieges.captured`; `announce`
  posts `Fates.drainFactions()` right after `Cession.drain()`. Server: `OutpostService.applySettings` sets
  `Fates.settings = NationsConfig.fateSettings().withRealColonies(true)`; `postFates` (each tick) posts
  `Fates.drainFactions()` through `svc.factions().post`, then calls `OutpostFates.apply` for each `Fates.Change` before
  the event, log line and messages (`clear()` drains too); `fateDay` (dawn) now also takes outposts with a real colony
  (skips non-outposts, RUIN, MATERIALIZING), unpaid stays AI only, giving up per `givesUp`, no own `checkCapitals`
  (`transfer` does it). New `core/OutpostFates`: `apply(svc, change)` only for `colonyId >= 0`; captured, ceded,
  surrendered: `handOver(svc, s, newFaction)`; abandoned: `leave(svc, s, abandonMode)`; a RuntimeException is logged.
  `handOver` (D-O98): owner = `FakeOwners.get(level, to)`, the new faction's FakePlayer, player factions too (as at the
  charter, `OutpostService.foundForPlayer`); `IPermissions#setOwner` when different (MineColonies
  `Permissions.java:498-511`: removes the old owner from the player list, sets owner name and UUID, `fullyAbandoned`
  false; needs only `getName` and `getUUID`); the FakePlayer removed from important players and close subscribers;
  every other player in `getPlayers()` removed (`removePlayer`); `Settlement.grantedRanks` and `hostileTo` cleared;
  `FactionService.syncRanks()` (Sovereign and Lords Officer, Members Friend); `WarService.syncHostile` while the war
  runs; `OutpostColonies.apply` re-applies the hut cap; log "[colonynations] outpost <name>: colony <id> handed to
  <faction> (<n> rank(s) taken away)". `leave(svc, s, mode)` (design 9.3): no colony gives "no_colony"; home =
  `Fates.home`; a REAL home colony gets every citizen through `OutpostColonies.moveAll` (sorted by id, children and
  captives too; the citizen-move fallback of ground-truth section 7: name, gender, skills, saturation, inventory,
  spawned at the home's Town Hall or centre; with a home id the child flag and captive mark go along; items that do not
  fit dropped at the home's hall); a simulated home gets the people added to its population; then `Removal.emptyOut`
  (now public; any citizen left removed without dying, "move in" off), population 0. RUINS (default): colony,
  buildings and containers stay, members keep their ranks to empty it ("ruins"); REMOVE: `colonyId` -1 and
  `deleteColonyByDimension(id, false, dim)` (hut blocks removed, inventories drop as items; "removed"). Config section
  `outposts`: `abandonMode` (RUINS|REMOVE, default RUINS, the existing `NationsConfig.Removal` enum),
  `playerSurrender` (false), `aiCapturesPlayerOutposts` (true; AI wars against players need
  `government.war.againstPlayers`, default off); no new lang keys. R-O61 fix (Phase 4 site search; main's push run
  47934916108 on merge b064bbf failed `anaifactionfindsandfoundsanoutpostsite` with "worst tick 2.811 ms is over 2.000
  ms"): `core/OutpostSites.tick` no longer founds in the tick that finishes the search; `Running.searched` is set and
  the next tick runs `finish` alone, measured as `OutpostSites.worstFoundNanos()` (new public getter, reset by
  `queueForTest` and `clear`); `worstTickNanos` and the report's `nanos` count the search only. GameTest
  `OutpostSiteGameTests#anAiFactionFindsAndFoundsAnOutpostSite`: search ticks < 2 ms x `RunnerSpeed.factor`, the
  founding tick logged and held above 0 and below 10 ms x factor (a game choice: a fifth of a 50 ms tick, at most once
  per council day); earlier, with the founding counted in, 1.611 ms (PR #95 run 47896103969) and 1.493 ms (PR #103 run
  47903234232). Tests: pure `war/OutpostFatesRealTest` (6); `war/OutpostFatesTest` (6, `Settings` with 7 arguments,
  the unpaid test ends on "never while its colony is being pasted"); pure suite 788 of 788 before merging main b72a50a
  (sandbox 2026-12-07), 800 of 800 after merging main 5b7e219. GameTests `OutpostFateGameTests` (batch `colonynations_outpostfate`, X 440000, timeout 600
  each): `captureTransfersOwnership` (Z 60000: "CNFateHolder" founds an outpost 20 chunks east; AI faction "cnf_ai";
  `government.war.againstPlayers` on for the test and restored; `besiegeOutpost` with a fixed roll u = 0 moves it to
  the AI: owner the AI's FakePlayer, founder without Officer or Owner rank, `grantedRanks` empty, `capturedFrom`,
  parent the AI capital, no bookmark, `claim` for the player, 3 people; then repeated `captureStep(60 s)` with the
  founder in the Town Hall area takes it back: owner the player faction's FakePlayer, founder an Officer in
  `grantedRanks`, parent the player's colony, bookmark back, 3 people) and `abandonmentReturnsCitizensAndLosesNoItems`
  (Z 100000: "CNFateLeaver", a chest with 10 bread by the hub, a settler carrying 5 bread; `Fates.abandon(...,
  "abandoned")`, what part 3's button will call, gives a RUIN with 0 people, the parent 8 again with every settler's
  name and the 5 bread, the colony and Town Hall block still there, the chest still 10 bread, no item entity within 48
  blocks of the hub or the parent, "move in" off, the founder still a member, not a holding, no bookmark, history
  `outpost_abandoned`); both passed in CI (run 47940814590; in it the site search GameTest measured a worst search
  tick of 0.215 ms and a founding tick of 1.095 ms); REMOVE mode not GameTested. D-O97 to D-O100; R-O61 (the founding
  counted in the search's worst tick, fixed), R-O62 (a moved citizen is a new citizen: job, home, happiness history and
  Colony Relations' relationships do not go with it; what else MineColonies carries is `UNVERIFIED`), R-O63 (REMOVE not
  GameTested; dropped hut inventories vanish after 6,000 ticks unless picked up), R-O64 (the AI's siege choice in
  `Wars.engage` is covered by the pure test only), R-O65 (an AI faction running a former player outpost is not tested in
  game beyond the hand-over); R-O59 resolved by the two GameTests.
- Outposts Phase 5a part 3 (0.89.0-outposts5a3; PR #108, merged (merge 08b8952), CI green, 50 of 50 GameTests (run
  47945802553); 0.88.0 went to Economy PR #106 (merge bf528e3); branch `claude/project-thread-y3grm8`, commit 382bdd7
  on merge 5e01593): the player's charter and
  abandon buttons and the charter of a real outpost (D-O99); as-built notes in outposts design 9.7 (tests in 18,
  in-game checks 11 and 12 in 18.1). Pure `outpost/Fates`: `charterBlock` reasons off, ruin, materializing (new), real
  (only while `Settings.realColonies` is off: pure tests and soaks; the server turns it on, so real outposts are
  chartered there), road, days; `charterItems()` = `Outposts.emeraldItems(charterCost())`, 100 emerald items (players
  hold no abstract emeralds, D-O25); `charter` (AI and pure test path: treasury, `Category.OUTPOST`) calls new public
  `completeCharter(state, n, outpost, day, paid)` (re-checks `charterBlock`, keeps the record with `charteredDay`,
  drops a wall level being raised, resets morale, readiness, guards and `realHuts`, clears kind and role,
  `Pressure.invalidate()`, history `OUTPOST_CHARTERED`, Change "chartered" with paid); new `playerCharterBlock(state, n,
  uuid, outpost, day, emeraldItems)` (off, rank via `Outposts.mayCharter`, then `charterBlock`'s reasons, then
  emeralds) and `playerAbandonBlock(state, n, uuid, outpost)` (off, rank, ruin, materializing, no_home when
  `Fates.home` is null); the abandonment is the existing `Fates.abandon(..., "abandoned", day)`; `aiCharter` also
  charters real outposts on the server. Server: `OutpostFates.apply` case "chartered" -> `lift(svc, s)` ->
  new public `OutpostColonies.lift(svc, s, colony)` (kept record via `Outposts.chartered`; every `PLACE_HUTS` the cap
  took given back with `HutCap.permissions(false, false, ranks, r.placeHutsOff, -1)`, the uninstall path's rule;
  `r.placeHutsOff` cleared; "move in" on through `moveInOn`, MineColonies' default true, `BuildingModules.java:525` at
  tag v1.21.1-1.1.1420; returns ranks given back or -1); log "[colonynations] settlement <name>: colony <id>
  chartered, the outpost cap lifted (...)". Hub cap, allowed huts, level caps and population cap stop because it is no
  longer an outpost; the Outpost bookmark goes. D-O101 (default, flagged for Scott): the colony stays owned by the
  faction's FakePlayer and the Sovereign and Lords stay Officers (MineColonies looks a player's colony up by owner and
  expects one: `ColonyManager#getIColonyByOwner`, `CreateColonyMessage.java:157` at tag v1.21.1-1.1.1420). UI:
  `GovernmentService.fateRows(rows, player, self, o, r, prefix)` on the Government page's Outposts list ("gov:") and in
  the Outpost window ("out:", header "Charter or abandon"): "Charter" (100 emerald items from the inventory, as the
  wall fee) or the reason line (days, emeralds, road, ruin, materializing, real; nothing for off and rank); "Abandon"
  asks, then a WARN line per `abandonMode` and "Confirm" within 600 ticks (`ABANDON_CONFIRM_TICKS`, 30 s), else "The
  confirmation for <name> ran out; press Abandon again."; no_home shows a WARN line instead. Requests
  `gov:`/`out:` `outpost_charter:<id>`, `outpost_abandon:<id>`, `outpost_abandon_confirm:<id>`, all re-checked on the
  server. 24 lang keys in `tools/textgen/outposts.py` (4,858). Tests: `war/OutpostFatesRealTest` +3 (now 9); pure
  suite 803 of 803 (sandbox 2026-12-07, on top of main 5e01593); GameTest `abandonmentReturnsCitizensAndLosesNoItems` now
  presses "Abandon" then "Confirm"; new `OutpostFateGameTests#charterLiftsTheOutpostCap` (Z 140000, "CNFateCharter":
  days and emeralds refusals, then chartered with 100 emeralds; next tick `PLACE_HUTS` back for the Officer rank,
  "move in" on, no bookmark, owner still the faction's FakePlayer, founder still Officer, 3 people); both passed in CI
  (run 47945802553).
  R-O66 (charter paid in emerald items, not Economy's player treasury), R-O67 (MineColonies' Town Hall still shows the
  FakePlayer as owner), R-O68 (pending "Abandon" kept in memory only, forgotten at a restart). In game for Scott:
  "Charter" on an outpost held 10 days with 100 emeralds, then a 4th hut; "Abandon", then "Confirm".
- Outposts Phase 5b part 1 (0.92.0-outposts5b1, after Economy PR #109, 0.90.0, merge 0be1207, and Capitals PR #110, 0.91.0, merge 7f988b0; branch `claude/project-thread-y3grm8`, restarted from main 08b8952, commit
  5faec1a, then merge f5feeba of main 13975fe (Capitals PR #107, tests and docs, no version bump); PR #111, merged
  2026-12-08 (merge dc48b3a), CI green on head a0c5a18 (run 47955661893, 52 of 52 GameTests; the first run,
  47951234379, failed only the known flaky `ProvisionGameTests` WAIT_CROPS stage, unrelated)):
  government outpost forms, their game effects, `allowsOutposts` and the codex; as-built notes in outposts design 12.1
  (and 7.8, 8.4, 9.1, 10.3, 11.3, 13, 14, 18; in-game check 13 in 18.1). Phase 5b is now three parts (D-O102): part 2
  government-keyed wall styles for sunreach and jadecourt and the optional compact hub style; part 3 the soak (R-O58),
  risk register update and spec 05 completion report. Data `outpost_forms/<government>.json` (13 files from
  `tools/textgen/outposts.py`: `OUTPOST_FORMS`, `outpost_form()`, `OUTPOST_FORM_FILES`, `FORM_BUILDING_ROLES`,
  `FORM_NAMES`, `FIT_NAMES`, `FORM_NOTES`, `FORM_LANG`, `form_buildings()`; schema `outpost_forms.schema.json`: fit
  supported/partial/corrected/departure/none, basis `^basis-outposts O[0-9]+$`, bonus keys garrison, sendCap, link,
  coastal, staging): military_order_state convent_castle (supported, O1, O3, O4; garrison 1.5, hut cn_temple),
  sapa_empire tambo (supported, O5, O6; sendCap 4), jarldom longphort (partial, O7, O8; coastal, staging 1.5),
  merchant_republic port_of_call (corrected, O10, O11, O12; coastal, hut cn_market), shogunate sekisho (departure, O13
  to O17; link 2.0), monarchy siege_castle (partial, O18, O19), pharaonic_throne colonial_settlement (supported, O20,
  O21; wall material `UNVERIFIED` in the note), polis frontier_fort (supported, O23, O24, O25), sultanate palanka
  (supported, O26, O27, "partial in period" in the note; link 1.5); clan_chiefdom, holy_lordship,
  ecclesiastical_principality, mining_free_town "generic", fit none, `available: false`; every form `allowsOutposts:
  true` (D-O22). `outpost_buildings/military_order_state.json` and `merchant_republic.json`: the default 11 huts plus
  the form's hut (maxLevel 3; role enum gains "trade"). `outpost_rules` `sites.inlandFactor` 0.5 (clamped in `repair`,
  which now also replaces a null `sites`). Java: `data/OutpostFormDef` (`Bonus` defaults garrison 1.0, sendCap 0 = the
  rules', link 1.0, coastal false, staging 1.0; `sendCap(Supply rules)`; `repair()` clamps 0..10; `generic(government)`);
  `Content.outpostForm(government)` (own file else generic, never null); `Content.wallStyle` honours a form's
  `wallStyle` first (D-O13). Effects (game balance, D-O103): `WallBuild.rating(..., garrisonFactor)`, `WallDay.rate(content,
  s, r, government)` (old 3-arg = 1.0; `OutpostWallWorks`, `GovernmentService.wallRows`, `OutpostCommands` use it);
  `Supply.day(..., sendCap)` via `OutpostService.supplyDay` and the Outpost window's food line; `SiteScore.score(...,
  linkWeight)` (wL x weight in numerator and denominator); `SiteSearch.Context` `linkWeight`, `coastal` (7-arg
  constructor kept): no sampled river, lake or ocean chunk within `sites.window` 3 -> score x `inlandFactor` (R-O69);
  `AiSites.ContextBuilder` reads the form; `Staging.stagingChunks(content, attacker)` used by `staged`. Not built: Sapa
  network road, Merchant trade income, Shogunate seclusion bonus. `allowsOutposts` false (datapack only):
  `Outposts.Failure.FORM` (after ENDED), `AiSites.Skip.FORM` (`skip_form`), `Fates.formAllows` (static volatile
  `Predicate<Nation>`, set by `OutpostService.applySettings` when the content changes, reset by `clear`) in `mayTake`.
  Codex (D-O104): pure `outpost/Forms.codex(content, government)` -> `GovernmentService.formRows` on the Government
  page's Outposts page (after the page note, before the outpost rows) and at the end of the Outpost window's left
  column; every effect line starts "Game effect:". Validator `outpost_form_checks` (after `wall_style_checks`; its first
  run caught the Military Order note missing O4, fixed); `OUTPOST_FAILURES` gains "form". 43 lang keys (4,866 ->
  4,909). Tests: `TestContent.with(folder, id, json)`; `outpost/FormsTest` (9); related classes 53 tests pass; pure
  suite 817 of 817 (sandbox 2026-12-08, before merging main 13975fe) and 818 of 818 after it and 821 of 821 after merging main 0be1207 (Economy PR #109) and 827 of 827 after merging main 7f988b0 (Capitals PR #110); no new GameTest. R-O69 ("by water" = any sampled
  water chunk within 3 chunks, a game number), R-O70 (codex rows and form huts unseen in game; AI Merchant Republic
  outposts never build a market). In game for Scott (design 18.1 check 13): the codex rows; a temple in a Military Order
  outpost; a market in a Merchant Republic outpost.
- Outposts Phase 5b part 2 (0.96.0-outposts5b2; 0.93.0 went to Economy PR #112, merge 622bf5d, 0.94.0 to Capitals PR #113, merge 446b23b, and 0.95.0 to Economy PR #115, merge 8161478; branch `claude/project-thread-y3grm8`,
  restarted from main dc48b3a after PR #111 merged, commit d148d15, then a merge of main 446b23b; PR #114, merged
  (merge 48ae282), CI green): government wall styles for
  sunreach and jadecourt; as-built notes in outposts design 12.2 (and 2.2, 5.5, 7.6, 7.7, 7.9, 13, 14, 17, 18; in-game
  check 14 in 18.1). `wall_styles/<id>.json` (9 files from `tools/textgen/outposts.py`; schema `wall_style.schema.json`
  gains `named`): polis (O25) level 1 rubble enclosure (cobblestone, 2 high, no crenels), level 2 limestone-faced wall
  (andesite body on a cobblestone footing, 4 high), towers andesite on cobblestone; sultanate (O26) palanka (three
  blocks wide, oak logs on both faces, dirt between, 3 high, dirt bank row), tall palanka (coarse dirt core and bank, 5
  high), towers oak logs on coarse dirt; shogunate (O15, O17) wooden barrier (dark oak log posts on a dirt bank),
  granite wall (4 high), towers granite (a walled outpost stays a departure, D-O23 unchanged); holy_lordship (O29, home
  sites) wooden palisade (jungle logs on a dirt bank), masonry wall with a palisade (cobblestone 3 high, 2 rows of
  jungle logs on top, 5 high), towers cobblestone; sapa_empire (O6) low cut-block wall (stone bricks, 2 high),
  cut-block wall three blocks thick (stone brick faces, cobblestone core, 4 high), towers stone bricks. Pharaonic
  Throne generic (Old Kingdom material `UNVERIFIED`, O21); Merchant Republic its culture's style. Lookup unchanged
  (`Content.wallStyle(culture, government)`: form's `wallStyle`, else the government's, else the culture's, else
  generic, D-O13); a government style wins in any culture. Stand-ins (andesite for gray limestone, stone bricks for cut
  blocks, cobblestone for Maya masonry, dark oak and jungle logs, oak logs for the palanka) are look choices (D-O107).
  Per-piece materials for simulated building (levels 1, 2, 3) keep each level's generic total: polis stone 6, 12, 36;
  sultanate wood 6, 12, 36; holy_lordship wood 6, then stone 8 + wood 4, then stone 30 + wood 6; sapa_empire stone 6,
  12, 36; shogunate the default. Level names: `WallStyleDef.Level.named`, `WallStyleDef.levelKey(style, level)`
  (`colonynations.wall_style.<style>.level.<level>`, else `colonynations.wall.level.<level>`), used by
  `GovernmentService` wall rows (Government page and Outpost window) and `/colonynations outpost wall` lines; new row
  `colonynations.gov.outposts.wall.style` "Wall style: %1$s"; 20 lang keys (4,944 after the rebase on main). D-O105:
  `OutpostRecord.wallStyle` (additive, record version 1, schema 2); `WallDay.pin(content, nation, record)` pins the
  faction's style when a level starts on a wall with no piece, clears it while no piece stands and nothing is raised,
  pins a standing wall without a pin (saved before this part) to `content.wallStyle(culture, null)`; `WallDay.style` read-only; called by `WallDay.day`, `WallDay.build` and
  `OutpostWallWorks.style` (every build, paste, repair and check), so a capture (`Fates.taken`) or a reform
  (`Governments.reform`) no longer rebuilds a standing wall in another style. `tools/blueprints/gen_walls.py`: shapes
  `palisade`, `masonry` (`crenels`, `top`, `height`), `thick` (`outer`, `core`, `bank`); gate opening max(2, height -
  1), no lintel on a wall 2 high; optional `tower` materials; logs upright; 137 files (61 existing byte-identical,
  `--check` in CI). Validator `wall_style_checks`: a named level needs its lang name; one style per government. Not
  built: the compact hub style (D-O106; the faction style's Town Hall meets the deliverable). Tests:
  `outpost/WallStylesTest` (6); `WallBuildTest` style test (polis -> polis, pharaonic -> generic, 9 styles); GameTest
  `OutpostWallBuildGameTests#theWallBlueprintsLoadFromTheJar` loads 135 blueprints, timeout 400 -> 800 ticks; pure
  suite 824 of 824 (sandbox 2026-12-08, before rebasing onto main) and 833 of 833 after it, 849 of 849 after merging main 446b23b and 856 of 856 after merging main 8161478 (Economy PR #115). R-O71 (new
  shapes unseen in game; thick walls fill rows 1 to 3 of the cell), R-O72 (a wall saved before this part assumed in its culture's
  style). In game for Scott (design 18.1 check 14): an outpost of each of the five governments raised to level 3;
  shapes, gates, towers, wall rows.
- Outposts Phase 5b part 3 (0.97.0-outposts5b3, provisional: the next free minor on `main` when it merges; PR #118):
  the soak, the risk register update and the spec 05 completion report (D-O102); as-built notes in outposts design
  9.8, 18 and 18.2, report `mods-src/colonynations/docs/outposts/completion-report.md`. Pure `outpost/Fates.dawn`
  (the whole dawn fate step; per outpost: depopulated, else unpaid, else gives up -> surrender or abandon; then
  `Factions.checkCapitals` and AI charters) and `outpost/Supply.dawn` (`Supply.Result` per outpost), which
  `core/OutpostService.fateDay` and `supplyDay` now call (behaviour unchanged), so the soak runs the server's own
  steps. New `Fates.depopulated` (population below `EconomyRules.ABANDON_POPULATION` 2) and abandon reason
  "depopulated". D-O108: `faction/Network` migration skips outposts, as source and destination. D-O109: `sim/Economy`'s
  ruin rule skips outposts while the module is on; `Fates.dawn` abandons them as "depopulated" (no silent ruin). Pure
  `outpost/OutpostSoakTest` (3: 12 AI factions, 200 days, forced `border_settlement` wars; default, charters off,
  determinism): default 27 founded, 17 chartered, 4 ruins, 6 standing, 3 sieges all on outposts; charters off 17
  founded, 7 captured, 10 standing; worst outpost dawn 2.297 ms. R-O58 measured (outposts are the usual siege target;
  kept), R-O73 (AI factions charter most outposts within about 10 days; question for Scott), R-O74 (the threat term
  is small in play). New unit tests `OutpostFatesTest#aDepopulatedOutpostIsAbandonedAtDawnWithItsPeopleSentHome`,
  `OutpostsTest#theEconomyLeavesADepopulatedOutpostToItsFateWhileTheModuleRuns`; pure suite 861 of 861; no new
  GameTest. With it spec 05 is complete, pending Scott's in-game checks (outposts design 18.1) and his answers to the
  questions in the completion report. (Phase 0 plans for 05 to 08 in the cloud project's shared notes folder
  `notes/factions-plans/`, not in the repo.)
- Expansion border (0.104.0-border, Outposts thread, Scott 2026-12-08 05:19Z/05:20Z/05:40Z):
  `territory/ExpansionBorder` (pure). A new settlement must lie within min(5 x a holding's territory border radius
  (`TerritoryInputs.borderRadius`), 15 chunks) of one of the faction's standing settlements or outposts in that
  dimension; a new outpost within twice that (30 chunks) and still `outposts.maxDistanceChunks` 30 (Scott kept it).
  First holding in a dimension free; existing settlements kept. Hooks: `Founding.joinable` (replaces joinDistance
  while on), `Outposts.check` failure `BORDER`, `core/ExpansionBorderGuard` (player Town Hall by hand: cancel
  RightClickBlock at LOWEST; build tool: taken up at tick end, item back). Config `factions.expansionBorder`,
  `expansionBorderMultiplier`, `expansionBorderMaxChunks`, `outpostBorderMultiplier`, `outpostBorderReplacesMaxDistance`
  (false). `allows(..., exceptId)` for the Sites thread's rescreen. Docs `docs/territory/expansion-border.md`,
  D-T15..D-T19, R-T26..R-T29. FactionSoakTest and the events GameTest soak found with it off. PR #126 merged 8ce359c,
  CI 55 of 55 GameTests. Installed 2026-12-08 in "MineColonies Addons Test" (jar 5,785,538 bytes, SHA-256 6422F521...21569359,
  main run 48002076686; backup `colonynations-update-20261207-2335` with the 0.103.0-capitals11 jar, configs, 4 worlds). Not played yet.
