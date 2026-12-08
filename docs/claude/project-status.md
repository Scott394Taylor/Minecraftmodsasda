# Project status snapshot (2026-12-07, updated 02:45 UTC)

Written at the handoff from Claude cloud sessions to Claude Code on Scott's PC. It goes stale: check the live state
with `gh pr list`, `gh issue list` and the instance's `mods` folder, and update this file when something changes.
Per-addon detail (next phases, open questions): `handoff.md`.

## Open pull requests

| PR | Branch | What | State |
|---|---|---|---|
| #6 | `chore/repo-scaffold` | Charter repo layout: `pack/` snapshot of configs, issue and PR templates, `checks.yml` (JSON/TOML parse, no JARs/logs/saves/secrets), `docs/` (CHANGELOG, CONTRIBUTING, CREDITS, DECISIONS, KNOWN_ISSUES), `.gitignore` | Open since 2026-12-02. It has no check runs at all: they never started during that day's GitHub Actions outage. Its `build-mods` job only builds folders that have a `gradlew`, and no addon has one. Closes #4. |
| #8 | `claude/project-thread-wubf2u` | Colony Trade 0.1.0 | Open. Scott tested trading in game: OK. |
| #100 | `claude/project-thread-7dtlq4` | Colony Freight 0.6.1-tickbudget: a Dispatcher pass spread over ticks within the 1 ms budget | Open, ready for review, CI green; installed in MineColonies Addons Test |
| #163 | `claude/colonyfreight-phase6b` | Colony Freight 0.6.2-sundays: days follow the sun (audit SP-3), stacked on #100 | Open, CI green (7 of 7 GameTests) |

Merged (all by Scott): #9 Colony Minds Phase 0; #10, #20 Colony Relations Phases 0 to 4; #11, #19 Colony Nations
Phases 0 to 6 and 6.1; #23 Government v2 Phase 0 and 1 (Factions 01); #26 the issue #24 fix and #27 Factions 02 Phase 1
#28 Factions 02 Phase 2, #29 Phase 3, #30 Phase 4, #31 Phase 5, #32 Government Phase 2, #33 Phase 3 part 1, #34 Phase 3 part 2, #36 Phase 4, #37 Phase 5 part 1, #38 Phase 5 part 2, #39 Phase 6 part 1, #40 Phase 6 part 2, #41 Phase 7 part 1, #42 Phase 7 part 2, #43 Phase 7 part 3a with Colony Relations 0.5.0-unfree, #44 Phase 7 part 3b, #45 Phase 7 part 3c, #46 Territory (Factions 03) Phase 0 and 1, #47 Territory Phase 2, #48 Territory Phase 3, #49 Territory Phase 4, #50 Territory Phase 5, #51 Territory 5.1, #52 Balance of Power (Factions 04) Phase 0 and 1, #53 Phase 2, #54 Phase 3a, #55 Phase 3b, #56 Phase 3b.1 (merge dd8a96c, 2026-12-06 22:55 UTC) and #57 Phase 3c (merge d4b0eaa, 2026-12-07 about 00:05 UTC, CI green), #58 Phase 4 with D-P40 (merge 479fa32, 2026-12-07 01:39 UTC, CI green; spec 04 complete), #59 Outposts (Factions 05) Phase 0 docs (merge c4b405e), #60 Outposts Phase 1a (merge 0993bcc, 2026-12-07 about 02:25 UTC), #61 Outposts Phase 1b part 1 (merge 77e67d2, CI green), #62 Outposts Phase 1b part 2 (merge 9d88cee, CI green, 20 of 20 GameTests) (all thirty-six merged by the Factions thread under Scott's full permission); #67 Outposts Phase 2a (merge 5b2dbc1, 2026-12-07, CI green, 24 of 24 GameTests); #71 Outposts Phase 2b part 1 (merge 44bd3c7, 2026-12-07, CI green, 32 of 32 GameTests); #75 Outposts Phase 2b part 2 (merge d117b50, CI green, 34 of 34 GameTests); #79 Outposts Phase 2b part 3a (merge bfd3001, 2026-12-07, CI green, 36 of 36 GameTests); #80 Outposts Phase 2b part 3b (merge 8368bfa, 2026-12-07, CI green, 36 of 36 GameTests); #81 Outposts Phase 3a (merge d98a5c2, CI green, 41 of 41 GameTests); #86 Outposts Phase 3b (merge 386e31e, CI green, 43 of 43 GameTests); #88 Outposts Phase 3c part 1 (merge ac7874c, CI green, 43 of 43 GameTests); #91 Outposts Phase 3c part 2 (merge 6316c5a, CI green, 43 of 43 GameTests); #95 Outposts Phase 4 (merge b50dac1, CI green, 44 of 44 GameTests); #103 Outposts Phase 5a part 1 (merge b064bbf, 2026-12-07, CI green, 45 of 45 GameTests); #105 Outposts Phase 5a part 2 (merge 5e01593, CI green, 49 of 49 GameTests); #108 Outposts Phase 5a part 3 (merge 08b8952, CI green, 50 of 50 GameTests); #111 Outposts Phase 5b part 1 (merge dc48b3a, 2026-12-08, CI green, 52 of 52 GameTests); #12 to #17 Colony Freight Phases 0 to 6b;
#22 the first version of these Claude Code docs. #21 (Government v2) was merged into PR #19's branch
`claude/project-thread-y09okx` nine seconds after #19 itself, so it never reached `main` directly; #23 carried the
same work to `main`. Don't reuse `claude/project-thread-y09okx`.

