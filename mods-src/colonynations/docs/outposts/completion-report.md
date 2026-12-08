# Spec 05 Outposts: completion report

As of Phase 5b part 3 (PR PR5B3, version 0.97.0-outposts5b3, provisional). Spec:
`docs/specs/factions/05_Outposts_Prompt.md`. Design: [design.md](design.md). Risks, readings and decisions:
[risks-and-questions.md](risks-and-questions.md). Roadmap: [roadmap.md](roadmap.md). Ground truth:
[ground-truth.md](ground-truth.md).

Every row below gives the requirement, its status (done, done with a departure, partly, not done) and evidence read in
the repository. Paths starting with `CN:` are relative to `mods-src/colonynations/src/main/java/com/aexm/colonynations/`;
`data:` is `mods-src/colonynations/src/main/resources/data/colonynations/colonynations/`; tests are under
`mods-src/colonynations/src/test/java/com/aexm/colonynations/` (pure) and
`mods-src/colonynations/src/gametest/java/com/aexm/colonynations/gametest/` (GameTests). Spec 05 is complete in code
and docs; what is left is Scott's in-game checks and his answers to the open questions (below).

## Author's brief

| Requirement | Status | Evidence |
|---|---|---|
| "A new settlement type called an outpost": a third type beside Capital and Settlement | done | `Settlement.kind` "outpost" and `CN: outpost/OutpostRecord` in `WorldState.outposts`; `CN: outpost/Outposts` (`isOutpost`, `check`, `found`, `refresh`); a real MineColonies colony with a FakePlayer owner (D-O2). Design 2. `outpost/OutpostsTest` (save round trip, downgrade-style load, module off). PR 60 |
| "Can only place 3 buildings": a hard cap of three huts, enforced in code; wall and gate do not count | done with a departure | `CN: outpost/HutCap` and `CN: core/OutpostColonies` switch `PLACE_HUTS` off at 3 counted huts and undo a hut that got through; `Outposts.counts` leaves out the Town Hall (hub), child buildings and helpers; config `outposts.buildingCap` 3. GameTest `OutpostGameTests#aFourthHutIsRefused`. Departure: MineColonies' build tool itself shows no "Outpost: 2 of 3 buildings"; Colony Nations shows "n of 3" in its own status line and UI (design 5.2, `UNVERIFIED` table), and the build tool's own refusal is not exercised in a GameTest (R-O27). Design 5 |
| "Surrounds itself in a wall to provide protection": an automatically planned, terrain-following wall in the faction's style | done with a departure | `CN: outpost/wall/WallPlanner` (pure, time-sliced), `CN: core/OutpostWalls` plans every outpost's wall; `CN: outpost/WallDay` raises AI walls (D-O54); `CN: core/OutpostWallWorks` builds a player's wall through builder work orders. Departure: a player's wall is planned automatically but raised level by level when the Sovereign or a Lord presses "Raise wall" and pays the fee (D-O59). Design 7. GameTests `OutpostWallGameTests`, `OutpostWallBuildGameTests` |
| "Forward expansion between factions": territory projection, staging, supply and border pressure, for players and the AI | done | Influence `TerritoryInputs.outpostStrength` (design 10.1), `CN: outpost/Staging` (10.3), `CN: outpost/Pressure` (10.2), `CN: outpost/Supply` (8), AI site selection `CN: outpost/SiteScore`, `SiteSearch`, `AiSites`, `CN: core/OutpostSites` (11). Soaks `outpost/OutpostAiSoakTest` (Phase 4) and `outpost/OutpostSoakTest` (design 18.2). In play the threat term is small (R-O74) and AI outposts are soon chartered (R-O73) |

## Deliverables

