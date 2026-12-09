# Spec 10 Settlement and Diplomacy Overhaul: completion report

As of Phase 8 part 3 (version 0.153.0-overhaul29, provisional; the PR that adds this report). Spec:
`docs/specs/factions/10_Faction_Settlement_Overhaul_Prompt.md` (the corrected copy of 2026-12-08 17:36Z). Design:
[design.md](design.md). Decisions, risks and questions: [risks-and-questions.md](risks-and-questions.md). Roadmap:
[roadmap.md](roadmap.md). Ground truth: [ground-truth.md](ground-truth.md).

Every row gives the requirement, its status (done, done with a departure, partly, not done) and evidence read in the
repository. Paths starting with `CN:` are relative to `mods-src/colonynations/src/main/java/com/aexm/colonynations/`;
`data:` is `mods-src/colonynations/src/main/resources/data/colonynations/colonynations/`; pure tests are under
`mods-src/colonynations/src/test/java/com/aexm/colonynations/` and GameTests under
`mods-src/colonynations/src/gametest/java/com/aexm/colonynations/gametest/`. Phases 0 to 7 are merged; Phase 8 is the
soak in the unit tests and this report. The Grand Council is not built: Scott chose "Skip it for now" on 2026-12-09
(D-V161). What is left is Scott's in-game soak and checks (below), and the gaps listed under "Not built".

## Author's brief and notes

| Requirement | Status | Evidence |
|---|---|---|
| Total War map: regions (one settlement each) grouped into provinces | done | `CN: overhaul/region/` (`RegionGenerator`, `RegionStore`, `RegionRules`), server `CN: overhaul/server/RegionService` (own thread). One settlement per region and D-V17 founding (design 1.6). Design 1. PRs #133, #134, #136 |
| Province capital walled, minor settlements unwalled | done | Site tiers `CN: overhaul/tier/SiteTiers`, `data: settlement_tiers/` (4); walls of AI capitals `CN: overhaul/tier/CapitalWalls` (simulated) and `CN: overhaul/server/CapitalWallWorks` (real ground). Design 3.3 to 3.5. PRs #144, #148 |
| Whole province unlocks Provincial Decrees | done | `CN: overhaul/decree/Decrees`, `data: decrees/` (39). Design 7.1, 7.2. PRs #150, #152 |
| Public order, sieges, post-capture choices (occupy, loot, raze, liberate, subjugate) | done | `CN: overhaul/order/PublicOrder`, `CN: overhaul/siege/SiegeCamps`, `CN: overhaul/capture/Captures`, `data: capture_options/` (6). Design 5, 11, 12. PRs #146, #180, #181, #183, #184 |
| Total War treaty set plus a global Reliability rating | done | `CN: overhaul/diplomacy/Reliability`, `Pacts`, `Alliances`; `data: treaties/` (11). Design 8.3, 8.12, 8.13. PRs #155, #169, #170 |
| Civilization: culture-driven border growth chunk by chunk; buying chunks | done | `CN: overhaul/border/` (`BorderMap`, `Culture`, `Purchase`). Design 2.4, 2.5. PRs #140, #141 |
| Allegiance pressure that can turn a settlement into a Free City | done | `CN: overhaul/order/Allegiance`, `FreeCities`. Design 4.3. PR #146. Never reached in the soaks (R-V101) |
| Governors | done | `CN: overhaul/order/Governors`, `data: governor_offices/` (13). Design 6.3. PR #147 |
| Leader agendas (public and hidden) | done | `CN: overhaul/diplomacy/Agendas`, `data: agendas/` (21: 11 public, 10 hidden). Design 8.9. PR #158 |
| Grievances, casus belli, promises, declared friendship, denouncement | done | `Grievances`, `GrievanceScore`, `Promises`, `Denouncements` in `CN: overhaul/diplomacy/`; `data: grievance_rules/` (13). Design 8.8, 8.10. PRs #155, #160 |
| Minor factions with envoys and suzerains | done | `CN: overhaul/order/MinorFactions`, `MinorEnvoys`; `data: minor_factions/` (5). Design 9.5 to 9.7. PRs #176 to #178 |
| Coalition Crises | done | `CN: overhaul/diplomacy/Crises`, `data: crises/` (4). Design 10.3. PR #179. None started in the soaks: a crisis needs a raze or a runaway, and the AI chose none (R-V101) |
| Author's note: designed for a single-player offline world | done | Design 13 (clock follows the sun, D-V113: a slept night is a day; timers count game days only, so a paused game freezes them, R-V12); the Ledger's single-player audit |
| Author's note 2: no historical context, no presentation limits | done | Design 0.1 (D-V112, PR #167): Historical Basis section 22 and every `basis-overhaul` citation removed; Raze kills by default (`razeOutcome` `casualties`, or `refugees`), Loot, Sack and Subjugate take captives. The adults-only romance rule is kept |

