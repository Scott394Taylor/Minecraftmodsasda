# Settlement and Diplomacy Overhaul (spec 10): roadmap

2026-12-08. Phases follow spec 10 deliverable 9. Each code phase is one or more PRs from branch
`claude/project-thread-8q7wme`, merged by this thread once every check is green (Scott, 2026-12-08 08:38Z). Each code
PR takes the next free minor version on `main` when it merges `main` before its final CI (the shared rule of the
faction threads) and messages the Outposts, Economy, Religion, Capitals and Realm Ledger threads before merging. Phase
0 is docs only and changes no version. Every phase keeps its switch off-able (Rule 8) and leaves the world loadable
with the switch off.

| Phase | Content | Depends on | Exit criteria |
|---|---|---|---|
| 0 | Ground truth, design with formulas and worked examples, Historical Basis section 22, risks and questions, migration plan, this roadmap; Single-Player Audit answers for the Ledger | none | This PR merged; Scott's answers on the two conflicts recorded (done: D-V17, D-V18) |
| 1 | (Part 1, PR #133, 0.106.0-overhaul1: generator, region thread, saved store, ownership, events, API, `/colonynations overhaul region` and `perf`, perf counters, both GameTests. Part 2, 0.107.0-overhaul2 provisional: region and province lines on Xaero's World Map, Minimap and the schematic map, names of explored unclaimed regions on the schematic map, the module's own sync budget (design 1.5, D-V22, D-V23). The founding guard "region already settled" moved to Phase 2, where D-V17 changes the same call sites.) Regions and provinces: parcel cache, site choice, region growth, provinces, saved store, worker thread, map lines on Xaero and the schematic map, region ownership, founding guard "region already settled", `/colonynations overhaul region`, perf counters | 03 sync and highlighters | GameTests "region generation is deterministic and loads no chunks" and "region generation runs off the main thread and gives identical results across reloads"; unit tests for the worked examples of design 1.1; no tick over 5 ms from the module in the GameTest |
| 2 | (Part 1, 0.111.0-overhaul3: where a new settlement may stand, design 1.6, D-V24: one settlement per region, D-V17 next to own regions or an outpost, at `Founding.joinable`, `ExpansionBorderGuard`, `Outposts.check` and `SiteWatcher`; `RegionRulesTest` and a founding step in the GameTest. Part 2, 0.113.0-overhaul4, PR #140: culture borders and the move from 03, design 2.4, D-V25 to D-V30: pure `overhaul/border` (`BorderMap` as 03's owner source through `TerritoryEngine.OwnerSource` and `OwnerWriteJob`), first claim, daily culture growth inside the region, overflow chunks, the one-time move with a backup and a migration record, commands `border` and `migrate`; `BorderTest` (15), `OwnerWriteJobTest` (2), GameTest `BorderGameTests` in the nether. Part 3, 0.115.0-overhaul5: buying chunks, design 2.5, D-V31 to D-V34: pure `Purchase` and `BorderMap.canBuy/buy/offer`, AI purchases a day per settlement, the player's purchase (command `buy`, Realm Ledger page `settlements/settlement`), `Category.LAND` and `MoneyLedger.playerSpent`; `PurchaseTest` (9), GameTest stage BUY.) Founding guard "region already settled" (moved from Phase 1) with D-V17; culture borders and chunk purchase; overflow chunks; the culture writer fills `TerritoryMap` so 03's consumers keep working; migration from 03 (design 15); D-V17 at the Outposts thread's call sites (told first) | Phase 1; Economy treasury debit (R-V8) | GameTests "borders never leave their region", "colony claims sit inside borders", "migration keeps every owned chunk"; worked examples of 2.2 and 2.3 as unit tests |
| 3 | (Part 1, 0.117.0-overhaul6: site tiers and hut caps, design 3.3, D-V35 to D-V38: pure `SiteTiers`, data `settlement_tiers/`, the AI planner's cap, `TierCapService` for players' settlements, command `tier`, the Ledger line; `SiteTiersTest` (5), GameTest `TierGameTests` "the building cap is enforced per tier". Parts 2 and 3, 0.118.0-overhaul7. Part 2: Allegiance and Free Cities, design 4.3, D-V39 to D-V42: pure `Allegiance`, `OrderDay`, `FreeCities`, minor factions (`Nation.minor`), server `OrderService`, command `allegiance`, the Ledger line; `AllegianceTest` (8, worked example 71.28 / 57.44), GameTest `AllegianceGameTests` "Allegiance collapse creates a Free City". Part 3: Public Order, design 5.3, D-V43 to D-V48: pure `PublicOrder` and `OrderDay.province` (O per settlement, PO per province and faction, output factor in `WorldSim`, rebel bands, rebellion at -100 with its cooldown), config `overhaul.order`, the command and Ledger lines; `PublicOrderTest` (11, worked example 22.27 / -38.33 / PO -23.18 / m 0.8841), GameTest `PublicOrderGameTests`. Part 4, 0.120.0-overhaul8: governors, design 6.3, D-V49 to D-V53: data `governor_offices/` (13 offices, Historical Basis 22.1), pure `Governors` and `GovernorRecord` (province or settlement, councillors only, AI appointments on the council day, 1 emerald a day, the seat vacant at home), effects in Allegiance, Public Order, `WorldSim`, culture and 07's devotion, command `governor`, the Ledger line; `GovernorsTest` (9), GameTest `GovernorGameTests`. Part 5a, 0.121.0-overhaul9: walls of AI capitals in simulated towns, design 3.4, D-V54 to D-V57: data `settlement_tiers/` `wallMaxLevel` and `wallPiecesPerDay`, pure `CapitalWalls` and `CapitalWallRecord` (05's planner, build rule and rating), `WorldSim` adds the rating, config `overhaul.tiers.capitalWalls`, the Ledger and `tier` command lines; the capital transfer prefers a held province capital (D-V57, hook `Factions.preferredCapital`); `CapitalWallsTest` (8). Part 5b, same version: the walls of AI capitals that are real colonies, design 3.5, D-V58 and D-V59: server `CapitalWallWorks` plans the wall again on real ground around the colony's buildings (05's planner, level carried) and pastes the pieces the simulation built; GameTest `CapitalWallGameTests`.) Site tiers and hut caps (05's method), `playerSettlementCaps`, Allegiance with Free Cities, Public Order with rebellion, governors | Phase 2; 05 `HutCap`, 01 council seats | GameTests "the building cap is enforced per tier", "Allegiance collapse creates a Free City"; worked examples of 4 and 5 as unit tests |
| 4 | (Part 1, 0.123.0-overhaul10 provisional: design 7.1, D-V60 to D-V68: data `decrees/` (the shared six and 18 government decrees, every government at least one, sources in Historical Basis 22.2 and 22.8), validator `decree_checks`, pure `Decrees` and `DecreeRecord` (whole province, slots, Influence, cooldown, upkeep, ends, AI issue on the council day), effects in Public Order, Allegiance, `WorldSim`, culture, capital walls, and hooks `OverhaulHooks` into 06's taxes and prices and 07's devotion, command `decree`, the Ledger's Issue and Revoke lines, config `overhaul.decrees`; `DecreesTest` (13), GameTest `DecreeGameTests`. Part 2, 0.124.0-overhaul11 provisional: design 7.2, D-V69 to D-V75, R-V52 to R-V55: the 15 later decrees (39 in all, every government two or three) and their mechanics: levies as 06's town lines, rent, a pledge paid back, plunder, resettlement between simulated towns, famine relief from a reserve or the capital, timber and ore output, defence by water, a price term on every resource, scopes `_conquered` and `_water`, targets `largest` and `smallest`; `DecreesPart2Test` (11). Fleets wait for Phase 7.) Provincial Decrees: shared pool and the 13 governments' decrees from `tools/textgen/overhaul.py` with `basis-overhaul V<n>` citations; validator `decree_checks` (Rule 9 and Rule 1) | Phase 3 | GameTest "decrees unlock only with the whole province"; validator green |
| 5 | Diplomacy: visibility, agendas, grievances and casus belli, friendship and denouncement, promises, Reliability, new treaties and alliance types, the deal screen's willingness and counter-offers; AI use | Phase 4; 01 diplomacy and war, 04 `Intel`, 06 valuation table (R-V9) | GameTest "Reliability falls after breaking a pact"; "grievance timers freeze while paused and resume exactly after save and reload" (game-time part, R-V12); worked examples of 8 as unit tests |
| 6 | Minor factions (world generation 1 per 6 regions), envoy tokens, suzerains, levies, Coalition Crises; Polis and Merchant Republic minor-faction fit checked (Historical Basis 22.5) | Phase 5 | GameTest "the suzerain needs at least 3 envoys and the most envoys"; crisis worked example as a unit test |
| 7 | Sieges (timer, harbour and blockade, siege works) and capture choices (Occupy, Loot, Sack, Raze with refugees, Liberate, Subjugate) | Phase 6; 01 war, 05 `OutpostFates`, 08 capital rules (Capitals thread asked before changing `Factions.nextCapital`) | GameTests "a harbour doubles the siege timer unless blockaded", "raze is refused against player colonies by default", "raze leaves refugees, not deaths", "siege timers freeze while paused and resume exactly after save and reload" (game-time part) |
| 8 | Grand Council (optional, default off), balance pass, the soak, completion report | Phases 1 to 7 | Soak run and reported (below); risks and questions updated; in-game check list for Scott |

## UI

Spec 10 builds no screen of its own. Each phase registers its pages with the Realm Ledger (design 16) once the Ledger's
registry exists (Ledger Phase 2; the Phase 1 book shell merged as PR #131); until then the phase's numbers are readable through
`/colonynations overhaul ...` commands. The siege tracker and the after-capture decision card use the Ledger's
tracker and decision-card blocks (Ledger roadmap Phase 4).

## Soak test (deliverable 7)

200 in-game days, 12 AI factions and 6 minor factions, in a single-player world: the integrated server with a client
connected, on Scott's MineColonies Addons Test instance (Scott's rule), with a backup first. A pure soak in the unit
tests (as `FactionSoakTest` and `OutpostSoakTest` do) runs the same rules on every CI run without a client. Report:
regions settled, provinces completed, Free Cities formed, treaties, grievances, wars, crises, server tick time and
client frame time (design 13.3).

## In-game checks for Scott (collected as phases land)

- Region and province lines on Xaero's World Map and Minimap, and names on the schematic map (Phase 1): once
  `/colonynations overhaul perf` shows cells (the first takes a minute or more, R-V15), open the World Map, the Minimap
  and F6;
  thin grey region lines, stronger sand province lines, no line over a faction border, region names with icons on F6
  where you have been; the tooltip names the region and province (R-V17).
- Region generation speed on the pack's real generator (Phase 1; R-V3).
- Founding under regions (Phase 2 part 1): `/colonynations overhaul region` in a region with a town says "may not
  stand here"; a Town Hall placed there is refused with "already settled"; in a neutral region next to your own it is
  allowed, two regions away it is refused ("next to one it holds").
- A 16th hut in a minor settlement is refused, also after switching `PLACE_HUTS` back on (Phase 3 part 1): a settlement
  of your faction that is not its capital and not a province capital (`/colonynations overhaul tier` says "minor
  settlement"); the build tool refuses at 15, a hut placed after switching the permission back on is taken down and
  returned.
- Public Order (Phase 3 part 3): `/colonynations overhaul allegiance` near a town shows "public order", its province's
  value and the output factor; the Realm Ledger's settlement page shows the same line. With MineColonies'
  `raidersbreakblocks` and `raidersbreakdoors` set to false, an AI colony whose province falls below -50 while you
  stand in it may be raided by rebels (R-V38).
- A Free City (Phase 3 part 2): `/colonynations overhaul allegiance` near an AI town shows its Allegiance and terms; an
  AI town that falls to 0 (cut off, unhappy, beside a large foreign town) becomes a Free City with its own name on the
  Faction panel and map, the news line comes to you if you knew its faction, and its colony's Town Hall shows the new
  owner; 20 days later it may join the faction pressing hardest (R-V35).
- Timers stop while the pause menu or a Ledger page that pauses is open (Phases 5 and 7; R-V12).
- A forced raid on an AI town under siege with the player inside (Phase 7).
- Loot's effect on a real AI colony (Phase 7; R-V13).