The cloud project thread "Build faction government modules" works on the Factions specs again (branch
`claude/project-thread-y3grm8`); the local Claude Code migration was reversed at 09:42 UTC. PR #58 (Balance of Power
Phase 4, the soak, plus D-P40) merged 2026-12-07 and completed spec 04; PR #59 (spec 05 Outposts Phase 0, docs) merged
as c4b405e; PR #60 (Outposts Phase 1a, 0.37.0-outposts1a) merged as 0993bcc; PR #61 (Outposts Phase 1b part 1,
0.39.0-outposts1b) merged as 77e67d2; PR #62 (Outposts Phase 1b part 2, 0.40.0-outposts1b2) merged as 9d88cee; PR #67 (Outposts Phase 2a,
0.43.0-outposts2a) merged as 5b2dbc1 (CI green, 24 of 24 GameTests). PR #71 (Outposts Phase 2b part 1, 0.48.0-outposts2b1,
wall blueprints, styles and pure build rules) merged as 44bd3c7 (CI green, 32 of 32 GameTests). PR #75 (Outposts Phase 2b
part 2, 0.55.0-outposts2b2, simulated AI wall building) merged as d117b50 (CI green, 34 of 34 GameTests). PR #79
(Outposts Phase 2b part 3a, 0.56.0-outposts2b3, wall work orders, raise action, paste at materialization) merged as
bfd3001 (CI green, 36 of 36 GameTests, after fix commit b4154e7 for the dirt-over-`#minecraft:dirt` count). PR #80
(Outposts Phase 2b part 3b, 0.59.0-outposts2b4, wall checks and repair, in-game check list) merged as 8368bfa (CI green,
36 of 36 GameTests); with it Phase 2b is complete. PR #81 (Outposts Phase 3a, 0.64.0-outposts3a, supply and isolation)
merged as d98a5c2 (CI green, 41 of 41 GameTests). PR #86 (Outposts Phase 3b, 0.67.0-outposts3b, effects: outposts as
influence sources, in threat and border proximity, and as war staging) merged as 386e31e (CI green, 43 of 43
GameTests). PR #88 (Outposts Phase 3c part 1, 0.70.0-outposts3c1: panel type and glyph, walled map marker, payload
GameTest, staffing of empty jobs) merged as ac7874c (CI green, 43 of 43 GameTests). PR #91 (Outposts Phase 3c part 2,
0.74.0-outposts3c2: the Outpost window) merged as 6316c5a (CI green, 43 of 43 GameTests); `main` is 0.74.0-outposts3c2.
PR #95 (Outposts Phase 4, parts 1 and 2, 0.79.0-outposts4: AI site selection, soak and in-game site search test)
merged as b50dac1 (CI green, 44 of 44 GameTests). PR #103 (Outposts Phase 5a part 1, 0.83.0-outposts5a: outposts
without a real colony change hands by siege, peace term or surrender, are abandoned and chartered) merged as b064bbf
(CI green, 45 of 45 GameTests); Capitals PR #102 then took 0.84.0 (merge b72a50a) and Economy PR #101 took
0.85.0-economy2b (merge 5b7e219), and Capitals PR #104 0.86.0-capitals6 (merge 52e65fe). PR #105 (Outposts Phase 5a
part 2, 0.87.0-outposts5a2: real outposts change hands and are abandoned) merged as 5e01593 (CI green, 49 of 49
GameTests); `main` is 0.87.0-outposts5a2 at that merge. PR #108 (Outposts Phase 5a part 3, 0.89.0-outposts5a3: the
player's charter and abandon buttons, and real outposts chartered; 0.88.0 went to Economy PR #106, merge bf528e3)
merged as 08b8952 (CI green, 50 of 50 GameTests, run 47945802553); `main` is 0.89.0-outposts5a3 at that merge (Capitals
PR #107, merge 13975fe, did not change the version). PR #111 (Outposts Phase 5b part 1, 0.92.0-outposts5b1, after Economy PR #109, 0.90.0, merge 0be1207, and Capitals PR #110, 0.91.0, merge 7f988b0: government outpost
forms, their game effects, `allowsOutposts` and the codex) merged as dc48b3a (2026-12-08, CI green, 52 of 52
GameTests). Outposts Phase 5b part 2 (0.96.0-outposts5b2; 0.93.0 went to Economy PR #112, merge 622bf5d, 0.94.0 to Capitals PR #113, merge 446b23b, and 0.95.0 to Economy PR #115, merge 8161478;
government wall styles for sunreach and jadecourt) merged as PR #114 (merge 48ae282, CI green). Outposts Phase 5b
part 3 (0.97.0-outposts5b3, provisional: the 200-day soak, D-O108 no network migration out of or into outposts, D-O109
a depopulated outpost abandoned at dawn instead of a silent ruin, the spec 05 completion report) is PR #118; with it
spec 05 is complete, pending Scott's in-game checks (outposts design 18.1). Versioning
(agreed with Capitals and Religion, 2026-12-07): no thread reserves numbers; each PR takes the next free minor on
`main` when it merges `main` before its final CI. Since 2026-12-07 02:14, 02:16
and 02:37 UTC (Scott) spec 06 (Emerald Economy) runs in its own cloud thread on branch `claude/project-thread-o6p7lf`,
spec 07 (Religion) on branch `claude/project-thread-f56kkx`, and spec 08 (Capital Settlements) in its own thread "Build
Capital Settlements faction module", each from its Phase 0 plan in the cloud project's shared notes folder
(`notes/factions-plans/`, not in the repo); 0.38.0 is reserved for the Emerald Economy thread's first code PR.