| # | Requirement | Status | Evidence |
|---|---|---|---|
| 1 | Phase 0 Ground Truth report and the chosen approach for the cap and the colony type | done | [ground-truth.md](ground-truth.md) (the spec's five Phase 0 questions at MineColonies 1.1.1420 and Structurize 1.0.840); D-O2 (a real colony, cap through `PLACE_HUTS` plus an undo safety net, no Mixin), D-O10. The claim: Scott's decision D-O1 keeps MineColonies' normal claim (9 x 9 chunks by default); the spec's 2 chunks are Colony Nations' own footprint (wall, influence; config `outposts.footprintChunks` 2). PR 59 |
| 2 | Design doc: founding rules, site scoring, wall planning algorithm, supply and isolation math, capture rules, every formula with worked examples | done | [design.md](design.md): founding 3, site scoring 11 (worked example 11.5), wall planning 7.2 to 7.5 (worked example 7.5), supply and isolation 8 (worked example 8.3), capture, surrender, abandonment and charter 9 (worked example 9.4), effects 10 (worked examples 10.1, 10.2). Worked examples reproduced as unit tests, for example `outpost/EffectsTest#threatWorkedExample`, `#influenceWorkedExample`, `outpost/SupplyTest`, `outpost/wall/WallPlannerTest`, `outpost/wall/WallBuildTest` |
| 3 | Buildable NeoForge module with packages `api`, `outpost`, `wall`, `site`, `supply`, `ui`, `net`, `data`, `config`, `command` | done with a departure | A package set inside Colony Nations, not its own mod (Factions decision: the modules are packages of `colonynations`). Map (design 1.2): `api` = `CN: api/INationsApi` (`outposts`, `outpost`, `isOutpost`) and `CN: api/event/Outpost{Founded,CutOff,Captured,Abandoned,Chartered}Event`; `outpost` = `CN: outpost/` (pure) plus the server classes `CN: core/Outpost{Service,Colonies,Walls,WallWorks,Sites,Fates,Window}`; `wall` = `CN: outpost/wall/` (`WallPlanner`, `WallPlan`, `WallSite`, `WallTerrain`, `Piece`, `WallBuild`, `WallPlace`, `WallRepair`); `site` = `CN: outpost/SiteScore`, `SiteSearch`, `AiSites` (no `outpost/site/` package, which design 1.2 proposed); `supply` = `CN: outpost/Supply` (no `outpost/supply/` package); `ui` = `CN: ui/WindowOutpost`, `ui/OutpostClient`; `net` = `CN: network/OutpostColoniesPayload` (the page reuses `NationsViewPayload`, D-O78); `data` = `CN: data/OutpostRulesDef`, `OutpostBuildingsDef`, `OutpostFormDef`, `WallStyleDef`; `config` = `CN: config/NationsConfig` section `outposts`; `command` = `CN: command/OutpostCommands`. Built and tested by CI on every PR (roadmap) |
| 4a | Blueprints: outpost hub (levels 1 to 3) | done with a departure | No own hub blueprint: the hub is the faction style's MineColonies Town Hall, read from installed style packs (Rule 4), capped at level 3 (`outposts.hubMaxLevel` 3; upgrade work orders above the cap removed, design 5.5). The optional compact hub style was not built (D-O106) |
| 4b | Blueprints: wall segment sets for at least three cultures | done | Jar pack `mods-src/colonynations/src/main/resources/blueprints/colonynations/walls/`: 137 files, 135 blueprints, 9 styles (generic; cultures valeborn, northfolk, stonehold; governments polis, sultanate, shogunate, holy_lordship, sapa_empire), each with palisade, stone and tower pieces; generated by `tools/blueprints/gen_walls.py` (checked in CI). `data: wall_styles/` (9 files). GameTest `OutpostWallBuildGameTests#theWallBlueprintsLoadFromTheJar`. Unseen in game by Scott (R-O35, R-O71) |
| 4c | Blueprints: government-specific outpost buildings | partly | No outpost-specific building blueprint. Two forms add an existing hut to their outpost list: the Military Order's chapel is the Religion module's temple (`cn_temple`, `data: outpost_buildings/military_order_state.json`) and the Merchant Republic's market is the Economy module's Market hut (`cn_market`, `merchant_republic.json`), both from those modules' packs. The other forms (tambo, longphort, sekisho, palanka and the rest) are game effects only, not buildings (D-O103, design 12.1). Not built: the Sapa outpost-parent road link, Merchant trade income, the Shogunate's seclusion bonus |
| 5 | Historical Basis entries for every outpost form and wall style | done | `docs/government/historical-basis.md` section 18, anchor `basis-outposts`, sources O1 to O32: forms table for all 13 governments, wall materials by culture, and a "Game, not history" list. `data: outpost_forms/` (13 files) cite `basis-outposts O<n>` or are "generic" with fit none and `available: false`; the government wall styles cite their labels. Validators `outpost_form_checks`, `wall_style_checks`; `outpost/FormsTest`, `outpost/WallStylesTest`. Labeled `UNVERIFIED`: the Pharaonic Throne's Old Kingdom wall material (O21), so it keeps the generic style (R-O17) |
| 6 | GameTests (six) | done | See the next table |
| 7 | Risk register and open questions | done | [risks-and-questions.md](risks-and-questions.md): decisions D-O1 to D-O109, risks R-O1 to R-O74, the `UNVERIFIED` table and "Questions for Scott" |
| 8 | Phased roadmap with exit criteria (Phases 1 to 5) | done with a departure | [roadmap.md](roadmap.md): Phase 0 then 1 to 5, each with exit criteria and its state. Departure: phases split into parts to keep PRs reviewable (1a/1b, 2a/2b, 3a/3b/3c (D-O64, D-O75), Phase 4 in two parts (D-O82), 5a in three parts (D-O90, D-O99), 5b in three parts (D-O102)) |

The six GameTests (deliverable 6):

| Spec GameTest | Test that covers it | Evidence |
|---|---|---|
| A fourth hut is refused | `OutpostGameTests#aFourthHutIsRefused` | PR 61 (merged). The undo safety net and the permissions are tested; MineColonies' build tool's own refusal is not (R-O27) |
| The wall closes around all buildings on rough terrain | `OutpostWallGameTests#theWallClosesAroundAllBuildingsAndTheGateAlignsWithTheRoad` | Stepped hills, a mesa, a pond and chests on the footprint; PR 67 (merged, CI green, 24 of 24 GameTests) |
| The gate aligns with the road | the same test | Gate at z 40008..40012 facing west, road at z 40007 (design 18) |
| The supply cut-off triggers decline | `OutpostSupplyGameTests#theSupplyCutOffTriggersDecline` | PR #81 (merged, CI green, 41 of 41 GameTests). The cut is forced through `OutpostService.testCutOff`; the enemy-chunk path is unit-tested only (R-O44) |
| Capture transfers ownership | `OutpostFateGameTests#captureTransfersOwnership` | PR #105 (merged, CI green, 49 of 49 GameTests). The AI's siege roll is fixed (u = 0); the AI's choice to besiege is unit-tested only (R-O64) |
| Abandonment returns citizens and loses no items | `OutpostFateGameTests#abandonmentReturnsCitizensAndLosesNoItems` | PR #105, and since PR #108 through the "Abandon" and "Confirm" buttons (CI green, 50 of 50 GameTests). RUINS mode; REMOVE mode is not GameTested (R-O63) |

Five more Outposts GameTests go beyond the six: `OutpostCharterGameTests#aPlayerFoundsAnOutpost`,
`OutpostSiteGameTests#anAiFactionFindsAndFoundsAnOutpostSite`, `OutpostWallBuildGameTests#theWallBlueprintsLoadFromTheJar`,
`#aRaisedWallIsBuiltPieceByPieceThroughWorkOrders` and `OutpostFateGameTests#charterLiftsTheOutpostCap`.

Outside the numbered deliverables, the spec's Public API asks to "register outpost forms, wall styles, and allowed
buildings". Status: not done. Design 15 proposed `registerOutpostForm`, `registerWallStyle` and
`registerOutpostBuildings`; none exists in `CN: api/INationsApi`. The datapack folders `outpost_forms/`, `wall_styles/`
and `outpost_buildings/` are the way to add entries. The query methods and the five events are built.

## Open decisions

| Spec open decision (default) | Status | Evidence of the shipped default |
|---|---|---|
| Can an outpost be chartered into a full settlement? Default: yes, with conditions (a connected road, 10 days held, emerald cost) | done (default kept, D-O3) | `CN: config/NationsConfig` section `outposts`: `charter` true, `charterDays` 10, `charterEmeralds` 100.0 (the spec gives no number; ours); `data: outpost_rules/default.json` `fate.charterFunds` 2 (AI charters at twice the cost). A player's "connected road" is "not cut off" (Q-F13). `CN: outpost/Fates` (`charterBlock`, `charter`, `playerCharterBlock`); GameTest `OutpostFateGameTests#charterLiftsTheOutpostCap`. Design 9.4, 9.7 |
| Outpost population cap: default 8 | done with a departure (D-O4) | `NationsConfig` `outposts.populationCap` 8 (range 1 to 64). MineColonies cannot cap a colony's people as a number, so it is enforced indirectly: "move in" off, extra free citizens removed newest first (D-O36), Colony Nations brings the people (R-O10). Design 6 |
| Do the hub, wall, gates and towers count toward the 3-building cap? Default: no | done (default kept, D-O5) | `CN: outpost/Outposts.counts` leaves out the Town Hall (the hub), child buildings and the helpers; the wall is decoration work orders, not huts. `NationsConfig` `outposts.buildingCap` 3. Design 5.1 |
| Maximum outposts per faction: default one per settlement plus one | done (default kept, D-O6) | `NationsConfig` `outposts.perSettlement` 1 and `outposts.extra` 1; only non-outpost settlements count (a reading, ours). Design 3.3 |

## Open items for Scott

Questions for Scott (risks-and-questions.md, "Questions for Scott"; defaults kept until he answers):
1. D-O8 whether a Builder's Hut is exempt from the 3-hut cap.
2. D-O23 whether Shogunate outposts should be limited because of the one-castle rule.
3. D-O29 whether existing outposts keep their caps or grow as settlements while `outposts.enabled` is off.
4. D-O33 whether to allow one residence per outpost, counting toward the 3-hut cap.
5. D-O101 whether a chartered player outpost's colony stays owned by the faction's FakePlayer or goes to the Sovereign.
6. R-O73 whether AI factions keep chartering an outpost as soon as it qualifies (D-O95) or charter more rarely.

In-game checks still unplayed (design 18.1, checks 1 to 14): 1 the wall line and "Raise wall"; 2 the builder takes the
first wall order (R-O39); 3 the pieces one at a time up to Palisade; 4 the wall seen from outside (R-O35, R-O36); 5
"Check wall" and repair (R-O42); 6 a removed wall order and "Resume"; 7 the `/colonynations outpost wall` lines; 8
staffing (R-O48); 9 panel row and map marker (R-O49); 10 the Outpost window (R-O50, R-O51); 11 "Charter" (R-O67); 12
"Abandon" and "Confirm"; 13 the outpost forms' codex rows and form huts (R-O70); 14 the government wall styles (R-O71).

`UNVERIFIED` items (risks-and-questions.md, `UNVERIFIED` table), with their state there:
- English text of MineColonies' "no permission" message: fallback "n of 3" in Colony Nations' own UI (design 5.2).
- How a player's hub Town Hall gets into a colony created in code: path (a) built, `OutpostCharterGameTests#aPlayerFoundsAnOutpost` (R-O13).
- Stopping an upgrade past a level cap: resolved with `IWorkOrder#getTargetLevel` (R-O11).
- Moving a citizen between colonies: the remove-and-re-create fallback (D-O36, R-O62).
- In-game effect of trimming claims: not needed, claims are not trimmed (D-O1, R-O2).
- Client rendering of a pack generated at runtime: one shipped blueprint set per style (D-O14, R-O12).
- Palette Swap's data format: not used (D-O14).
- Whether a decoration work order skips blocks already in place (repair): repair built, on the in-game check list (R-O42).
- `colonyfreight` API for cross-colony freight: abstract supply (D-O16).
- MineColonies removing long-inactive colonies (R-O15).
- Whitelist ids for the Trading Post, missionary building, Logistics Depot: entries off until those modules exist (design 5.4).
- Historical: Jarldom ship camp in Norway and Iceland; Old Kingdom wall material; S1 "commandery" wording (design 12.3, R-O17).

## Risks still open

From the register (risks-and-questions.md, "Risks"), leaving out those it marks resolved, closed or fixed (R-O2,
R-O11, R-O37, R-O57, R-O59, R-O61). Where a later phase has overtaken a risk but the register has no closing line, the
line says so.
- R-O1 Claim overlap: a hub could join a neighbouring colony that owns a chunk of the claim square.
- R-O3 The cap's undo: must wait a tick and finds no item for some huts.
- R-O4 `PLACE_HUTS` stays off in full outposts after removing the addon.
- R-O5 Players are Officers, not owners, of a player's outpost.
- R-O6 Raids and walls: raiders climb or break walls under MineColonies' defaults.
- R-O7 Unloaded simulation: a real outpost's builders work only while it is loaded.
- R-O8 Save downgrade: an older build drops the outpost record (the role survives).
- R-O9 Performance: time-sliced budgets; measured again in design 18.2.
- R-O10 Population cap leaks through resurrection, commands or moves.
- R-O12 Blueprints must be original and checked in game.
- R-O13 Placing a player's hub: the register still says "CI pending"; the GameTest passed with PR 62 (roadmap).
- R-O14 No `ColonyCreatedModEvent` for colonies created in code.
- R-O15 Long-inactive colonies (`UNVERIFIED`).
- R-O16 The wall's space: work orders must lie inside the claim.
- R-O17 Historical sources: partial or corrected forms, `UNVERIFIED` materials.
- R-O18 Balance of threat and founding chance; see R-O73, R-O74 for the measured numbers.
- R-O19 Exempt buildings (post box) in a full outpost.
- R-O20 Loss of access after capture.
- R-O21 Ruins stay claimed.
- R-O22 Territory forces claims.
- R-O23 Gates and real roads (which road blocks count).
- R-O24 Shared terms and modules (Trading Post, missionary building, freight not there).
- R-O25 Cost-distance search limit (20,000 chunks).
- R-O26 Simulated outposts looked like Hamlets until Phase 3: no closing line in the register; Phase 3a (upkeep) and 3b (influence, threat terms) built what it waited for.
- R-O27 The build tool's own refusal is not tested in game.
- R-O28 Uninstall needs `capEnforcement` off and one load.
- R-O29 Level-cap window of up to 10 seconds.
- R-O30 Water across the whole footprint blocks the plan.
- R-O31 A cliff one cell away is rarely used.
- R-O32 Roughness reading (fences read rough).
- R-O33 `LevelChunk#getBlockEntitiesPos` checked only by the CI compile.
- R-O34 A capital that is an outpost stays an outpost.
- R-O35 Wall blueprints not seen in game (partly: GameTest loads and pastes them).
- R-O36 Pack discovery (partly: GameTest loads every piece).
- R-O38 WallDay not soaked: no closing line in the register; the Phase 5b part 3 soak runs walls through `WallDay` (design 18.2).
- R-O39 No real builder in CI.
- R-O40 Pastes in view.
- R-O41 The 90% check compares blocks, not block states.
- R-O42 Repair may cost the whole piece.
- R-O43 Simulated pieces of a player's outpost.
- R-O44 The enemy-chunk path is untested on a server.
- R-O45 Free supplies from a real parent.
- R-O46 Outpost pressure unmeasured: no closing line in the register; the offense half is measured in design 18.2 (R-O74).
- R-O47 Pressure owners read on the server thread only.
- R-O48 Staffing unexercised on a server.
- R-O49 Marker and glyph unseen.
- R-O50 Outpost window unseen.
- R-O51 Bookmark delay and limit.
- R-O52 Flat featureless land scores low.
- R-O53 Server path untested in game: no closing line; its GameTest now runs green (register, Phase 4 part 2).
- R-O54 Site reports in memory only.
- R-O55 Economies outweigh the founding drive.
- R-O56 Soak purposes almost all food.
- R-O58 Outposts as the first siege target: measured in design 18.2, kept, flagged.
- R-O60 The history line of an abandoned outpost does not say why.
- R-O62 A moved citizen is a new citizen.
- R-O63 REMOVE mode is not GameTested.
- R-O64 The AI's choice to besiege is unit-tested only.
- R-O65 An AI faction runs a former player outpost.
- R-O66 The player's charter is paid in emerald items.
- R-O67 MineColonies still shows the FakePlayer as owner.
- R-O68 A pending "Abandon" is forgotten at a restart.
- R-O69 "By water" is a game simplification.
- R-O70 Codex rows and form huts unseen in game.
- R-O71 The new wall shapes are unseen in game.
- R-O72 A legacy record is assumed to be in its culture's style.
- R-O73 AI factions charter most outposts within about 10 days (question 6 above).
- R-O74 The outposts' threat term is small in play.

## Version and PRs

From [roadmap.md](roadmap.md):

| Phase | PR | Merge | Version |
|---|---|---|---|
| 0 (docs) | 59 | | none |
| 1a | 60 | | 0.37.0-outposts1a |
| 1b part 1 | 61 | 77e67d2 | 0.39.0-outposts1b |
| 1b part 2 | 62 | 9d88cee | 0.40.0-outposts1b2 |
| 2a | 67 | 5b2dbc1 | 0.43.0-outposts2a |
| 2b part 1 | 71 | 44bd3c7 | 0.48.0-outposts2b1 |
| 2b part 2 | 75 | d117b50 | 0.55.0-outposts2b2 |
| 2b part 3a | #79 | bfd3001 | 0.56.0-outposts2b3 |
| 2b part 3b | #80 | 8368bfa | 0.59.0-outposts2b4 |
| 3a | #81 | d98a5c2 | 0.64.0-outposts3a |
| 3b | #86 | 386e31e | 0.67.0-outposts3b |
| 3c part 1 | #88 | ac7874c | 0.70.0-outposts3c1 |
| 3c part 2 | #91 | 6316c5a | 0.74.0-outposts3c2 |
| 4 parts 1 and 2 | #95 | b50dac1 | 0.79.0-outposts4 |
| 5a part 1 | #103 | b064bbf | 0.83.0-outposts5a |
| 5a part 2 | #105 | 5e01593 | 0.87.0-outposts5a2 |
| 5a part 3 | #108 | 08b8952 | 0.89.0-outposts5a3 |
| 5b part 1 | #111 | dc48b3a | 0.92.0-outposts5b1 |
| 5b part 2 | #114 | MERGE114 | 0.96.0-outposts5b2 |
| 5b part 3 | PR5B3 | open | 0.97.0-outposts5b3 (provisional) |