## Deliverables

| # | Requirement | Status | Evidence |
|---|---|---|---|
| 1 | Phase 0 Ground Truth report | done | [ground-truth.md](ground-truth.md). PR #132 |
| 2 | Design doc, every formula with worked examples (region generation, chunk acquisition score, culture thresholds, chunk price, Allegiance, Public Order, grievance accrual and decay, Reliability, deal willingness, envoy bonuses, siege timer, capture consequences) | done | [design.md](design.md) sections 1.1, 2.2, 2.3, 4.1, 5.1, 8.3, 8.4, 8.7/8.11, 9.2/9.7, 11.1, 12. Worked examples as unit tests, for example `overhaul/AllegianceTest` (71.28 / 57.44), `overhaul/PublicOrderTest` (PO -23.18, output 0.8841), `overhaul/PurchaseTest`, `overhaul/diplomacy/OverhaulDealsTest`, `overhaul/diplomacy/OverhaulCrisesTest`, `overhaul/diplomacy/OverhaulSiegesTest` |
| 3 | Migration plan from 03, no lost claims | done with a departure | Design 15; built in 2.4: a copy of 03's file (`colonynations_territory_v1_bak.dat`), every owned chunk kept (overflow chunks outside the region), a before/after check per faction that stops the move on a shortfall, command `/colonynations overhaul migrate`; Reliability starts from the old treaty counters (`Reliability.migrate`). Departure: step 2, existing towns as fixed region sites (D-V16), is not built (R-V22): an older world keeps its land, but a town whose region another town holds keeps it only as overflow and does not grow by culture. GameTest `BorderGameTests` (the move keeps every chunk) |
| 4 | Buildable module with packages `api`, `region`, `border`, `tier`, `allegiance`, `order`, `decree`, `diplomacy`, `siege`, `capture`, `ui`, `net`, `data`, `config`, `command` | done with a departure | A package set inside Colony Nations (Factions decision), `CN: overhaul/`: `region`, `border`, `tier`, `order` (holds Allegiance, Public Order, governors, Free Cities and minor factions: no separate `allegiance` package), `decree`, `diplomacy` (visibility, agendas, grievances, promises, Reliability, pacts, alliances, deals, envoys through `order/MinorEnvoys`, crises), `siege`, `capture`, `ledger` (the `ui`: Realm Ledger pages, spec 10 builds no screen), `map` and `client` (map layers, F6 schematic), `net`, `config`, `command`, `server`. `api` is `CN: api/OverhaulApi` and `CN: api/event/`; `data` is Colony Nations' shared `Content` loader. Built and tested by CI on every PR |
| 5 | Datapack content: decrees (shared and per government), agendas, grievance rules, treaties, minor faction templates, crisis types, capture options per government | done | `data: decrees/` 39 (6 shared, every government 2 or 3), `agendas/` 21, `grievance_rules/` 13, `treaties/` 11, `minor_factions/` 5, `crises/` 4, `capture_options/` 6, also `settlement_tiers/` 4, `governor_offices/` 13, `region_gen/` 19. Generated by `tools/textgen/overhaul.py`, checked by `tools/validate_data.py` (`decree_checks` and the others) in CI. Departure: culture per source is in `region_gen/culture.json`, not a `culture_sources/` folder |
| 6 | GameTests (13) | done | See the next table |
| 7 | Soak test: 200 days, 12 factions, 6 minors, single-player world (integrated server, client), with the listed report | done | The pure soak runs in CI on every build: `faction/OverhaulSoakTest` (3 seeds x 200 days, 12 AI factions, 6 minors; with and without a region grid). Results in design 18 and 18.2. Run in Scott's single-player world on 2026-12-09 (design 18.3): 190 to 200 fps, server tick mean 7.3 ms, P99 11.3 ms, worst spec 10 tick 18.5 ms once. It showed no faction growing and culture borders never starting; both fixed in Phase 8 part 4 (D-V163, D-V164). A second in-game soak measures growth, provinces and Free Cities |
| 8 | Risk register and open questions | done | [risks-and-questions.md](risks-and-questions.md): D-V1 to D-V162, R-V1 to R-V101, Q-V1 to Q-V8 (all answered or on their defaults) |
| 9 | Phased roadmap with exit criteria (Phases 0 to 8) | done with a departure | [roadmap.md](roadmap.md). Phases split into parts to keep PRs reviewable (Phase 3 in 5, Phase 5 in 8, Phase 7 in 4). Phase 8's Grand Council skipped by Scott (D-V161) |