## CI on `main`

| Workflow | Last run on `main` | Result |
|---|---|---|
| colonynations | Not yet updated for PR #57 (merged as d4b0eaa, 2026-12-07 about 00:05 UTC, after a green PR run) or PR #56 (dd8a96c): check its runs with `gh run list`. Before them: PR #55's re-run (green, 17/17 GameTests; merged as e624d13). The push runs on `main` for 20202a9 (after #54) failed one time limit on a slow runner (events soak: 4 new days over 50 ms; same code as the green PR run); see ci-and-testing.md "Time limits and runner speed" | See note |
| colonyrelations | PR #43's run 47677640112 (b18aadf, green first try; merged as 8c75010) | Green |
| colonyfreight | 47595859287 (17dcbcd, PR #17 merge) | Green |
| colonyminds | 47596794058 (5359fd0) | Green |

## Open issues

| # | Labels | Title | Notes |
|---|---|---|---|
| 1 | crash, P0 | Structory: Towers 26.2 jar crashes launch (Missing ModLoader) | The audit disabled the jar (a build for Minecraft 26.x) |
| 2 | update, P0 | Bump NeoForge 21.1.238 -> 21.1.268 for updated mods | Scott switched the instance to 21.1.268 |
| 3 | bug, P0 | jadecolonies needs Domum Ornamentum >= 1.0.233 (installed 1.0.231) | The audit advised leaving jadecolonies disabled |
| 4 | chore, P1 | Snapshot the instance into the repo (manifest, configs, docs, CI) | PR #6 |
| 5 | chore, P2 | Add read-only instance audit script | Not started |
| 7 | crash, P0 | Crash at launch: Sentry Mechanical Arm 1.3.7 mixin fails on TaCZ 1.2.0 | The audit disabled Sentry Mechanical Arm and a duplicate TaCZ 1.1.8 jar |
| 35 | type: bug, P2 | Colony Nations: AI hamlet founded in Colonial style places only its town hall | Found by PR #34's CI (run 47656201067). Cause not proven; R-G19. The founding GameTests now pin their style. |

Issues #1 to #7 all date from the 2026-12-02 audit, which worked around most of them in the instance without closing
them. Ask Scott whether to close or update them.

## In-house builds installed on the PC

| Mod | Version | Installed (Scott's local date) | From | Same as `main`? | Played? |
|---|---|---|---|---|---|
| colonytrade | PR #8 build | 2026-12-05 | PR #8 CI | Not on `main` | Trading tested OK |
| colonyminds | 0.0.1-design | 2026-12-05 | run 47508542570 (be9a265) | No: `main` adds the switch-off when Colony Relations is loaded | No |
| colonyrelations | 0.4.0-phase4 | 2026-12-05 | run 47614313586 (6b19fe3) | No: `main` is 0.5.0-unfree (0.4.1 keys: Talk on mouse 4, Journal on Shift+Left Alt; 0.5.0 romance veto for Colony Nations captives) | Not on 0.4.0 |
| colonynations | 0.36.0-power4 | 2026-12-07 ~01:47 UTC (backup `colonynations-update-20261206-1840`: full `saves\TEST`, the 0.6.1 jar, the instance's `config\colonynations-server.toml` and its .bak files) | `main` CI run 47730345096 (jar 1,593,690 bytes, SHA-256 EAB7379903657BC782A615D8B17C1475DBD509BC58A374FFC4E59038DAC1B40C) | No: `main` has 0.74.0-outposts3c2 (merge 6316c5a); open PR #95 brings 0.79.0-outposts4 (CI pending (GitHub Actions was blocked by a billing problem from 2026-12-07 ~17:35 UTC until the repository went public at ~18:03 UTC). The first load converts TEST to save schema 2 (one-way). Server config: the instance's `config\colonynations-server.toml`, not `saves\TEST\serverconfig` | No |
| colonyfreight | 0.6.0-phase6 in AExM; 0.6.1-tickbudget in MineColonies Addons Test | AExM 2026-12-05; Addons Test 2026-12-08 14:17 Denver (backup `colonyfreight-install-20261208-1417`) | run 47585802392 (59318bb); run 47892892716 (PR #100, 2dfd1eb) | Addons Test: ahead of `main` (PR #100) | No |

## Waiting on Scott

- Review or merge PRs #6, #8 and #100.
- GitHub Actions billing: from 2026-12-07 ~17:35 UTC no workflow ran on any branch because of an account billing
  problem; jobs run again since the repository went public at ~18:03 UTC (standard GitHub-hosted runners are free for
  public repositories). Everything pushed is now public.
- Backups: the charter says keep the last 5; the backups folder had 23 entries at the last count and none were
  pruned, because pruning was raised with Scott and not answered. Don't delete backups without his OK.
- Whether to install a fresh Colony Minds build (Colony Nations 0.36.0-power4 was installed 2026-12-07).
- Colony Freight: review or merge #100 (installed in MineColonies Addons Test) and #163; whether to accept the missed
  30% target.
- The open questions per addon in `handoff.md` (Nations Q1-Q18, Government D-G1 to D-G9, Relations Q12-Q18,
  Minds Q1-Q10, including Q10's "design only until you say go").
- Balance of Power (PR #58, power `risks-and-questions.md`, D-P40): Scott answered the runaway-leader question on
  2026-12-07 ("Add a runaway-leader rule"). The coalition-treaty relief added with it (one standing tier less for a
  defensive pact or alliance between factions balancing the same target) is a reading he may reverse. Nothing is
  blocked on it.
- Outposts (outposts `risks-and-questions.md`): D-O8 (Builder's Hut counts toward the 3-hut cap), D-O23 (Shogunate
  one-castle rule), D-O29 (outposts keep their caps while the module is off) and D-O33 (whether to allow one
  residence per outpost, counting toward the cap), defaults kept. Nothing is blocked. In-game check from PR #61
  (R-O27): as an Officer of a full outpost, try a 4th hut with the build tool; expect MineColonies' "no permission"
  message and the hut item still in the inventory.
- The open P0 issues above.
