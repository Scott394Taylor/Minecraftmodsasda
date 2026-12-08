---
paths:
  - "mods-src/colonynations/**"
  - ".github/workflows/colonynations.yml"
---

# Colony Nations (`colonynations`) notes, as of 2026-12-07

- Spec: `docs/specs/MineColonies_NPC_Nations_and_Diplomacy_Subagent_Prompt.md` (Scott's upload, 2026-12-05), Phase 0
  plus roadmap phases 1 to 6 (`docs/08-roadmap.md`). Spec 00 renames "nation" to "faction"; the Factions modules
  01 to 08 are built inside this mod (see `.claude/rules/factions.md`).
- Source: `mods-src/colonynations`, 0.71.0-capitals4b on `main` (merge 5773094, Capitals PR #87; before it Outposts Phase 3c part 1, 0.70.0-outposts3c1, PR #88, merge ac7874c, Religion Phase 4b, 0.68.0-religion4b, PR #85, merge 81c7f72, Outposts Phase 3b, 0.67.0-outposts3b, PR #86, merge 386e31e, Capitals Phase 4 part 1, 0.65.0-capitals4a, PR #84, merge 9adf627, Outposts Phase 3a, 0.64.0-outposts3a, PR #81, merge d98a5c2, Religion Phase 4a, 0.63.0-religion4a, PR #83, merged 2026-12-07, Capitals Phase 3, 0.62.0-capitals3, PR #82, Religion Phase 3, 0.61.0-religion3, PR #78, Capitals Phase 2 part 2, 0.60.0-capitals2b, PR #77, and Outposts Phase 2b part 3b, 0.59.0-outposts2b4, PR #80): Phases 0+1 (PR #11), Phases 2-6
  (`docs/11` to `docs/15`) and 6.1 tools/planting (`docs/16`) (PR #19), Government v2 Phase 0+1 (PR #23), the
  issue #24 fix (PR #26), Factions 02 Phases 1-5 (PRs #27-#31) Government Phase 2 (PR #32), Phase 3 (PRs #33, #34), Phase 4 (PR #36), Phase 5 (PRs #37, #38) Phase 6 part 1 (PR #39) and part 2 (PR #40), Phase 7 part 1 (war captives, PR #41), part 2 (Sultanate, PR #42); part 3a (captives as real citizens, franchise, PR #43); part 3b (content rules, institution audit, R-G3, PR #44); part 3c (the 33 institutions as mechanics, PR #45); Territory (Factions 03) Phase 0+1 (PR #46), Phase 2 (map layer, PR #47), Phase 3 (Minimap, entering toast, explored-only mode, PR #48), Phase 4 (border adjacency, PR #49), Phase 5 (expansion tuning and performance, PR #50), 5.1 (terrain estimates on a background thread, PR #51); Balance of Power (Factions 04) Phase 0+1 (PR #52), Phase 2 (perception and threat, PR #53), Phase 3a (strategy choice, PR #54), Phase 3b (strategy effects and coalitions, PR #55), 3b.1 (dawn run over three ticks, test time limits by runner speed, PR #56), Phase 3c (tribute and vassal treaties, PR #57); Phase 4 soak plus D-P40 runaway-leader rule and coalition-treaty relief (PR #58, 0.36.0-power4; spec 04 complete); Outposts (Factions 05) Phase 0 docs (PR #59), Phase 1a (PR #60), Phase 1b part 1 (merged, PR #61), Phase 1b part 2 (merged, PR #62), Phase 2a (PR #67, merged), Phase 2b part 1 (PR #71, merged), Phase 2b part 2 (PR #75, merged), Phase 2b part 3a (PR #79, merged), Phase 2b part 3b (PR #80, merged), Phase 3a (PR #81, merged), Phase 3b (PR #86, merged), Phase 3c part 1 (PR #88, merged ac7874c), Phase 3c part 2 (PR #91, merged 6316c5a), Phase 4 parts 1 and 2 (PR #95, merged b50dac1, 0.79.0-outposts4), Phase 5a part 1 (PR #103, merged b064bbf, 0.83.0-outposts5a), Phase 5a part 2 (PR #105, merged 5e01593, 0.87.0-outposts5a2, CI green, 49 of 49 GameTests), Phase 5a part 3 (the player's charter and abandon buttons, PR #108, merged 08b8952, 0.89.0-outposts5a3, CI green, 50 of 50 GameTests), Phase 5b part 1 (government outpost forms, their game effects, `allowsOutposts` and the codex, 0.92.0-outposts5b1, PR #111, merged dc48b3a, CI green, 52 of 52 GameTests), Phase 5b part 2 (government wall styles, 0.96.0-outposts5b2, PR #114, merged 48ae282, CI green), Phase 5b part 3 (the soak, D-O108, D-O109 and the spec 05 completion report, 0.97.0-outposts5b3 provisional, PR #118; spec 05 complete pending Scott's in-game checks); see
  `.claude/rules/factions.md`. Phase 6 CI run 47612703179 was green, including a soak of 55 AI settlements over
  100 days (worst day 33.9 ms). Don't reuse branch `claude/project-thread-y09okx` (PR #21 was merged into it by
  mistake after PR #19 closed); start new branches from `main`.
- Founding sites (0.100.0-sites, `docs/17-founding-sites.md`; Scott 2026-12-08: towns with borders but no buildings,
  chose "Fix it plus a ground-levelling structure"): planned sites are screened from the generator on a background
  thread (`worldgen/SiteScreen`, `core/SiteScreenWorker`), a town refused for water or terrain moves to the nearest land
  that fits (`SiteWatcher#rescreen`, at most twice), founding levels the ground (cut 10 / fill 8, `levelledRoughness`
  7.0), blends the land around each building to a one-in-one slope out to `blendApron` 8 (`settlement/GroundBlend`) and drains/banks water and lava there (Scott: "blend smoothly ... liquid properly contained", D-S5), and retries a ground refusal after 1,200 ticks. One AI town per world is planned 300 to 1,200 blocks due N/E/S/W of spawn (`worldgen/NearSpawn`, config `nearSpawnTown/Min/Max`, docs 17.6; Scott's "between 300 - 1200 blocks of at least 1 cardinal direction", reading D-S4); `minSpawnDistance` default 1000 -> 300. Cause found in Scott's AExM logs: Wickstead, Marlmere,
  Hollowdale refused for water/terrain and never founded while their borders showed. Part 2 (0.109.0-flatten, docs
  17.8): world-gen feature `colonynations:site_flatten` (biome modifier, `raw_generation`) smooths the ground of
  planned ABSTRACT AI sites in new chunks only, from an immutable snapshot published every 100 ticks (`worldgen/SiteFlatten`,
  config `flattenSites/flattenRadius/flattenApron`); no buildings. Scott said 2026-12-08: test and install only in
  the "MineColonies Addons Test" instance from now on.
- The GameTest `toolsandplanting` failed on `main` (issue #24, risk R-G11). PR #26 (0.7.1-cures, merged 6c14dac, CI
  green): AI towns hand sick citizens their cure, since MineColonies leaves a sick citizen without a hospital
  wandering forever (most likely cause, not proven from the failing log). See `docs/claude/ci-and-testing.md`.
- Spec 02 Phase 1 (PR #27, merged) replaced Nations Q3: a player's colonies form one faction
  (`factions.playerColoniesFormOneFaction`); `nations.groupPlayerColonies` is no longer read.
- Researched against MineColonies 1.1.1420 (tag `v1.21.1-1.1.1420`) and Structurize 1.0.840.
- Scott's decisions: AI settlements only on unexplored land (2026-12-05). 7 town-to-player standings, quests and
  culture dialogue (2026-12-06, `docs/10`). Phase 6.1 (2026-12-06): AI workers always carry vanilla tools of their
  job, and AI towns plant what they need with the right building. Questions Q1-Q18 in `docs/09` are undecided.
- Verified MineColonies facts:
  - `createColony` needs a Player (a FakePlayer works). A colony with no online owner/officer and no visitor is
    INACTIVE.
  - A creative paste of a NEW hut never registers beds/racks (fixed by this mod's `BlockRegistration`).
  - MineColonies drops unknown happiness-modifier ids when a citizen loads (and the client hides them), so event
    happiness is re-applied every minute.
  - Structurize paste calls `Block#setPlacedBy`, so a pasted scarecrow registers its farm field if the spot is
    claimed; a farmer only claims a field that has a seed.
- 6.1 design: `core/Provisioner` (job kits, Tool requests filled by insert + `overruleRequest`, growers' seeds etc.),
  `settlement/FarmFields` + `FieldPlots`, config section `provisioning` (`providedToolMaxLevel` 2 = iron,
  `aiFieldsPerFarmer` 1). AI towns have no plantation/florist buildings (Q18).
- Known, not fixed: a village in the "Minecolonies Original" style got 9 of 11 buildings and no warehouse in CI;
  tests pin style pack Caledonia. The GameTest world is superflat (y -60, no trees).
- GameTest gotchas: a founded village's centre is near the target, so distances are not round; trust below 50
  drifts +0.1/day; GameTest classes need public methods. `EventService.treatAsOnline` is a GameTest hook, and so is
  `PowerService.testProximity` (static, null in play; pins proximity for chosen pairs in `PowerStrategyGameTests`).
- Data is generated: edit `tools/textgen/*.py`, then run the generator as the mod's `README.md` says; validate with
  `python3 -I tools/validate_data.py .`.
- None of Dynasty, Tensura x MC, Colonies at War, War 'N Taxes, Trade Post or ColonyAutopilot are in the pack. War 'N Taxes
  has a NeoForge 1.21.1 build (CurseForge 1129258, file 8532793); Government Phase 4 detects its mod id (`war/WarAddons`,
  checked against the jar by a CI step).
- On the PC: 0.36.0-power4 installed 2026-12-07 ~01:47 UTC (main CI run 47730345096, jar 1,593,690 bytes, SHA-256
  EAB7379903657BC782A615D8B17C1475DBD509BC58A374FFC4E59038DAC1B40C), replacing 0.6.1-tools; backup
  `colonynations-update-20261206-1840` (full `saves\TEST`, the 0.6.1 jar, the instance's
  `config\colonynations-server.toml` and its .bak files). The first load converts TEST to schema 2 (one-way). Not
  played yet. Scott was asked to try trading in TEST; no report yet.
  Note: the server config is the instance's `config\colonynations-server.toml`, not `saves\TEST\serverconfig`.