The 13 GameTests (deliverable 6):

| Spec GameTest | Test that covers it | PR |
|---|---|---|
| Region generation is deterministic and loads no chunks | `RegionGameTests#regionGenerationIsDeterministicAndLoadsNoChunks` | #133 |
| Borders never leave their region | `BorderGameTests#cultureBordersKeepEveryChunkAndNeverLeaveTheirRegion` | #140 |
| Colony claims sit inside borders | the same test (a town founded after the move, two colony claims, both its faction's) | #140 |
| The building cap is enforced per tier | `TierGameTests#theBuildingCapIsEnforcedPerTier` | #144 |
| Allegiance collapse creates a Free City | `AllegianceGameTests#allegianceCollapseCreatesAFreeCity` | #146 |
| Decrees unlock only with the whole province | `DecreeGameTests#decreesUnlockOnlyWithTheWholeProvince` | #150 |
| Reliability falls after breaking a pact | `OverhaulDiplomacyGameTests#reliabilityFallsAfterBreakingAPact` | #155 |
| The suzerain needs at least 3 envoys and the most envoys | `OverhaulEnvoyGameTests#theSuzerainNeedsAtLeastThreeEnvoysAndTheMostEnvoys` | #177 |
| A harbour doubles the siege timer unless blockaded | `OverhaulSiegeGameTests#aHarbourDoublesTheSiegeTimerUnlessBlockaded` | #180 |
| Raze is refused against player colonies by default | `OverhaulCaptureGameTests#razeIsRefusedAgainstPlayerColoniesByDefault` | #181 |
| Raze outcome follows the `razeOutcome` world setting | `OverhaulCaptureGameTests#razeFollowsRazeOutcome` | #181 |
| Siege and grievance timers freeze while paused and resume exactly after save and reload | `OverhaulSiegeGameTests#siegeTimersFreezeWhilePausedAndResumeAfterReload` and `OverhaulDiplomacyGameTests` (the grievance across save and reload). Game-time part only: a GameTest server cannot pause (R-V12); the pause itself is an in-game check | #180, #155 |
| Region generation runs off the main thread and gives identical results across reloads | `RegionGameTests#regionGenerationRunsOffTheMainThreadAndIsIdenticalAcrossReloads` | #133 |

Ten more spec 10 GameTests go beyond the 13: `PublicOrderGameTests`, `GovernorGameTests`, `CapitalWallGameTests`,
`OverhaulVisibilityGameTests`, `OverhaulPromiseGameTests`, `OverhaulDealGameTests`, `OverhaulCrisisGameTests`,
`OverhaulCaptureGameTests#lootSackAndSubjugateTakeCaptivesLiberateFreesThem`, `OverhaulRealCaptureGameTests`,
`OverhaulPlayerSiegeGameTests`. On `main` after PR #184 the whole suite passed 90 of 90 GameTests.

## Not built (outside the numbered deliverables)

- **Public API registration calls** (spec "PUBLIC API", design 14.4, D-V162): culture sources, decrees, agendas,
  treaty types, crisis types and capture options are added or changed through their datapack folders only. The queries
  and every listed event are built: `CN: api/OverhaulApi` (region and province of a chunk, ownership, Allegiance and
  Public Order through `CN: api/OverhaulOrders`, grievances, Reliability, visibility, agendas as seen by a faction,
  promises); events `RegionClaimedEvent`, `ProvinceCompletedEvent`, `AllegianceCollapsedEvent`, `DecreeIssuedEvent`,
  `GrievanceAddedEvent`, `PromiseBrokenEvent`, `CrisisStartedEvent`, `CrisisResolvedEvent`, `SettlementCapturedEvent`
  (occupied, looted, sacked, razed, liberated or subjugated as its `capture_options/` id); "chunk acquired" is 03's
  `ChunkOwnerChangedEvent`. The three added in part 3 are unit-tested (`overhaul/AllegianceTest`,
  `war/OverhaulCaptureTest`) and posted at the server's news sites; no GameTest listens for them.
- **AI pace world setting** (spec open decision "AI aggression and expansion speed", design 13.4). The default,
  `normal`, is how the AI behaves today; the `slow` and `fast` settings are not built.
- **Grand Council** (design 10.2): skipped by Scott (D-V161).
- **Allegiance pressure overlay on the map** (spec 8, optional layer).
- **Ledger pages as separate pages**: the province's regions, Public Order, decrees and governor show on the
  settlement page (`CN: overhaul/ledger/SettlementPage`); minor factions' envoys and suzerain race on the leader page
  (`LeaderPage`); the migration report is the `migrate` command, not a Territory page.
- **Interdiction's output x 0.75** on a besieged player colony (R-V97): no hook on a player colony's output.

## Open decisions (spec defaults kept)

| Decision | Default in code | Config |
|---|---|---|
| Region size 32 to 64 chunks | cells of 48 chunks, regions grow at most 40 chunks from their site | `cellChunks`, `maxRegionChunks` (overhaul region settings) |
| Province size 2 to 4 regions | 1 to 4 after the sea and island rules (design 1.1) | region generator |
| Minor settlement cap 15 huts, also for the player | 15; `playerSettlementCaps` lifts it | `overhaul.tiers` |
| Raze against player colonies | off | `razePlayerColonies` false (Q-V4) |
| Confederation requirement | same culture group | `confederationRule` (Q-V7) |
| Minor factions at world generation | 1 per 6 regions | `minorPerRegions` |
| Grand Council | not built (D-V161) | none |
| Raze outcome | `casualties` | `razeOutcome` (`refugees`) |
| AI aggression and expansion speed | normal (no setting yet, above) | none |
| Multiplayer | out of scope; single-player audit applied | `factions.multiplayer` false |

## In-game soak and checks for Scott

The soak (deliverable 7) needs Scott at the PC: MineColonies Addons Test, a backup first, a new world (or a copy) with
the latest `main` jar, 200 in-game days with `/colonynations overhaul perf` and the F3 frame time read along the way.
Report: regions settled, provinces completed, Free Cities, treaties, grievances, wars, crises, server tick time,
frame time. The checks collected as phases landed (roadmap, "In-game checks for Scott"):

1. Region and province lines on Xaero's World Map and Minimap, names on F6 (R-V4, R-V17).
2. Region generation speed on the pack's real generator (R-V3, R-V15).
3. Founding under regions: "already settled" and "next to one it holds" refusals.
4. A 16th hut in a minor settlement is refused, also after switching `PLACE_HUTS` back on.
5. Public Order on `/colonynations overhaul allegiance` and the settlement page; rebels below -50 (R-V38).
6. A Free City forms and later joins the faction pressing hardest (R-V35).
7. Timers stop while the pause menu or a pausing Ledger page is open (R-V12).
8. A forced raid on an AI town under siege with the player inside.
9. Loot's effect on a real AI colony (R-V13).
10. The siege and capture pages, the siege tracker on the HUD and the capture decision alert (R-V99).

## Risks still open that need play

R-V3, R-V15 (generation speed), R-V4, R-V17 (map readability), R-V7 (culture pacing), R-V22 (fixed sites in older
worlds), R-V35 (Free Cities), R-V96 (refugees are new citizens), R-V97, R-V98 (one colony besieged per war), R-V99,
R-V100 and R-V101 (soak limits: no crisis, no Free City, few regions gained in the pure soak). Every number is in
config, and the balance pass waits for the in-game soak instead of tuning from the sparse unit-test world.

## Versions and PRs

0.106.0-overhaul1 (PR #133) to 0.153.0-overhaul29 (Phase 8 part 3), from `claude/project-thread-8q7wme`: #132 to
#134, #136, #140, #141, #144, #146 to #148, #150, #152, #155, #158, #160, #166, #167, #169 to #171, #173, #176 to
#181, #183 to #185, #187, and the part 3 PR. Not installed on Scott's PC yet as a
spec 10 build: the instance runs 0.142.0-capitals13 (spec 10 up to Phase 5 part 3c, PR #171).
