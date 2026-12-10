# Handoff: where each addon stands (2026-12-07, updated 02:45 UTC)

Written at 09:40 UTC for a move to local Claude Code; that move was reversed and the cloud project thread for the
Factions specs resumed (updated after PR #30 merged and the Factions 02 Phase 5 PR opened). A local session can pick up at any time. Read this with `project-status.md` (PRs, issues) and the addon's `.claude/rules/<modid>.md`.

## Summary

| Addon | On `main` | Installed on the PC | Open PR | Next step | Spec |
|---|---|---|---|---|---|
| Colony Trade | not on `main` | PR #8 build (trading tested OK) | #8 | Scott reviews and merges #8 | none (chat request) |
| Colony Minds | 0.0.1-design | 0.0.1-design, built before a later fix (see below) | none | Phase 1 MVP: safer citizens | `mods-src/colonyminds/docs/08-roadmap.md` |
| Colony Relations | 0.6.0-faith (faith factor, clergy at weddings and funerals, with Religion 5a, PR #89; before it 0.5.0-unfree, PR #43); 0.7.0-singleplayer open (Realm Ledger audit fixes, People pages) | 0.6.0-faith since 2026-12-07 (with Colony Nations 0.76.0) | none | Phase 5: content and balance | `docs/specs/MineColonies_Relationship_System_Subagent_Prompt.md` |
| Colony Nations | 0.75.0-capitals4d (merge 1fb3206, Capitals PR #92; Outposts Phase 3c part 2, 0.74.0-outposts3c2, PR #91, merge 6316c5a; Emerald Economy Phase 1b, 0.73.0-economy1b, PR #90, merge 3a8f15e; Religion Phase 5a, 0.72.0-religion5a, PR #89, merge fd88312; Capitals Phase 4 part 2, 0.71.0-capitals4b, PR #87, merge 5773094; Outposts Phase 3c part 1, 0.70.0-outposts3c1, PR #88, merge ac7874c; Religion Phase 4b, 0.68.0-religion4b, PR #85, merge 81c7f72; Outposts Phase 3b, 0.67.0-outposts3b, PR #86, merge 386e31e; Capitals Phase 4 part 1, 0.65.0-capitals4a, PR #84, merge 9adf627; Outposts Phase 3a, 0.64.0-outposts3a, PR #81, merge d98a5c2; Religion Phase 4a, 0.63.0-religion4a, PR #83, merge 636268b; Capitals Phase 3, 0.62.0-capitals3, PR #82, merge 6ce7f9d; Religion Phase 3, 0.61.0-religion3, PR #78, merge d8a0a9f; Capitals Phase 2 part 2, 0.60.0-capitals2b, PR #77, merge 3feaff5; Outposts Phase 2b part 3b, 0.59.0-outposts2b4, PR #80, merge 8368bfa; Outposts Phase 2b part 3a, PR #79, merge bfd3001; Outposts Phase 2b part 2, PR #75, merge d117b50; Outposts Phase 2b part 1, PR #71, merge 44bd3c7; Emerald Economy Phase 1a, PR #65; Outposts Phase 2a, PR #67, merge 5b2dbc1; Outposts Phase 1b part 1, PR #61, merge 77e67d2; Outposts Phase 1b part 2, PR #62, merge 9d88cee; Outposts Phase 1a, PR #60, merge 0993bcc; BoP Phase 4 soak plus D-P40 runaway-leader rule, PR #58; spec 04 complete; Outposts Phase 0 docs, PR #59) | 0.76.0-religion5b since 2026-12-07 18:21 UTC (main run 47888048147), not played yet | Spec 05 Outposts Phase 5b part 3 (0.97.0-outposts5b3, provisional; soak, D-O108, D-O109, completion report; PR #118; part 2, 0.96.0-outposts5b2, PR #114, merged 48ae282; part 1, 0.92.0-outposts5b1, PR #111, merged dc48b3a) | Spec 05 is complete once PR #118 merges, pending Scott's in-game checks (outposts design 18.1) and his answers in `mods-src/colonynations/docs/outposts/completion-report.md`; 06 and 07 run in their own threads, from their Phase 0 plans | `docs/specs/factions/05_...` to `08_...` + `notes/factions-plans/` (cloud project) |
| Colony Freight | 0.6.0-phase6 plus the Dispatcher fix (PR #18) | 0.6.0-phase6, before the fix | #100 (tick budget) | Scott reviews #100 | `docs/specs/MineColonies_Logistics_Redesign_Subagent_Prompt.md` (all phases done) |

In-game results Scott has reported: Colony Trade's trading works, and the Nations bookmark works. The builds now
installed of Minds, Relations, Nations and Freight have not been played yet. Playing them in the TEST world is the
check every addon still needs.

## Colony Trade (`colonytrade`)

- Code: branch `claude/project-thread-wubf2u`, PR #8 (open since 2026-12-05, no conflicts on 2026-12-06, CI builds
  the jar).
- Installed: a PR #8 build. Scott tested trading between colonies: OK.
- Next: merge #8 (Scott's call). No further phases were asked for.
- Open: the Freight Dock IMC link (`freight_dock`) has no Colony Trade side yet (Colony Freight D21).
  Colony Nations Q1 asks whether Trade's routes should stay separate from Nations' caravans (recommended: separate).

## Colony Minds (`colonyminds`)

- `main`: 0.0.2-design, Phase 0 (design docs and a compiling skeleton) plus the Realm Ledger single-player audit fixes
  (PR #161, 2026-12-08): no online-manager wait for autonomous upgrades, one day rule (`core/GameDays`: a slept night
  is a day, Scott's Q-L1 answer), chat by distance, save schema 2. Not playable.
- Installed: 0.0.1-design built from commit be9a265 (run 47508542570). `main` has a later change in the same version
  (from PR #10): Colony Minds turns its relationship graph off when Colony Relations is loaded. The PC's jar does
  not have it, and Colony Relations is installed. Rebuild from `main` before playing with both.
- Next: Phase 1 "MVP: safer citizens" (hazard-aware navigator, hazard memory, fire/water reactions, stuck tiers,
  GameTests G-A1 to G-A7), but only once Scott says go: Q10 below keeps the addon design-only until then. Exit: in
  30 minutes no citizen walks through fire/lava-adjacent nodes when a detour exists, under 0.5 ms/tick. Phase 2
  (autonomy) and Phase 3 (relationship hooks) follow; Phase 3 touches what Scott moved to Colony Relations on
  2026-12-05.
- Open questions (`docs/09-open-questions.md`, current default in brackets): Q1 propose a path-cost hook upstream
  (not proposed), Q2 write MineColonies' partner field (no, mirror only), Q3 Pathfinding Edition (defer when
  present), Q4 upgrade budget (1 upgrade per 7 days, max level 3, REQUEST mode), Q5 light reads off-thread
  (`darkPenalty` off), Q6 Mind bookmark position (fix after a screenshot), Q7 MindOfTheColony (no special handling),
  Q8 final name (`colonyminds`), Q9 text display (bubbles + Mind-tab log), Q10 running an addon MineColonies' team
  says it does not support (design only until Scott says go).

## Colony Relations (`colonyrelations`)

- `main`: 0.4.0-phase4 (PR #20 merged 2026-12-06): Phases 0 to 4 (social core, life paths, player romance, all
  events, Social tab, family tree, adoption, reputation).
- Installed: 0.6.0-faith since 2026-12-07 18:21 UTC (main run 47846860442, jar 513,094 bytes, SHA-256
  1C6D151D03B6127C7C0244277ACB9FD4AE7E4F34694FF7D92B07B686E3A709FB), installed with Colony Nations 0.76.0; the old
  0.4.0-phase4 jar and both configs are in backup `colonynations-update-20261207-1121`. Not played yet. Earlier backup
  with the 0.2.0 jar and the TEST world: `colonyrelations-0.4.0-install-20261205-2247`.
- 0.7.0-singleplayer (2026-12-08, branch `claude/project-thread-k0jkts`, after Scott's "Yes, apply them" to the Realm
  Ledger's single-player audit and "a slept night is a day" on Q-L1): `officersCanLead` and `ignoreWhenOffline` removed
  (windows count colony hours; owner or Officer rank leads), dates saved as colony notes, the Journal key retired and
  the Journal, Social page and family trees sent to the Ledger's People chapter over IMC `ledger_register`
  (`integration/LedgerPages`); `/colonyrelations journal` opens the old window. Report: `docs/single-player-report.md`
  (D48-D51). Colony Nations' `faction/KeybindRegistry` still lists `key.colonyrelations.journal`: the Ledger thread
  removes it.
- 0.5.0-unfree (PR #43, merged 8c75010 with Colony Nations 0.23.0): other mods may name unfree citizens over IMC
  (`romance_veto`, `integration/Vetoes`); RomanceGate rule 1b refuses them (Colony Nations' war captives). Ground
  truth correction: MineColonies reuses citizen ids (R25).
- 0.6.0-faith (built with Colony Nations' Religion 5a, same PR): `integration/Faiths` reads Colony Nations' IMC
  `citizen_faith`, `faith_affinity`, `rite_officiant`; the affinity baseline adds `faithAffinity` (5, config `faith`)
  x the faith factor (`Compatibility.withFaith`); weddings and the grief event's "Hold a funeral" name the clergy
  officiant where Colony Nations says that tradition's clergy officiated (`clergyRites`). `Vetoes` now reads only its
  own IMC method (FML's IMC stream removes every message it passes). Effect type `rite`; `Effects.Context` carries the
  event's data. `CompatibilityTest` (3).
- Next: Phase 5 "Content and balance": dialogue library to target, balance pass, complete translations,
  compatibility checks with popular MineColonies addons. Exit: no event fails the balance validator; tick cost
  < 0.5 ms. The spec expects play-testing before balancing (Q9 waits on play).
- Open questions (`docs/open-questions.md`, defaults in code), the ones from Phases 3 and 4 that need Scott:
  - Q12: a married player cannot divorce their spouse (the spec names a penalty but no way to do it).
  - Q13: citizens need a real Wedding Ring to propose (`ringlessProposals = false`, from Scott's "apply player
    romance rules to NPCs" note). Keep, or bring back Phase 2's proposal without a ring after 2 days?
  - Q14: default keys. Changed in 0.4.1-keys (Factions Phase 2 PR) to Scott's own bindings: Talk = mouse button 4,
    Journal = Shift + Left Alt (J clashed with Xaero's World Map x MineColonies, G with Fyrd 'N Fealty).
  - Q15: date-invitation odds `clamp(0.35 + R/100 + A/200 - T/100, 0.10, 0.95)` (the spec gives none).
  - Also unanswered: Q16 defaults for events without an "Ignore", Q17 reputation points and trait weights,
    Q18 leader's-children rules. Q1 to Q11 list the other defaults in use.

## Colony Nations (`colonynations`) and the Factions modules

- `main`: 0.7.1-cures = Nations Phases 0 to 6 plus 6.1 tools/planting (PR #19), Government v2 Phase 0 and 1
  (Factions spec 01; PR #21 merged into PR #19's branch by mistake, then PR #23 to `main`, merge f488a42), and the
  sick-citizen fix for issue #24 (PR #26, merge 6c14dac; CI run 47636894961 green, all GameTests).
- Also on `main`: 0.8.0-factions1 (PR #27, merge 97202c1, 2026-12-06 10:25 UTC; CI run 47638382473 on `main` green):
  Factions spec 02 Phase 1. A player's colonies form one faction; invite, accept, leave (3-day cooldown, Stability cost); faction ranks written as MineColonies
  Officer or Friend ranks in every faction colony (hand-set ranks never touched); a lost capital passes by spec 08's
  order and a faction with no settlement left ends; faction events and API queries. Docs:
  `mods-src/colonynations/docs/factions/` (ground-truth, design, roadmap, risks-and-questions). No save schema change.
- MineColonies Addons Test, current (2026-12-08 about 21:25 UTC, after Scott's "go", Minecraft closed): Colony Nations
  0.142.0-capitals13 (main run 48161443810 on 047534b4; jar 6,635,878 bytes, SHA-256
  C21656AE6485506B3236EFD206B07EB49FE5884E13949A8BA56A465CC9304D23; includes the whole Realm Ledger, spec 09, to
  0.134.0-ledger6c), replacing 0.104.0-border (0.105 to 0.141 were never installed there); with Colony Minds 0.0.2-design
  (run 48163330320, 271,139 bytes, SHA-256 4E8A12D2F529485F3AA49B55E19DA65BF11F698C5E24D063981C326DCCE5D11F) and Colony
  Relations 0.7.0-singleplayer (run 48163494848, 529,123 bytes, SHA-256
  51D0E224FF0816376A2DE4A769ECBAB1B0FE4A2145883F6B2F412C58B90CF219). Colony Freight 0.6.1-tickbudget went in just
  before (Freight thread). Backup `backups\MineColonies Addons Test\colonynations-update-20261208-1418` (the three old
  jars in `removed-from-mods`, the whole `config` folder, 61 files, and `saves`, 1,919 files, 1.57 GB, checked equal).
  33 jars in `mods`; 6 backup folders there (pruning is Scott's call). Not played yet: the Realm Ledger checks are in
  `mods-src/colonynations/docs/ledger/ux-test-plan.md`.
- MineColonies Addons Test instance (Scott, 2026-12-08: test and install only there from now on; Arcanus Ex Machina
  keeps 0.94.0-capitals8 below): 0.103.0-capitals11 installed 2026-12-08 about 06:10 UTC (main run 47998068913 on
  2e65b95, the PR #125 merge; jar 5,771,759 bytes, SHA-256
  885E0CDB2A0A896A8A6F3DDCB50D54C6E0BD5B92872D18B4E6F9B5E0504D0415, 520 leader skins), replacing 0.100.0-sites. Backup
  `backups\MineColonies Addons Test\colonynations-update-20261207-2307` (old jar, `colonynations-client.toml`,
  `colonynations-server.toml`, the whole `saves` folder: 1,494 files, 1.21 GB, checked equal). Not played yet.
  Outposts 0.104.0-border is due to go in on top of it.
- Installed: 0.94.0-capitals8 since 2026-12-08 about 01:26 UTC (Scott asked for it; main run 47961029337 on 446b23b1,
  the PR #113 merge; jar 4,333,952 bytes, SHA-256 1A6C79CB01F58772FF62C63FD8B1C812D7F28100BF4FC05366D5381C3A457528),
  replacing 0.76.0-religion5b. Backup `colonynations-update-20261207-1826` (full `saves\TEST`, 3,663 world files,
  2.42 GB; the old jar in `removed-from-mods`; `config\colonynations-server.toml` with its .bak files and
  `colonynations-client.toml`; TEST has no `serverconfig\colonynations-server.toml`). The first load runs everything
  from 0.77 to 0.94 on TEST for the first time; never go back to 0.76.0 except by restoring that backup. Not played yet.
- Before that: 0.76.0-religion5b from 2026-12-07 18:21 UTC (main run 47888048147 on 21ee4f8, the PR #93 merge; jar
  2,993,233 bytes, SHA-256 916A816472B1C6596B6600AA30E784FF5853F669E7707795D6CDD947E3309193), replacing 0.36.0-power4,
  together with Colony Relations 0.6.0-faith. Backup `colonynations-update-20261207-1121` (full `saves\TEST`, 3,663
  files, 2.59 GB; both old jars in `removed-from-mods`; the instance's Colony Nations and Colony Relations configs with
  their .bak files). Save schema is still 2, so no world conversion; never go back to an older build once 0.76.0 has
  saved TEST. Not played yet.
- Before that: 0.36.0-power4 since 2026-12-07 ~01:47 UTC (main CI run 47730345096, jar 1,593,690 bytes, SHA-256
  EAB7379903657BC782A615D8B17C1475DBD509BC58A374FFC4E59038DAC1B40C), replacing 0.6.1-tools (run 47616098571). Backup
  `colonynations-update-20261206-1840` (full `saves\TEST`, the 0.6.1 jar, the instance's
  `config\colonynations-server.toml` and its .bak files). The first load converts TEST to save schema 2 (one-way: an
  older build cannot read it), so never go back to 0.6.x afterwards. Not played yet. The server config is the
  instance's `config\colonynations-server.toml`, not `saves\TEST\serverconfig`.
- Also on `main`: 0.9.0-factions2 (PR #28, merge 6b9597c, 2026-12-06 10:50 UTC; CI runs 47640562417 and
  47640562532 on `main` green): the Faction panel on a key (default comma; every letter is bound in Scott's pack and
  O is Iris), met factions only (the server never sends an unmet faction), cards, detail tabs, pins, show-on-map to
  chat, shared keybind registry (`docs/factions/keybinds.md`); Colony Relations 0.4.1-keys moved its defaults off
  G and J. Design section 11. Portraits still need a look in game (R-F4).
- Also on `main`: 0.10.0-factions3 (PR #29, merge 99dd66e, 2026-12-06 11:09 UTC; CI run 47641879810 green, 11/11
  GameTests): the faction network. Connectivity to the capital (`faction/Network.java`, design section 12 with a worked example), abstract AI roads,
  cut-off settlements (route past a Hostile faction) lose morale and faction Stability, freight, migration, knowledge
  and settlement roles (datapack `settlement_roles/`) in towns Colony Nations simulates, reinforcement as a hook,
  open-borders Friend rank for every faction member (R-F7), config `factions.network`, events
  `SettlementCutOffEvent` and `FactionRoadEvent`, API `connectivity`/`cutOff`/`settlementRole`, own-faction network
  view in the panel. No save schema change.
- Also on `main`: 0.11.0-factions4 (PR #30, merge 6a7544c; CI run 47644322309 green, 12/12 GameTests): faction goals. 11 goals
  and an 11-entry interaction matrix (datapack `goals/`, `goal_interactions/`, from `tools/textgen/factions.py`);
  government weights cite Historical Basis section 14 (sources G1-G9). `faction/Goals.java` and `faction/Terrain.java`
  (pure, `GoalsTest`); `FactionService#runGoals` at dawn (capital terrain probed once from the biome source, review
  every 30 days with 15 % hysteresis, forced by a new leader, government or capital; Opinion drift "Goals" capped at
  +-25). Goals weigh treaty factors, proposal chance, reach of new settlements, build needs, road length and raids.
  Config `factions.goals`, `GoalChangedEvent`, API `goals`, panel rows by insight. Design section 13, risks
  R-F22..R-F26. No save schema change.
- Also on `main`: 0.12.0-factions5 (PR #31, merge 8d0498b; CI run 47645962984 green): the last phase of spec 02.
  `FactionSoakTest` (10 AI factions, 100 days, 3 seeds: expansion factions founded 4.00 settlements per 100
  faction-days against 1.00 for seclusion; treaties per 100 pair-days 0.88 for complementary goals against 0.19 for
  conflicting), `GoalBalanceTest` (23,400 new factions: every goal is a primary goal 5.8% to 13.3% of the time),
  `LangKeysTest`, admin command `/colonynations goals <faction> [review]`. Spec 02 is complete.
- Government Phase 2 (PR #32, merged a9fa618 by the Factions thread, CI green, 0.13.0-government2): 23 policies
  (`policies/`, from `tools/textgen/policies.py`; one unique per government citing the Historical Basis), slots by
  Town Hall level, decree at Authority 60 or council vote; daily stat drift and Influence income; succession per
  government type (heirs, contests, Thing, elections every `government.electionDays`, Holy Lordship Council Rule);
  player delegation of policies (Advisory, Delegated, Autonomous, Influence reserve, Regent) with an advisor feed;
  `/colonynations government <faction>`. Design sections 11 to 15 in `mods-src/colonynations/docs/government/`; R-G2
  resolved; new risks R-G12..R-G14 and decisions D-G10, D-G11. No save schema change (additive fields).
- Government Phase 3 part 1 (PR #33, merged 665fc95 by the Factions thread, CI green, 0.14.0-government3), design
  section 16: seat effectiveness E changes outcomes; AI councils choose a course every 10 days from their
  ministries' needs, goals and leader traits and log it with a reason; config `government.ministries`; R-G15, R-G16,
  D-G12. No save schema change (additive fields).
- Government Phase 3 part 2 (PR #34, merged 416aaf2 by the Factions thread, CI green, 0.15.0-government3b), design
  section 17: 30 leader lines per government type plus trait variants (generated by `tools/textgen/leader_lines.py`;
  lines naming an institution cite its Historical Basis source), answers to proposals in the leader's words, and an
  Audience on the Faction panel's Diplomacy tab (proposals by envoy). D-G13, R-G17, R-G18.
- Government Phase 4 (PR #36, merged 726edef by the Factions thread, CI run 47660304518 green, 0.16.0-government4),
  design section 18: AI factions go to war with each other (grievances, ultimatums, declarations under truce and
  honour rules, abstract battles and sieges, war score, peace terms); players who met both sides get the news; Faction
  panel war rows; config `government.war`; War 'N Taxes detected by mod id `minecolonytax` (checked in CI). R-G20,
  D-G14. No save schema change (additive fields).
- Government Phase 5 part 1 (PR #37, merged 57d11f9 by the Factions thread, CI run 47663665842 green with 15
  GameTests, 0.17.0-government5), design section 19: wars with a player's faction behind `government.war.againstPlayers` (OFF by default, spec 01 "only when
  enabled"): ultimatum first, raids through MineColonies' raid manager only while its raiders cannot break blocks or
  doors (otherwise settled without raiders), culture raid types, caravan interdiction, peace answered by the player,
  War Room on a foreign faction's Diplomacy tab (Sovereign only). R-G21, R-G22, D-G15..D-G17. No save schema change
  (additive fields).
- Government Phase 5 part 2 (PR #38, merged f1f66c3 by the Factions thread, CI run 47665854921 green with 16
  GameTests, 0.18.0-government5b), design
  section 20: built joint projects between the two sides of an AI-versus-player war are contested objectives (nobody
  holds one at first; its benefits serve only the holder), besieged by the side ahead with the settlement-siege
  numbers; a faction member takes a real AI town by holding 16 blocks around its Town Hall for 300 seconds with no
  guard of the town in the area (config `captureRadius`, `captureSeconds`); during the war the faction's members get
  MineColonies' Hostile rank in the AI's real towns (`hostileGuards`, ranks recorded in `Settlement.hostileTo` and
  taken back at peace); occupation and liberation work for either side (`War.occupiedByDefender`). D-G18, R-G23
  (guard combat not seen in a real game). No save schema change (additive fields).
- Government Phase 6 part 1 (PR #39, merged 7610654 by the Factions thread, CI run 47668185312 green, 0.19.0-government6),
  design section 21: unrest (Stability below 35 for 20 days), AI crises that open a reform (council debate and vote,
  then a transition) or, with Legitimacy below 40, a rising that ends in a revolution (new government) or a coup, with
  a new ruler and 30 days of lower output; the player's Reform page (cost `government.reformCost` 40 Influence, can be
  abandoned); player factions are never overthrown (D-G19); D-G20 (numbers). API `StabilityThresholdEvent`.
- Government Phase 6 part 2 (PR #40, merged 64266c9 by the Factions thread, CI run 47670746524 green,
  0.20.0-government6b), design section 22: 24 government events in `government_events/` (from
  `tools/textgen/gov_events.py`), 20 that could happen then; historical ones cite Historical Basis sources; the
  player's Events page; 200-day soak (3 seeds): 3 wars, 108 treaties, 0 government changes, 98 events, lowest
  Stability 46.9 (D-G21: AI governments at peace do not fall; R-G24, R-G25).
- Government Phase 7 part 1 (PR #41, merged a750ad1 by the Factions thread; CI green after one re-run of the flaky
  `toolsandplanting`; 0.21.0-government7), design section 23: war captives as an abstract count (taking by war score,
  Stability, flight, revolt and opinion costs, documented labour, ransom, exchange, manumission, release, peace
  clauses, Captives page; D-G22, R-G26).
- Government Phase 7 part 2 (PR #42, merged ef6d590 by the Factions thread, CI 47675506751 green; 0.22.0-government7b),
  design section 24: the Sultanate's jizya, devshirme levy, Janissary corps (pay, Loyalty, donative, revolt) and the
  ruler's fifth, for AI factions in simulated towns, on a stand-in share of protected people until the Religion module
  (config `government.sultanate.protectedShare` 0.3; D-G23, R-G27). All 24 government events can now happen.
- Government Phase 7 part 3a (PR #43, merged 8c75010 by the Factions thread, CI green first try; 0.23.0-government7c,
  with Colony Relations 0.5.0-unfree), design section 25: captives live as real citizens of the holder's loaded capital (adults
  only, partner cleared, never guards, only the documented job, skills at half the free average, refused by Colony
  Relations' romance gate over IMC), marked by UUID in the save; Popular Support counts the franchise (adults who are
  not captives; `government.polisFranchise`). Config `government.captives.realCitizens`. D-G24, R-G28. No save schema
  change (additive list).
- Government Phase 7 part 3b (PR #44, merged 9fbbbae by the Factions thread, CI 47679252688 green first try;
  0.24.0-government7d), design section 26: validator rules "no NPC performs a rite involving killing" and "no person
  appears as an item or trade listing" (with a self-test), so all six content rules of deliverable 9 are enforced;
  institution audit (`docs/government/institution-audit.md`); R-G3 resolved (Bulín 1956 replaces the thesis); R-G29.
- Government Phase 7 part 3c (PR #45, merged 26a9a79 by the Factions thread, CI green first try, 16/16 GameTests; 0.25.0-government7e), design
  section 27: the 33 planned institutions get rules of their own in `government/Institutions.java` (stat targets,
  council votes, sortition, town output/growth/morale/defence, war strength, battles, the Polis Assembly, the Council
  of Ten, famine relief, compensation, cattle raids, closed ports, relay runners, ore depletion), each explained on the
  Institutions page; 68 of 77 institutions act in play, 9 wait for modules 04/06/07/08. Config
  `government.institutions.enabled`. `InstitutionsTest` (19). R-G30 (balance). This meets Phase 7's exit.
- Factions spec 03 (Territory and Borders) Phase 0 and 1: PR #46, merged e969db3 by the Factions thread (CI 47687298361
  green, 17/17 GameTests; 0.26.0-territory1). Docs `mods-src/colonynations/docs/territory/` (ground-truth, design with
  the ridge and strait worked examples, roadmap, risks-and-questions). Package `territory/` (pure: grid, terrain rules
  and cache, influence, multi-source Dijkstra `FieldJob`, `OwnershipJob` with river snap, smoothing, enclaves,
  hysteresis, `TerritoryCodec` save) plus `core/TerritoryService` (one engine per dimension, 500 microseconds per
  tick, never loads a chunk, refines estimates on `ChunkEvent.Load`, `SavedData` file `colonynations_territory`), data
  `terrain_costs/` and `expansion_drive/` (generated by `tools/textgen/territory.py`, Historical Basis section 15),
  API `territoryOwner/territoryContested/territorySize` and events, `/colonynations territory`, config section
  `territory`. Tests: `TerritoryTest` (16), GameTest `TerritoryGameTests` (batch `colonynations_territory`). No world
  save schema change (territory has its own file). Slice cost in CI: 95th percentile 1.2 ms, max 5.3 ms (Phase 5 item).
- Territory Phase 2 (0.27.0-territory2, design section 8), PR #47, merged 52590ab by the Factions thread (CI green after
  a fix: `defineInList` with `List.of` crashed writing a default server config): `core/TerritorySync` + pure `territory/SyncPlanner`
  (per-player palette of own + met factions, RLE region snapshots then changed regions, 8 KB/s budget, 64 KB burst,
  config `territory.sync`), payloads `TerritoryPalettePayload`/`TerritoryRegionPayload`, client `ui/TerritoryClient` +
  pure `ClientTerritoryStore`/`TerritoryColors`, Xaero's World Map layer `integration/xaero/WorldMapTerritoryHighlighter`
  registered by the one World Map Mixin `mixin/worldmap/WorldMapHighlighterRegistryMixin` (D-T1), schematic map
  `ui/ScreenTerritoryMap` (F6), layer key semicolon, client config `colonynations-client.toml`, colour avoidance
  `Factions.colorAvoiding`. Xaero's World Map compile-only (CurseMaven file 9067277 = the pack's 1.47.0).
- Territory Phase 3 (0.28.0-territory3, design section 9), PR #48, merged 744b9b5 by the Factions thread (CI green
  first try): the layer on Xaero's Minimap (second Mixin, `mixin/minimap/MinimapHighlighterRegistryMixin`; Minimap
  compile-only, CurseMaven 9067173 = the pack's 26.6.0), `FactionEnteredEvent` + "You are entering [Faction]" toast
  (30 s cooldown per faction, D-T10), server visibility mode `explored` (D-T9; explored chunks saved per player and
  dimension in `colonynations_explored`).
- Territory Phase 4 (0.29.0-territory4, design section 10), PR #49, merged 9e0ee7b by the Factions thread (CI green
  first try): border adjacency. Pure `territory/Adjacency` (border
  edges and contested chunks per pair, kept region by region from `OwnershipJob.adjacencyRegions`), `CapitalPath`
  (A* over sampled chunks, time-sliced), `BorderEffects` (formulas), `BorderDay` (daily drift and AI Border Disputes =
  incident `border_skirmish` + casus belli), `Traffic` (caravans and player crossings, memory only); server
  `core/TerritoryAdjacency`; hooks in `TradeService.route` (caravan risk), `Projects.evaluate` (border projects,
  `ProjectDef.border`), `Events.contestedWith` (player event "A Line in the Grass"); API `territoryAdjacency`,
  `territoryNeighbours`, event `BorderDisputeEvent`; `/colonynations territory adjacency <faction>`; config
  `territory.adjacency`. D-T11, D-T12, R-T20..R-T22.
- Scott decided 2026-12-06 18:34 UTC (D-T1): exactly two client Mixins, one per Xaero map at
  `HighlighterRegistry.end()` HEAD, gated by `requiredMods`. World Map one since Phase 2, Minimap one since Phase 3;
  no other Mixin.
  Pack Xaero versions come from `pack/manifest.json` (World Map 1.47.0, Minimap 26.6.0).
- In-game checks for Scott once installed: outline on the outer edge (R-T11), territory under or beside FTB claim
  colours (R-T13), semicolon toggles, F6 opens the map, territory on the Minimap (R-T16), the entering toast.
- Territory Phase 5 (0.30.0-territory5, design section 11), the last phase of spec 03, merged as PR #50 (45dedb8):
  drive modifier from goals, Ambitious/Cautious leaders and a Balance of Power hook (`TerritoryInputs.balanceOfPower`,
  for spec 04), founding reach by drive tier, naval capacity from a finished harbour project, benchmark
  `TerritoryPerfTest` (20 factions, 70 settlements: under 20 us per tick averaged over a day), a 200-day soak with and
  without borders (wars 3 -> 5, D-T14), compatibility notes from the pack manifest. D-T13, D-T14, R-T23, R-T24. Its
  GameTest found one estimate of an unloaded chunk on the vanilla noise generator costs about 5.9 ms (design 11.7).
- Territory 5.1 (0.30.1-territory5.1, design section 11.8), PR #51, merged 3af3997 (CI green): those estimates run on
  a background thread (`core/TerrainWorker`, config `territory.estimateThread`), so the server tick never waits for the
  generator (8.29 us per unloaded chunk on the server thread, was about 5,000; 400 of 400 thread answers equal
  server-thread estimates). R-T25. Spec 03 is complete.
- Balance of Power (spec 04) Phase 0 and 1 (0.31.0-power1), PR #52, merged f8bedd8 (CI green), docs `mods-src/colonynations/docs/power/`
  (ground-truth, design with the trade republic vs military order worked example, roadmap, risks-and-questions
  D-P1..D-P11, R-P1..R-P8). Pure package `power/` (`PowerIndex`, `PowerSources`, `PowerDay`, `PowerRecord`), server
  `core/PowerService` (reads real colonies' guards: armour, weapon, primary skill, military research), data
  `bop_weights/` (generated by `tools/textgen/power.py`), save `WorldState.power` (schema stays 2), API
  `balanceOfPower`, `powerRanking`, `registerPowerInput`, event `PowerRankChangedEvent`, Faction panel bars (own
  faction and allies only), `/colonynations power`, config section `power`.
- Balance of Power Phase 2 (0.32.0-power2), PR #53, merged a56b072 (CI green), design sections 10 and 11, D-P12..D-P20, R-P9..R-P11:
  estimates with error bands by intelligence (40/20/15/5%) and Paranoid/Ambitious bias (`power/perception`), threat
  score from Walt's four sources with levels and hysteresis (`power/threat`), save `WorldState.threats` (schema stays
  2), data `threat_coefficients/` and `trait_modifiers/`, API `perceivedPower`/`threat`/`threats`/
  `registerIntelligenceSource`, event `ThreatThresholdCrossedEvent`, panel estimates, threat list, ranking block,
  faction list sorted by BoP estimate, commands `power threats` and `power perceive`, config `power.threat`.
- Balance of Power Phase 3a (0.33.0-power3a), PR #54, merged 20202a9 (CI green), design section 12, D-P21..D-P25,
  R-P12..R-P14: each AI faction picks one of 7 strategies toward each significant threat (and Opportunist/Hegemonic
  toward weak or distracted neighbours), score = government weight (Historical Basis section 16, `strategy_weights/`)
  x trait multipliers x fit, 30-day hysteresis, Honor-bound rule; save `WorldState.strategies` (schema stays 2),
  `StrategyChangedEvent`, API `strategy`/`strategies`/`strategiesToward`, own-faction panel block, commands
  `power strategies`/`power strategy`, config `power.strategies`.
- Balance of Power Phase 3b (0.34.0-power3b), PR #55, merged e624d13 (CI green on the one allowed re-run; the first
  run failed only the territory slice time limit on a slow runner), design section 13, D-P26..D-P31, R-P15..R-P19: strategies now
  act and cost (spec 04 section 4, Rule 9). War: a strategy term in the declaration value, Opportunist and Hegemonic
  targets reviewed up to Neutral standing (D-P29, one data value to undo), power transition +5. Treaties and opinion:
  a shared threat raises security treaties' value and a "Common enemy" opinion modifier. Armament from Balance and
  Seclusion (war strength, simulated towns' defence need) with daily upkeep; Bandwagon costs Legitimacy and tribute to
  AI lords; territory drive 0.8..1.2 through `TerritoryInputs.balanceOfPower`; predatory factions look more hostile.
  Coalitions (balancers of one target bound by alliances or defensive pacts) with `CoalitionFormedEvent`, API
  `coalitions`/`strategyStance`, command `power coalitions`, panel rows, config `power.strategyEffects`. Save:
  `GovState.stance`, `tributeDay`, `WorldState.coalitions`, `coalitionsDay`, `effectsDay` (schema stays 2). All sizes
  are game balance in `threat_coefficients/` `effects`.
- Balance of Power 3b.1 (0.34.1-power3b.1), PR #56, merged dd8a96c (2026-12-06 22:55 UTC): the Balance of Power
  dawn run is spread over the three ticks after the dawn tick (power design section 5), and the in-game tests' time
  limits are multiplied by a measured runner-speed factor of 1 to 3 (`gametest/RunnerSpeed`;
  `docs/claude/ci-and-testing.md` "Time limits and runner speed").
- Balance of Power Phase 3c (0.35.0-power3c), PR #57, merged d4b0eaa (2026-12-07 about 00:05 UTC, CI green), design section 14, D-P32..D-P39, R-P20..R-P22 (R-P15
  resolved for treaties), Historical Basis section 17: two treaties of submission in `diplomacy/Subordination`. The
  tribute treaty (the weaker side by BoP pays the stronger 5% of its funds, at most 20, every 30 days, 120 days; AI
  factions put it forward only when the weaker side bandwagons) and the vassal treaty (permanent, includes an
  alliance; 10%, at most 40; only from the war goal `vassalization` or an ultimatum; an AI vassal at 0.9 of its
  lord's BoP revolts unless it keeps its word; at most 4 vassals; no chains). War goals `vassalization` and
  `release_vassal` available; no war between lord and vassal; an AI never vassalizes a player's faction; the
  Hegemon's ultimatum now demands vassalage. A player lord receives tribute by caravan with ransoms. Vassals count in
  the diplomacy pillar. Save `Treaty.lord`, `paidDay`, `GovState.tributeDue` (schema stays 2); config `power.vassals`.
  Tests: `SubordinationTest` (7), 476 unit tests; GameTest `PowerStrategyGameTests` (batch `colonynations_power`)
  runs the spec's two strategy tests on the real server. All sizes are game balance.
- Open: PR #58, Balance of Power Phase 4, the 200-day soak plus D-P40 (version 0.36.0-power4), power design section
  15, R-P23..R-P25. `FactionSoakTest#twoHundredDaysBalanceOfPowerWithAHeadStart` runs spec 04's pipeline in the soak
  (3 seeds x 200 days x 10 AI factions, one given 2,000 emeralds and 60 more people on day 0, soak choices). Found: a
  leader that is distant and peaceful draws no coalition (threat follows proximity and intent as well as power); a
  threatening neighbour draws Balance from many but only 2 short coalitions in one seed; no faction bandwagoned, so no
  tribute or vassal treaty arose from the AI alone; with the pipeline wars fell (2 declared against 4) and treaties
  rose (115 against 109); worst Balance of Power day after day 1 14.69 ms. No tuning change in that first run. Scott
  answered its question (should a runaway leader draw balancing regardless of distance and intent?) on 2026-12-07
  00:29:50Z: "Add a runaway-leader rule" (D-P40). PR #58 now also adds it (power design 12.6: a faction an AI observer
  estimates at 1.5 times the next strongest it knows, full from 2.5 times, draws Balance even when distant and
  peaceful, a player's faction included) and the coalition-treaty relief (design 13.3: factions balancing the same
  third faction need one standing tier less for a defensive pact or alliance; a reading Scott may reverse). After
  (design 15.7): Balance toward the distant leader 0 -> 283 strategy-days, still no coalition against it (its lead
  fades before the pact ladder); coalition-days against the threatening sultanate 20 -> 77, up to 3 members.
  Historical Basis section 16 gains "Balancing a runaway leader (D-P40)" (B19, B20). PR #58 merged 2026-12-07 (479fa32,
  CI green); spec 04 is complete.
- Outposts (spec 05) Phase 0 (docs only, version unchanged): `mods-src/colonynations/docs/outposts/` (ground-truth at
  MineColonies 1.1.1420 / Structurize 1.0.840, design, roadmap 0-5b, risks R-O1..R-O24 and decisions D-O1..D-O28) and
  Historical Basis section 18 `basis-outposts` (O1-O32). D-O1 Scott (decision card 2026-12-07 01:19 UTC): outposts keep
  MineColonies' normal initial claim (9 x 9 chunks by default); the spec's 2 chunks are Colony Nations' own footprint
  (wall, influence); hub capped at Town Hall 3; no claim trimming. D-O2: a real colony with a FakePlayer owner, cap
  through `PLACE_HUTS` plus an undo safety net, no Mixin. Open for Scott (defaults kept): D-O8 (Builder's Hut counts
  toward the 3-hut cap), D-O23 (Shogunate one-castle rule). Merged as PR #59 (merge c4b405e).
- Outposts Phase 1a, PR #60 (0.37.0-outposts1a), merged 2026-12-07 ~02:25 UTC (merge 0993bcc); `main` was
  0.37.0-outposts1a until PR #61 merged. Pure record and rules (outposts design 2.2, 3.4, 14 to 17 have
  as-built notes; 3.2's worked example corrected to 24.5 and 39.5). `OutpostRecord` in `WorldState.outposts` (version
  1, schema stays 2), `Settlement.kind`, pure `outpost/Outposts` (founding requirements with a named failure each,
  parent by cost distance, cost 40 + 1.0 x d + 20 x k, counting rule, allowed buildings and level caps), data
  `outpost_rules/` and `outpost_buildings/`, `BuildPlanner` capped at 3 counted huts, growth stopped at 8 people,
  `nextCapital` takes an outpost only when no full settlement remains, `Materializer` skips outposts until 1b. Only AI
  factions found, from a simulated parent, through `/colonynations outpost found` (D-O30); no upkeep until Phase 3.
  API `outposts`, `outpost`, `isOutpost`, `OutpostFoundedEvent`; config section `outposts`. `OutpostsTest` (14); pure
  suite 493 tests, one soak timing failure in the full run that passed alone. New D-O29 to D-O32 (D-O29 open for
  Scott, default kept: outposts keep their caps while the module is off), R-O25, R-O26.
- Merged: PR #61, Outposts Phase 1b part 1 (0.39.0-outposts1b, merge 77e67d2, CI green; 0.38.0 is reserved for the Emerald
  Economy thread's first code PR). AI outposts become real colonies: the `Materializer` tries only centres within 48
  blocks per axis of the founded site and needs the whole claim square free instead of the 500-block check (D-O35).
  New `core/OutpostColonies` (MineColonies public API only, no Mixin) counts huts on every building event, at server
  start and once a minute; at 3 counted huts it switches `PLACE_HUTS` off for every rank that has it and remembers
  them, below 3 it gives them back plus Officer (D-O34). One tick after a hut enters, a hut over the cap or off the
  allowed list is taken down and a fresh hut item goes to the nearest member within 64 blocks, or drops at the hut.
  "Move in" is off; free citizens above 8 are removed, newest first, and a simulated parent gets +1 (D-O36); staff
  live without a bed (D-O33). The "n of 3" status line goes to members. Config `outposts.capEnforcement` and
  `outposts.undoExtraHuts` (both true); uninstall: set `capEnforcement = false`, load the world once, then remove the
  addon (R-O28). `HutCapTest` (8); pure suite 501 tests, 501 passed. GameTest `OutpostGameTests#aFourthHutIsRefused`
  (passed in CI). The build tool's own refusal is not exercised (R-O27); in-game check for
  Scott: as an Officer of a full outpost, try a 4th hut with the build tool and expect MineColonies' "no permission"
  message with the item kept. New question for Scott: D-O33 (one residence per outpost, counting toward the cap).
- Merged: PR #62, Outposts Phase 1b part 2 (0.40.0-outposts1b2, merge 9d88cee, CI green, 20 of 20 GameTests). The
  player charter: a Government bookmark page "Outposts (n of N)" with "Found outpost here", for the faction's
  Sovereign or a Lord. The hub spot is 2 to 4 blocks in front of the player (D-O37); the parent must be real (D-O40).
  The record comes first, then `createColony`, then the emerald items (cost rounded up, D-O39) and one Town Hall hut
  item; the Town Hall is placed at level 0 with its blueprint path (path (a) of design 3.5, R-O13). 3 settlers move
  from the parent colony with the citizen-move fallback (D-O38). Work orders above a level cap are removed every 200
  ticks (R-O11 resolved; R-O29). One person from the parent per empty job (design 6 step 3) is deferred to Phase 3.
  `OutpostCharterTest` (5), 5 of 5; GameTest `OutpostCharterGameTests#aPlayerFoundsAnOutpost` passed.
- Merged: PR #67, Outposts Phase 2a (0.43.0-outposts2a, merge 5b2dbc1, 2026-12-07, CI green, 24 of 24 GameTests after
  the D-O47 fix). Wall planning only, no block placed: pure
  `outpost/wall/` (`WallPlanner`, `WallSite`, `WallPlan`), the plan saved in `OutpostRecord.wall`, server
  `core/OutpostWalls` (real terrain when the footprint is loaded, else territory estimates), gates aimed from the hub,
  tower slots, command `/colonynations outpost wall <id> [replan]`. `wall_styles/` moved to Phase 2b (D-O46).
  `WallPlannerTest` (20, design 7.5 exactly), `WallSiteTest` (7); pure suite 541 of 541. D-O41 to D-O46, R-O30 to R-O33.
  GameTest `OutpostWallGameTests`: plan ok, 38 loop cells, cost 51.4, 2 changes; gate at z 40008..40012 facing west.
- Merged: PR #71, Outposts Phase 2b part 1 (0.48.0-outposts2b1, merge 44bd3c7, 2026-12-07, CI green, 32 of 32 GameTests;
  the events soak timing check failed once on a slow runner and passed on its one re-run; renumbered from 0.46.0,
  0.44.0 to 0.47.0 went to Religion 2a and Capitals 1). Wall content and pure build rules, no block placed yet: the jar structure pack "Colony Nations
  Walls" (62 generated segment blueprints, 4 styles), `wall_styles/` data, `outpost_rules` wall fees and defense, pure
  `outpost/wall/WallBuild` (levels, build order, cost, rating, simulated day), two new lines in `outpost wall <id>`.
  `WallBuildTest` 7 of 7; pure suite 563 of 563. D-O48 to D-O53, R-O34 to R-O36.
- Merged: PR #75, Outposts Phase 2b part 2 (0.55.0-outposts2b2, merge d117b50, CI green, 34 of 34 GameTests; renumbered from 0.51.0: Religion PR 76 holds 0.52.0, Capitals and Religion reserved 0.53.0 and 0.54.0).
  Simulated AI wall building: pure `outpost/WallDay` (AI raising rule, daily build from the outpost's stock then the
  parent's, rating) run by `WorldSim` once per simulated day; the rating now enters `Settlement.defense`.
  `WallDayTest` 6 of 6; pure suite all pass. D-O54 to D-O56, R-O37, R-O38.
- Merged: PR #79, Outposts Phase 2b part 3a (0.56.0-outposts2b3, merge bfd3001, 2026-12-07, CI green, 36 of 36 GameTests;
  branch restarted from `main` after PR #75). The first CI run failed at 9 of 14 blocks on a pasted palisade gate; fix
  commit b4154e7 counts a blueprint dirt block over any `#minecraft:dirt` block as standing, as Structurize does.
  Construction in the world: a player's outpost raises its wall from the Government page ("Raise wall", fee in emerald
  items, Sovereign or Lord; "Resume" with no new fee), and its own builder builds it through one decoration work order at
  a time (`core/OutpostWallWorks`; a vanished order counts as built at 90% of the blueprint's blocks, else raising stops).
  Simulated pieces of a real outpost are pasted with Structurize; a simulated wall is planned again on real ground at
  materialization and keeps its level ("estimate_kept" if no real plan holds it). Real guards counted at dawn; a player
  outpost's rating enters `Settlement.defense` via `WarService.syncPlayerColonies`. `WallPlaceTest` 5, `WallRaiseTest` 2;
  pure suite passed with 0 failures (sandbox, rerun after the `KEPT` change); GameTests `OutpostWallBuildGameTests` (2).
  D-O57 to D-O60, R-O39 to R-O41; R-O37 resolved.
- Merged: PR #80, Outposts Phase 2b part 3b (0.59.0-outposts2b4, merge 8368bfa, 2026-12-07, CI green, 36 of 36 GameTests; 0.57.0 and 0.58.0 left free for Capitals PR
  #77 and Religion PR #78). Wall checks and repair (outposts design 7.9): pure `outpost/wall/WallRepair`; a check reads
  each standing piece's blueprint again with the 90% rule and marks damaged pieces (placed 0, built kept, so level and
  rating do not drop). A player's outpost: "Check wall" on the Government page (Sovereign or Lord, no fee), then builder
  "Wall repair" orders before any raise; an AI outpost checks at dawn and re-pastes up to 2 pieces a day for free. Pastes
  are now for AI outposts only. Admin lines `outpost wall <id> raise` (no fee) and `repair` (check now). 12 lang keys
  (4,072). `WallRepairTest` 4; pure suite 628 of 628 (sandbox 2026-12-07); the build GameTest gains survey and repair
  stages. In-game check list for Scott in outposts design 18.1. D-O61 to D-O63, R-O42, R-O43. With it Phase 2b is
  complete.
- Merged: PR #81, Outposts Phase 3a (0.64.0-outposts3a, merge d98a5c2, CI green, 41 of 41 GameTests). Supply and isolation (outposts design 8.4): pure
  `outpost/Supply` runs the daily supply rule at dawn for every outpost; an outpost is cut off by the faction network or
  by 3 or more enemy chunks on the road to its parent; `OutpostCutOffEvent` when the state flips; a player faction's
  members are told. Supply line on the Government page and in `outpost info`. `SupplyTest` 5 (design 8.3 exactly); pure
  suite 633 of 633 (sandbox 2026-12-07); GameTest `OutpostSupplyGameTests#theSupplyCutOffTriggersDecline`. Roadmap row 3
  split into 3a, 3b, 3c (D-O64). D-O64 to D-O68, R-O44, R-O45.
- Merged: PR #86, Outposts Phase 3b (0.67.0-outposts3b, merge 386e31e, CI green, 43 of 43 GameTests). Effects (outposts design 10.1, 10.2, 10.3, 10.5): an outpost is a fixed influence source (0.8 x
  drive strength); outposts within 16 chunks of another faction's chunks fill the outposts term of its threat (offense)
  and border proximity (pure `outpost/Pressure`); war reach is measured from the nearest outpost and an outpost within
  30 chunks of the defender makes engagements every 4 days instead of 5 (pure `outpost/Staging`); the Faction panel
  shows the outpost count. `EffectsTest` 6 (design 10.2 worked example); pure suite 664 of 664 (sandbox 2026-12-07); no
  new GameTest. D-O70 to D-O74, R-O46, R-O47.
- Merged: PR #88, Outposts Phase 3c part 1 (0.70.0-outposts3c1, merge ac7874c, CI green, 43 of 43 GameTests; 0.68.0 is
  Religion PR #85). The Faction panel shows an outpost as "outpost" with a walled-outpost glyph row, the
  schematic map draws a walled outpost marker (payload GameTest in `TerritoryGameTests`), and an outpost with an empty
  job gets one person a minute from its parent (outposts design 6 and 13). Phase 3c split in two (D-O75); D-O75 to
  D-O77, R-O48, R-O49.
- Merged: PR #91, Outposts Phase 3c part 2 (0.74.0-outposts3c2, merge 6316c5a, CI green, 43 of 43 GameTests; `main`
  before it was 0.73.0-economy1b, merge 3a8f15e of Economy PR #90). An outpost's Town Hall gets an "Outpost"
  bookmark below Government that opens the Outpost window (`ui/WindowOutpost`, page built on the server by
  `core/OutpostWindow`): buildings, garrison, wall rows and buttons, Re-plan, supply and influence reach. Which Town
  Halls show it comes from the new `OutpostColoniesPayload` (the player's own faction's real outposts only); the page
  reuses `NationsViewPayload` (outposts design 13 and 18.1). Lang keys 4,224 (19 new); pure suite 686 of 686.
  D-O78 to D-O81, R-O50, R-O51.
- Merged: PR #95, Outposts Phase 4 (parts 1 and 2; 0.79.0-outposts4, one version for all of Phase 4, merge b50dac1,
  CI green, 44 of 44 GameTests; the site search GameTest failed once at a worst tick of 3.086 ms against 2.272 ms,
  was fixed by slicing the search's context build (commit eb3f353, R-O57) and then ran at 1.611 ms; `main`
  0.75.0-capitals4d, merge 1fb3206 (Capitals PR #92), was merged into the branch as 37c4cb5).
  Part 1, AI site selection: pure `SiteScore` (outposts design 11.2, 11.3), `SiteSearch` (ring 12 to 30 chunks, 4-chunk
  grid, time-sliced) and `AiSites` (gate); server `core/OutpostSites` searches on each AI faction's council day within
  `outposts.siteSearchMicros` (200) microseconds per tick, never loading a chunk, and founds at the best of up to 3
  sites with score >= 0.40. A simulated outpost's first hut follows its purpose and resource. Config
  `outposts.aiFounding`; command `/colonynations outpost sites <faction> [found]`. Lang keys 4,345; `SiteSearchTest`
  (6); pure suite 742 of 742. AI charters moved to 5a. D-O82 to D-O87, R-O52 to R-O54. Part 2 (commit c52c69e), the
  soak and the in-game test: `AiSites` gains `terrain` and `context` (moved from `core/OutpostSites`) and `attempt`
  (behaviour unchanged); homes need the materials (30 wood, 20 stone) and food of a founding (D-O88); the site search
  checks the clock after every point (worst slice 1.97 ms before, 1.08 ms after, 0.245 ms warm, against 200 us).
  `OutpostAiSoakTest` (3; 24 AI factions, 120 days): with equal means (D-O89) expansionist governments 24 outposts and
  1,854 outpost-days against secluded 19 and 1,333; with their own economies 18 and 693 against 17 and 1,054 (R-O55).
  GameTest `OutpostSiteGameTests#anAiFactionFindsAndFoundsAnOutpostSite`, passed in CI. Pure suite 746 of 746. D-O88,
  D-O89, R-O55 to R-O57; R-O53 updated (outposts design 11 and 18).
- Merged: Outposts Phase 5a part 1 (0.83.0-outposts5a, PR #103, merge b064bbf, CI green, 45 of 45 GameTests): outposts
  without a real colony, on faction records only (pure `outpost/Fates`; Phase 5a was split in two, D-O90, now three, D-O99). Between AI
  factions a won siege takes such an outpost instead of occupying it, the war goal `border_settlement` cedes the
  loser's outpost nearest the winner, and the loser gets the casus belli `claim`. An AI outpost whose garrison gives
  up surrenders to an enemy that owns chunks within 16 chunks, else it is abandoned; one unpaid for 30 days is
  abandoned (people and stocks go to the parent). An AI faction charters an outpost with a road link after 10 days
  when its funds are 2 x the cost of 100. Three API events; `OutpostFatesTest` (6); no GameTest (R-O59). D-O90 to
  D-O96, R-O58 to R-O60. Part 2 does real colonies and the GameTests for capture and abandonment; part 3 the player's
  charter and abandon buttons (D-O99).
- Merged: Outposts Phase 5a part 2 (0.87.0-outposts5a2, PR #105, merged 2026-12-07 as 5e01593, CI green, 49 of 49
  GameTests, run 47940814590 on head 3f589bc): outposts with a real colony change hands and are abandoned (outposts
  design 9.6). Phase 5a is now three parts (D-O99). A player's faction that holds an AI outpost's Town Hall area takes
  it; an AI that is ahead besieges a player's nearest outpost and takes it when it wins (`aiCapturesPlayerOutposts`; AI
  wars against players stay off by default). New `core/OutpostFates` hands the colony to the new faction's FakePlayer and gives the ranks
  again, or moves every citizen home and leaves a ruin (`abandonMode` RUINS, or REMOVE). With it the R-O61 fix (the
  site search founds on a tick of its own; in run 47940814590 the worst search tick was 0.215 ms and the founding tick
  1.095 ms). `OutpostFatesRealTest` (6), GameTests `OutpostFateGameTests` (2, both passed in CI). D-O97 to D-O100, R-O61
  to R-O65; R-O59 resolved.
- Merged: Outposts Phase 5a part 3 (0.89.0-outposts5a3, PR #108, merge 08b8952, CI green, 50 of 50 GameTests, run
  47945802553; 0.88.0 went to Economy PR #106, merge bf528e3): the player's charter and abandon buttons
  and the charter of a real outpost (outposts design 9.7). On the Government page's Outposts list and in the Outpost
  window ("Charter or abandon"), the Sovereign or a Lord sees "Charter" (100 emerald items from the inventory, after 10
  days held and while not cut off) or the reason it is not possible, and "Abandon", which asks first and needs
  "Confirm" within 30 seconds. A chartered real outpost gets back every `PLACE_HUTS` the cap took and "move in" on; its
  colony stays owned by the faction's FakePlayer (D-O101, flagged for Scott). `OutpostFatesRealTest` +3 (9), pure
  suite 803 of 803; GameTest `OutpostFateGameTests#charterLiftsTheOutpostCap` (new) and the abandonment GameTest now
  presses the buttons (both passed in CI). R-O66 to R-O68. To check in game (outposts design 18.1, items 11 and 12): press
  "Charter" on an outpost held 10 days while carrying 100 emeralds, then place a 4th hut there; press "Abandon", then
  "Confirm", on an outpost and see its people arrive home and its chests stay.
- Merged: Outposts Phase 5b part 1 (0.92.0-outposts5b1, after Economy PR #109, 0.90.0, merge 0be1207, and Capitals PR #110, 0.91.0, merge 7f988b0; built on branch `claude/project-thread-y3grm8`, restarted
  from main 08b8952, PR #111, merged 2026-12-08 as dc48b3a, CI green, 52 of 52 GameTests, run 47955661893 on head
  a0c5a18): government outpost forms, their game effects, `allowsOutposts` and the codex
  (outposts design 12.1). Phase 5b is now three parts (D-O102). One form per government in `outpost_forms/` (13
  files): nine documented forms, each citing `basis-outposts` labels with a fit (supported, partial, corrected or
  departure), and a generic game form, `available: false`, for the four governments with none; every form allows
  outposts (D-O22). Game effects (game balance, D-O103): the convent castle's guards count 1.5 times and its outposts
  may hold a temple; the tambo is sent 4 days of food; the sekisho (2.0) and the palanka (1.5) weigh the road link more
  in the AI's site score; the longphort and the port of call prefer sites by water, and the port of call may hold a
  market; the longphort stages a war from 45 chunks. A datapack form with `allowsOutposts: false` stops founding and
  capture. Codex rows (form, fit, sources, note, game effects) on the Government page's Outposts page and in the
  Outpost window (D-O104). `FormsTest` (9), pure suite 818 of 818 after merging main 13975fe and 821 of 821 after merging main 0be1207 (Economy PR #109) and 827 of 827 after merging main 7f988b0 (Capitals PR #110); no new GameTest. R-O69, R-O70. To check in game
  (outposts design 18.1, item 13): the codex rows; a temple in a Military Order outpost; a market in a Merchant
  Republic outpost.
- Merged: Outposts Phase 5b part 2 (0.96.0-outposts5b2, merge 48ae282, CI green; 0.93.0 went to Economy PR #112, merge 622bf5d, 0.94.0 to Capitals PR #113, merge 446b23b, and 0.95.0 to Economy PR #115, merge 8161478; branch `claude/project-thread-y3grm8`, restarted from main
  dc48b3a, commit d148d15, then a merge of main 446b23b; PR #114): government wall styles for sunreach and jadecourt (outposts design
  12.2). Five styles keyed by government, each citing its `basis-outposts` labels: polis (O25) a rubble enclosure,
  then a limestone-faced wall; sultanate (O26) a palanka, then a tall palanka; shogunate (O15, O17) a wooden
  barrier, then a granite wall; holy_lordship (O29) a wooden palisade, then a masonry wall with a palisade;
  sapa_empire (O6) a low cut-block wall, then a thick cut-block wall. The Pharaonic Throne keeps the generic style
  (O21 `UNVERIFIED`). Block stand-ins and materials are look choices and game balance (D-O107). The wall rows show
  "Wall style: <name>" and the style's own level names. A standing wall keeps the style it was built in, so a
  capture or a reform no longer rebuilds it (D-O105). The optional compact hub style is not built (D-O106).
  `WallStylesTest` (6); the blueprint GameTest now loads 135 blueprints. R-O71, R-O72. To check in game (outposts
  design 18.1, item 14): an outpost of each of the five governments raised to level 3; the shapes, gates, towers and
  wall rows.
- Versioning (agreed with the Capitals and Religion threads, 2026-12-07): no thread reserves version numbers any more;
  each PR takes the next free minor on `main` when it merges `main` before its final CI.
- Open: Outposts Phase 5b part 3 (0.97.0-outposts5b3, provisional: the next free minor on `main` when it merges; PR
  #118): the 200-day soak `OutpostSoakTest` (outposts design 18.2: founded, captured, abandoned, chartered, threat,
  tick cost; R-O58 measured), the pure dawn steps `Fates.dawn` and `Supply.dawn`, D-O108 (no network migration out of
  or into outposts), D-O109 (a depopulated outpost is abandoned at dawn, reason "depopulated", instead of a silent ruin),
  R-O73, R-O74, and the spec 05 completion report (`mods-src/colonynations/docs/outposts/completion-report.md`). With it
  spec 05 is complete, pending Scott's in-game checks (design 18.1) and his answers to the questions there. Phase 0
  plans for 05 to 08 are in the cloud project's shared notes folder (`notes/factions-plans/`; not in the repo).
- Thread split (Scott, 2026-12-07 02:14, 02:16 and 02:37 UTC): spec 06 (Emerald Economy) runs in its own cloud thread
  "Build Emerald Economy faction module" (branch `claude/project-thread-o6p7lf`, package
  `com.aexm.colonynations.economy`); spec 07 (Religion) in "Build Religion faction module" (branch
  `claude/project-thread-f56kkx`, package `com.aexm.colonynations.religion`); spec 08 (Capital Settlements) in "Build
  Capital Settlements faction module". Historical Basis sections: 18 Outposts,
  19 Emerald Economy, 20 Religion, 21 Capitals. For code PRs whoever merges second rebases on `main` and takes the
  next free minor; each thread edits only its own rows in shared docs. Rules: `.claude/rules/factions.md`.
- Emerald Economy (spec 06) Phase 0 (docs only, version unchanged; this thread "Build Emerald Economy faction module"):
  `mods-src/colonynations/docs/economy/` (ground-truth: MineColonies has no currency, wage, market or upkeep code;
  vanilla 1.21.1 emerald ore in 10 biomes, y -16 to 480; Colony Nations' 32 money flows; design with the six formulas
  and worked examples; roadmap 0, 1a, 1b, 2a, 2b, 3, 4a, 4b, 5; risks R-E1..R-E15, readings D-E1..D-E14) and Historical
  Basis section 19 `basis-economy` (X1-X79). Spec defaults kept and flagged: D-E1 player emeralds physical (capital
  Warehouse stand-in until spec 08), D-E2 Trade Post coins at a fixed rate, D-E3 players sell to AI Market stalls at
  Friendly+. Sources corrected the spec's section 3 table (D-E8): Sultanate mixed, Pharaonic rations plus barter,
  Holy Lordship marketplaces without coin. Next: Phase 1a (ledger, logged `Treasury` facade, bankruptcy).
- Emerald Economy (spec 06) Phase 1a (0.41.0-economy1a, design 20.1): every emerald a faction or AI town gains or
  spends is a logged transfer (`economy/treasury/MoneyLedger`, categories, 30-day books per faction, capped log,
  `WorldState.economy`); `government/Treasury` is the logged facade (`income(state, n, amount, day, Category)` replaced
  the old two-argument `income`; `funds`/`spend` signatures kept, `pay` and `upkeep` added). Unpaid upkeep becomes
  arrears and bankruptcy (`GovState.bankrupt`, Stability target -5, `BankruptcyEvent`); Balance of Power income reads
  the books (D-P9 retired). Conservation (total = baseline + created - destroyed + pending purse refills) is asserted
  every day of the faction soaks. `/colonynations economy treasury|supply|log|give|take`, config section `economy`,
  API `treasury`, `moneySupply`, `transfer`. Next: Phase 1b (player treasury, dues, Treasury window).
- Emerald Economy (spec 06) Phase 1b (0.73.0-economy1b, design 20.2): a player's faction keeps no abstract emeralds.
  Money paid to it is delivered as emerald items (PAY caravan) to the capital; what it owes is a `Due` the player pays
  from the Government bookmark's Treasury page (inventory, then the capital Warehouse). Its emeralds are counted every
  100 ticks only where the chunks are loaded (`core/TreasuryStorage`, default `WarehouseTreasury`; spec 08's Treasury
  hut can replace it with `EconomyService.setTreasuryStorage`). `Treasury.wealth` (count for players) feeds the
  tribute shares; `Treasury.funds` unchanged. Currency is always the emerald while `economy.enabled`. Faction panel
  Economy tab and Trade Post coins moved to Phase 2a.
- Emerald Economy (spec 06) Phase 2a (0.78.0-economy2a, design 20.3): `exchange_modes/` for the 13 governments (each
  field cites Historical Basis section 19 or says UNVERIFIED; `tools/validate_data.py` economy_checks), the shared
  valuation table `valuations/` (D-E15: a resource unit = 16 of its reference item, so joint projects cost the same),
  `price_rules/`, `economy/barter` (fair barter within 10%, 2% for Jarldom's weighed emeralds), the 30-day reform
  transition of the coin share with a Stability cost, barter at the Town Hall market when both factions' modes barter,
  the Faction panel's sixth tab "Economy", plunder delivered to a player's faction. `no_internal_market` moves to 2b and
  `ration_economy` to 4b (D-E17). Next: Phase 2b (Market hut, prices).
- Emerald Economy (spec 06) Phase 2b part 1 (0.85.0-economy2b, design 20.4): `economy/market/PriceFormula` and
  `MarketDay` price every resource in every town each dawn (design 9.1; `controlled` rules for governments with price
  rules), keep a 30-day history in `EconomyRecord.priceHistory` and post `PriceSpikeEvent`; `trade/Prices` reads
  `Settlement.priceFactor`, and `Market.refresh` re-prices after a trade. Economy off = the old need/surplus formula.
  D-E18 (demand floor 0.1, open orders 0), D-E19 (2b in two parts, one PR), R-E20, R-E21.
- Emerald Economy (spec 06) Phase 2b part 2 (0.85.0-economy2b, design 20.5): Market hut `colonynations:blockhutmarket`
  (building `cn_market`, max level 3, job `merchant`, package `markethut/`, registered like the temple), stalls 2/4/6
  racks, three jar packs "Colony Nations Markets: Valeborn/Northfolk/Sunreach" from `tools/blueprints/gen_markets.py`
  (CI `--check`), the Markets page on the Government bookmark (prices against last week, spikes), closed rule
  `MarketHut.closedReason` (economy off, Sapa `no_internal_market`, modes without an internal market). D-E20..D-E22,
  R-E22, R-E23. GameTests `MarketGameTests`, TradeGameTests stage 6c. Next: Phase 3, citizen trade.
- Emerald Economy (spec 06) Phase 3a (0.85.0-economy2b, same PR, design 20.6): purchasing power of a simulated town's
  household and its morale term (`economy/citizen/Purchasing`, set by `MarketDay`, read by `WorldSim`), D-E23, R-E24.
  Next: Phase 3b, citizen trade in real colonies.
- Emerald Economy (spec 06) Phase 3b (0.88.0-economy3b, PR #106 merged, design 20.7): citizen trade in real colonies with an
  open Market (`core/CitizenTradeService`, pure `economy/citizen/CitizenTrade`): daily wages from the settlement payroll
  (player fills it with "Pay 10" on the Markets page), batches of 8 adults (L a minute for a level L Market) buying from
  the Market's racks, family sharing, happiness modifier `colonynations_economy`, `TradeCompletedEvent`,
  `/colonynations economy citizens`. D-E24..26, R-E25..27; R-E25 (unpaid or jobless citizens priced out once a Market
  exists) is an in-game check for Scott. Merged bf528e32.
- Emerald Economy (spec 06) Phase 4a part 1 (0.90.0-economy4a1, PR #109 merged 0be1207d, design 20.8): AI factions' coin taxes
  (town purse to treasury, 0.10 x tax policy x coin share x output value), coin wages (treasury to town, 0.05 x
  population x coin share, unpaid = arrears, Mining Free Town loses Stability 2) and the simulated Mint (an AI capital
  of a minting government strikes min(0.25 x spare ore units, 2) a day), pure `economy/tax/Taxes` at each dawn after
  the prices. The legacy purse refill stays on, so money supply grows about 1.6x faster in the soak (R-E28; 4b replaces
  the refill). D-E27, R-E28, R-E29. Next: 4a part 2 (player colony taxes, player Coin Mint, the capital Treasury's
  `tax` and `mintCap`), part 3 (selling to AI markets at Friendly or better).
- Emerald Economy (spec 06) Phase 4a part 2 (0.93.0-economy4b2, PR #112, design 20.9): player colonies pay a tax on
  yesterday's citizen wages (rate from the tax policy, the coin share and the capital Treasury's `tax`; skipped when War
  'N Taxes is installed), the Coin Mint button on the Treasury page strikes raw iron and copper from the inventory into
  emeralds (a share of the ore's value, delivered at dawn), and the Treasury and Mint core building's `mintCap` raises
  every mint cap (doubled with the `mint` institution). D-E28, D-E29, R-E30 (the Coin Mint pays less than a market, an
  in-game check), R-E31. Next: part 3 (selling to AI markets at Friendly or better, the Exchange).
- Emerald Economy (spec 06) Phase 4a part 3 (same PR #112, design 20.10): with the economy on a player sells to an AI
  town in person only at Friendly or better (buying unchanged), towns of governments without foreign citizen trade
  (Sapa Empire, Shogunate) refuse in-person trade, and the capital Exchange's `trade` raises what the player is paid
  (the town's purse pays it) while its `priceDrift` damps the player's own towns' price swings. D-E30, R-E32 (is
  Friendly the right bar for selling in person: in-game check).
- Emerald Economy (spec 06) Phase 4b part 1 (same PR #112, design 20.11): emerald country = biome tag
  `colonynations:emerald_biomes` + biomes whose features place emerald ore + config `economy.geography.extraBiomes`,
  logged at start; each AI town's richness is the share of its 9 x 9 chunk square in emerald country, read from the
  biome source at y 256 (no chunk loaded); AI towns mine 0.10 x richness x miner levels into their purse at dawn.
  D-E31..33, R-E33, R-E34 (the start log line lists the pack's emerald biomes: in-game check).
- Emerald Economy (spec 06) Phase 4b part 2 (same PR #112, design 20.12): the AI town purse refill is off by default
  (`economy.money.legacyPurseIncome` false; the 200-day soak with 3 seeds had no bankrupt faction and a money supply
  3.5 to 4.7 times lower than with the refill), attrition 0.002 a day of town purses and household money
  (`economy.money.attrition`), and the Sultanate's jizya and the Polis metics' tax are paid from town purses (economy
  off: the old treasury credit). D-E34, D-E35, R-E35 (an AI town players keep selling to can run out of money: in-game
  check), R-E36. Next: 4b part 3 (Mineral Wealth, contested emerald ground, emerald-poor factions), then storehouses,
  adequacy, kind and labour taxes.
- Emerald Economy (spec 06) Phase 4b parts 3 and 4 (0.95.0-economy4b4, PR #115, after Capitals PR #113 0.94.0, design 20.13 and 20.14): an AI
  faction near emerald country it does not hold weighs its Mineral Wealth goal more, a war to take a rival's emerald
  country scores +2 when the attacker holds none, a faction whose income stays below its upkeep for 30 days trades,
  raids and asks for tribute more, and an emerald border raises border pressure (the "Shared border" opinion moves
  faster). D-E36..D-E39, R-E37, R-E39 (in-game checks: the "emerald country" line of `/colonynations territory
  adjacency`). Next: kind and labour taxes, storehouses and adequacy, then the Phase 5 soak.
- Emerald Economy (spec 06) Phase 4b part 5 (0.98.0-economy4b5, design 20.15): AI factions with kind or labour taxes move a share of
  their towns' output (kind 0.10 x pi x (1 - coin share), labour 0.20 x pi) to the capital's storehouse each dawn
  (outposts not levied while the Outposts module is on); the Sapa Empire and the Pharaonic Throne issue every town's
  food, goods and luxury shortfall from it and set its economy morale from adequacy (A0 0.8); `ration_economy` is a
  mechanic. Config `economy.storehouse`. D-E40, D-E41, R-E40..R-E42. Next: the Phase 5 soak and completion report;
  later the Storehouse page and real colonies' storehouse (R-E40).
- Emerald Economy (spec 06) Phase 5 (0.99.0-economy5, design 20.16): the price level (`economy/market/PriceLevel`,
  design 4.4) and the 200-day economy soak (`FactionSoakTest#twoHundredDaysEconomySoak`: 10 AI factions, 3 seeds,
  territory and power on). Passes: conservation, P within 0.5 to 2.0, supply growth at most sink growth (D-E42 reading),
  worst economy dawn under 2 ms. Findings, no tuning: P sinks to about 0.52 (most goods at the price floor, R-E43); the
  supply still grows about 2 a day because treasuries have no attrition (R-E44). SPEC 06 COMPLETE in code and docs:
  `mods-src/colonynations/docs/economy/completion-report.md`. Left: Scott's in-game checks and open R-E questions;
  later the Storehouse page and real colonies' storehouse (R-E40), Trade Post coins at a fixed rate (not built, D-E2).
- Religion (spec 07) Phase 0 (docs only, version unchanged; cloud thread "Build Religion faction module", branch
  `claude/project-thread-f56kkx`): `mods-src/colonynations/docs/religion/` (ground-truth: MineColonies has no religious
  hut or job, no API for a new citizen activity, jar style packs cannot add to other packs; design with conversion,
  devotion, Stability, custom, friction formulas and worked examples; roadmap 0, 1, 2a, 2b, 3, 4, 5a, 5b; risks
  R-R1..R-R21, decisions D-R1..D-R22) and Historical Basis section 20 in its own file `docs/religion/historical-basis.md`
  (nine traditions, F1-F246; stub `basis-religion` in the government file). Sources corrected the spec: Clan Chiefdom is
  Latin Christianity (Gaelic Irish church), Jarldom's period spans the conversion (c. 995-1000), Inca is an ethnic core
  with an imposed state cult, Shogunate sent no missionaries, Ottoman Islam had no missionary office (dervishes as a
  reading), Mining Free Town had two confessions (Catholic, Utraquist). D-R1 decided by Scott 2026-12-07 03:41 UTC:
  "Add one Mixin for services" (one Mixin into MineColonies' citizen AI so citizens walk to the temple at service and
  festival times; built in Phase 2b; the only Mixin besides D-T1's two).
- Religion Phase 1 (0.42.0-religion1; religion design section 12): data `traditions/` (nine) from
  `tools/textgen/religion.py`, schema `tradition.schema.json`, `data/TraditionDef` in `Content.traditions`, validator
  `religion_checks` (anchors and F ids of section 20, one state religion per government, missionary/apostle only for
  universalizing or mixed traditions, scripture heuristic). Pure `religion/` (`Religion` settings, policies' k and
  defaults, `minority` hook; `Devotion`; `Composition`; `ReligionDay`; `ReligionRecord` in `WorldState.religion`,
  version 1, schema stays 2). `core/ReligionService` runs at dawn between governments and power; real colonies' citizens
  by UUID (children take a parent's tradition by name via `ICitizenData#getParents()`; captives keep their home
  religion, not counted). Stability term clamp(25 (share - 0.8), -10, 5), a loss times k, in `GovState.religion`, added
  by `GovStats.target`. Sultanate: `protectedPeople` reads the counted non-Muslims (group `other`, start =
  `protectedShare`, D-R24); Mining Free Town starts 30% Utraquist. Config `religion` (`enabled`, `genericLabels`,
  `stabilityEnabled`, `devotionRate`, `startUtraquistShare`, `playerDefault`); API `stateReligion`,
  `religiousComposition`, `factionReligiousComposition`, `devotion`, `citizenFaith`; `StateReligionChangedEvent`; panel
  row "State religion"; `/colonynations religion faction|town|citizens|now|set`. Tests `TraditionsContentTest` (4),
  `ReligionTest` (10), pure suite 520/520; GameTests `ReligionGameTests` (batch `colonynations_religion`, X 280000).
  New D-R23..D-R25, R-R22, R-R23; R-R21 resolved. Merged as PR #66 (merge 6005b85, CI green, 23/23 GameTests).
- Religion Phase 2a part 1 (0.44.0-religion2a; religion design section 13): package `clergy/` (`ClergyBuildings`:
  block `colonynations:blockhuttemple`, own block-entity type and building `colonynations:cn_temple`, job
  `colonynations:clergy`; `ClergyModules.CLERGY_WORK` worker module built lazily inside the building entry so runtime ids
  match; `BuildingTemple` max level 5; `JobClergy` teacher model, noble for Military Order colonies via `ClergyLook`;
  `EntityAIClergy` walks to the temple and keeps it once a minute). Pure `religion/Temples` (workers 1,1,2,2,3; form ->
  theme packs; `blueprint(form, culture, level)` -> pack + path). `ReligionDay.Temple(level, clergy)`: real temples from
  `ReligionService.temples` (`IBuilding#getAllAssignedCitizen()`), simulated from building records `cn_temple`; they
  serve the state religion only (D-R26). Blueprints: `tools/blueprints/gen_temples.py` -> five packs
  `blueprints/colonynations/temples_<theme>/`, 55 blueprints `religion/<form>/cn_temple1..5`, CI step `--check`.
  Tests `TemplesTest` (4); GameTests: temple placed in a real colony hires clergy; all 55 blueprints load with the hut.
  New D-R26..D-R28, R-R24 (blueprints not seen in game yet), R-R25. Spec 08 will reuse the clergy job: its Great Temple
  extends `BuildingTemple`.
- Religion Phase 2a part 2 (same build 0.44.0-religion2a, same PR #69; design section 14): `building_profiles/cn_temple.json`
  (from `tools/textgen/religion.py`; prestige 1/level, 6 build points, village+, one per town, D-R30); `BuildPlanner`
  skips it unless `Temples.plannable` (Religion on, government has a state religion); outposts never (not on any list).
  `Materializer.templeBlueprint` (also used by `Construction` for new temples) loads the pack + path from
  `Temples.formFor` + `Temples.blueprint`; upgrades reuse the building's own pack/path. Titles: `Temples.clergyTitle`
  (design 4.2 rules) on the faction panel row "Clergy: ..." and in `/colonynations religion town` ("Name (Title)" per
  real temple, `ReligionService.templeViews`); MineColonies' windows keep "Clergy" (D-R29). `gen_temples.py --check`
  only scans `temples_*` folders (Outposts 2b adds `blueprints/colonynations/walls/` with its own `gen_walls.py`).
  Tests `TemplesTest` +2, `TemplePlanningTest` (4); GameTest `anAiTownBuildsAndStaffsItsTemple` (X 283000, Z 50000).
  New D-R29, D-R30, R-R26. Merged as PR #69 (merge dbe21c1, CI green, 26/26 GameTests).
- Religion Phase 2b part 1 (0.49.0-religion2b1; religion design section 15): data `customs/` (25, from
  `tools/textgen/religion.py`, schema `custom.schema.json`, `data/CustomDef`, `Content.customs`; validator: tradition,
  Rule 9, one schedule kind, basis in the tradition's subsection, lang, `pause` when `hours` > 0). Pure
  `religion/Customs`: calendar on `religion.yearDays` (120; `every` days unscaled, `times` a year spread evenly,
  `days` scaled, sourced `offset`: Lent ends as the first holy day begins, Inca fasts before the festivals), m = 0.5 + D/100,
  standing Stability/Legitimacy, `work_lost`, `festival_happiness`, paid shares, `town(...)` with `Overlap` (festival_calendar
  policy, almonry, church estates: larger applies; pious `festivalMorale`), `townMods` for `WorldSim.catchUp` (morale,
  production, consumption). `ReligionDay`: AI factions only (D-R32): money first (`treasury` -> `Treasury.spend`,
  `treasury_per_50` and `income_share` -> `Treasury.pay` to town purses, `Category.RELIGION` added after OTHER as agreed
  with the Economy thread; `State.paid`, D-R33), then `B_customs` per town, then `GovState.religion` "stability" (share
  term + customs) and "legitimacy". `ReligionRecord.State` + `devotion`, `customs`, `today`, `paid` (repaired on load).
  Config `religion.customs`, `religion.yearDays`; `religion faction` prints the day's customs. Tests `CustomsTest` (9,
  conservation checked); Phase 1/2a tests run with customs off; GameTest `theDailyRunCountsARealColony` expects the
  customs' Stability and `B_customs`. New D-R31..D-R33, R-R27..R-R29.
- Religion Phase 2b part 2 (0.52.0-religion2b2, PR #76 merged b06c3cd, CI green, 34/34 GameTests; religion design section 16): the D-R1 Mixin
  `mixin/citizen/CitizenAIServiceMixin` (config `colonynations.citizen.mixins.json`, not required; marker
  `ServiceKeeper.Hooked` tells whether it applied) adds `clergy/EntityAIService` (states `GO_TO_SERVICE`, `AT_SERVICE`;
  nearest temple level 1+, else Town Hall) and replaces MineColonies' WORK or IDLE choice when `core/ServiceKeeper.decide`
  says so. Pure `religion/Services`: window from tick 1000 for the custom's hours, share min(1, pause x m) x paid,
  eligibility (adult adherent, not captive, guard, builder, courier or clergy, interruptible job), stable draw per
  citizen and day, factor clamp(1 + 4 h + 0.25 relief when below happiness 4 until 5, 0, 2) as modifier
  `colonynations_religion` weight 2, re-applied every minute. Player factions keep customs (D-R32 ended); purse
  customs unpaid for them (D-R35). `temple_exemption` = levy x (1 - clergy/population) in `Institutions.power` (audit 62
  mechanic, 8 waits). Without the Mixin no service benefit (D-R36). `religion town` shows the service and attendance.
  Tests `ServicesTest` (6), pure suite 603/603; GameTest `ServiceGameTests` (batch `colonynations_service`, X 286000
  Z 50000). New D-R34..D-R36, R-R30, R-R31; R-R32 (a 10-hour festival kept the toolsandplanting farmer at the service all
  day; that test pins its village to no services through `ServiceKeeper.testToday`).
- Religion Phase 3 (0.61.0-religion3; religion design section 17): pure `religion/Spread`: p = min(1, base 0.01 x K x
  (1 - d/100) x C x H x P), K = x_b u_b + border pull max over foreign factions of 0.5 u_b sigma e^(-dist/300) (within 600
  blocks or a shared Territory border), policy P table, one draw over all targets; `simulated` (stochastic rounding per
  pair, converts join at 30), `migrated` (hook in `faction/Network.migrate`, weighted draw). `ReligionDay.convertReal`:
  free adults with a faith older than today roll `Religion.unit(uuid|convert|day)`; share weighs town 1, spouse 3
  (`getPartner`), coworkers 1 (same `getWorkBuilding` position). `ReligionRecord.Town.converts`; config
  `religion.conversion`, `conversionBase`, `conversionBorderRadius`, `conversionBorderDecay`; converts line in
  `religion town`. Tests `ConversionTest` (8; spread 1.07 to 2.01 ms a day for 60 factions over three sandbox runs, budget 2 ms); GameTest `ConversionGameTests`
  (batch `colonynations_conversion`, X 289000 Z 50000). D-R37, R-R33..R-R36. Next: Phase 4 (missions, congregations,
  policies, conquest).
- Religion Phase 4a (0.63.0-religion4a; religion design section 18): pure `religion/Missions`: rows by government from
  `traditions/` (ethnic never; apostles universalizing only), temple slots (missionaries 0,1,1,2,2; apostles 0,0,0,1,2),
  refusals `colonynations.religion.mission.fail.<id>` (off, ended, no_religion, no_row, no_slot, unknown_target, own_town,
  scope, at_war, hostile, banned, nothing_to_do, influence, share, exists, host_religion, funds), mission 5 Influence 30
  days K_m = 1 - 0.5^n, congregation 20 Influence + 10 emeralds (`Treasury.spend`, RELIGION) K_g 0.5, channels added to the
  pull (`ReligionDay.withChannels`), missionaries out lower their temple's coverage (`lessAway`), AI review once a day
  (`ReligionRecord.missionsDay`) when `Goals.action(send_missionaries)` x free slots > 1 within `missionRadius`.
  `ReligionRecord.missions`, `congregations`, `nextId`, `missionsDay`. `Spread.Veto` -> `ConversionEvent` (per real
  citizen, per simulated town and day); `CongregationFoundedEvent`; news to the host player's members. Config
  `religion.missions`, `missionDays`, `missionInfluence`, `congregations`, `congregationInfluence`, `congregationEmeralds`,
  `missionReviewDays`, `missionRadius`; commands `religion missions|mission|congregation`. `ReligionService.applySettings`
  now takes the `NationsService`. Tests `MissionsTest` (10; missions step 0.19 to 0.26 ms a day for 60 factions);
  GameTests `MissionGameTests` (batch `colonynations_mission`, X 292000). D-R38, R-R37..R-R40.
- Religion Phase 4b (0.68.0-religion4b; religion design section 19): pure `religion/Conquests`: taken settlements in
  `ReligionRecord.conquests` (occupation seen daily from running wars, cession through `Cession.LISTENERS`, first day of
  the same holder kept, dropped when no longer held), the holder (occupier, else the faction) decides the religion and
  policy of conversions (`ReligionDay.Conversion` carries them), `conquest_conversion` P_to 4.0 for `conquestDays` (100)
  then 2.0, `incorporation` 1.5 while held, risings 0.002 x minority a day for 100 days (holder Stability -5 =
  `Reforms.RISING_SHOCK`, history `FactionEvent.INSTITUTION` a=`conquest_conversion`) stopping below 20% minority,
  `communal_autonomy` (protected community >= 10% under the minority tax: devotion target as if half served; via
  `ReligionDay.Service.autonomy`). Pure `religion/ReligionPolicies`: allowed per government (only Monarchy and
  Ecclesiastical Principality can choose), 25 Influence, `Policies.approval(content, n, "religion_policy")`, rejection
  refunds half + 10-day `State.policyCooldown`, history `FactionEvent.POLICY` a=`religion.<id>`; a reform resets a
  policy the new government may not hold. `Missions.common`: a town the sender occupies counts as its own (dervishes in
  occupied towns, R-R40 closed). Institutions `conquest_conversion` and `communal_autonomy` now `mechanic`
  (`government.py`, institution-audit, `GovernmentService` shows their effect via `Conquests.INSTITUTIONS`). Config
  `religion.conquest`, `conquestDays`, `policyChangeInfluence`; commands `religion conquests`, `religion policy <faction>
  [<policy>]`. `ConquestTest` (10; worked example 3 corrected to 17 Norse x 0.0036). D-R39, R-R41..R-R43. Next: Phase 5a
  (relations, friction, holy war, incidents, Jarldom conversion event, player state-religion reform, pilgrimages: message
  Capitals first).
- Religion Phase 5a part 1 (0.72.0-religion5a; religion design section 20): pure `religion/FaithRelations`, run in
  `ReligionDay` after conversion: FIXED opinion modifiers `colonynations.modifier.shared_faith` (toward +10 by 0.5 a day
  for one state religion) and `religious_friction` (toward -8 f plus each pious leader's `otherFaithOpinion` -5, only for
  pairs in contact: Territory border or a mission/congregation between them), f = F_type (1.0 / 0.4 / 0) x (1 + 0.5 x
  mission) kept in `ReligionRecord.friction` for `ThreatDay.facts` (intent.religion 0.10 in `power.py`); treaty value +5
  in `Diplomacy.evaluate` and `AiDiplomacy.value`; Goals' `other_religion` case; religious bloc min(3, sum BoP_j / 100)
  over co-religionists at opinion >= 25, registered by `ReligionService` through `PowerService.register` as
  `diplomacy.latent.ext_religious_bloc`; incidents (`mission_refused` at most once a pair in 60 days, `congregation_closed`
  by a registration ban, `festival_dispute` 0.01 a festival day on a border): DECAY -10 for 60 days, at most 3,
  `ReligionRecord.incidents` kept 120 days, `ReligiousIncidentEvent`, ledger news. Config `religion.relations`; command
  `religion relations [<faction>]`. `FrictionTest` (14; 60 factions all bordering 0.66-0.79 ms a day); `ThreatTest`
  expects 0.10. D-R40, R-R44..R-R46. Next: Phase 5a part 2 (`holy_war` in `war.py`, Jarldom conversion event, player
  state-religion reform, pilgrimages: message Capitals first, Colony Relations IMC, BoP soak).
- Religion Phase 5a part 2 (0.72.0-religion5a; religion design section 21): pure `religion/HolyWars` grants the casus
  belli `holy_war` (tools/textgen/war.py, 30 days, no source) from the tradition data's `holyWar` rows (each with its
  basis; validator checks them) when the target has another state religion, a relation, and an incident in 120 days
  (either way) or 30% co-religionists in one of its settlements; the Sultanate's row needs the Spiritual seat (AI: a
  councillor named; player: `GovernmentService.playerContext(n).staffed()`). Renewed daily, removed when the grounds
  lapse or `religion.holyWar` / Religion is off; news to the holder's and target's players. Pure
  `religion/StateReligions`: the player's reform (`religion reform <faction> <tradition>`, 60 Influence, reform approval,
  half back and 30-day cooldown on rejection, 20-day transition adding -20 to `GovState.religion` stability, then
  Legitimacy -10, policy reset, `chosen`) and the AI Jarldom's conversion (review day, 0.02, x2 with a Latin mission or
  congregation in its towns). New `ReligionRecord.State` fields reformTo/reformStart/reformEnd/reformCooldown; faction
  history type `religion`. `HolyWarTest` (15). D-R41, R-R45 closed, R-R47..R-R49. Next: Phase 5a part 3 (pilgrimages via
  `Pilgrimages.registerDestinations`, agreed with Capitals; Colony Relations IMC), then 5b.
- Religion Phase 5a part 3 (0.72.0-religion5a; religion design section 22): pure `religion/Pilgrimages` (registry
  `registerDestinations(id, Provider)`, `Destination(settlementId, factionId, weight)`; Religion's capital-temple centres at
  temple level 3, weight 1; Capitals registers `great_temple` weight 2 in its Phase 5). Four customs of kind `pilgrimage`
  (Latin pilgrimage, Ise, Eleusis, Hajj; devotion +3/+3/+4/+5, Hajj Legitimacy +1 and treasury -5, 2% of adherents away
  for the working day) are listed by `Customs.kept` only while their tradition has a centre. Each faction's centre is
  `ReligionRecord.State.pilgrimageTo`; `Town.temple` keeps the highest temple level. News when pilgrims set out/arrive.
  Config `religion.pilgrimages`; admin `religion pilgrimages`. `PilgrimageTest` (9). D-R42, R-R50 (trade +5% not built:
  no caravan hook), R-R51.
- Religion Phase 5a part 4 (same PR, 0.72.0-religion5a; design section 23), the Colony Relations link, with Colony
  Relations 0.6.0-faith: `integration/FaithLink` sends IMC `citizen_faith` (UUID -> tradition), `faith_affinity`
  (`Rites.affinity`: +1 same, -1/C different, 0 unknown) and `rite_officiant` (colony, rite, tradition -> clergy name,
  title key, temple pos). Pure `religion/Rites`; tradition data `rites` (wedding/funeral, each with a basis and
  government exceptions): Latin both (not the Clan Chiefdom's weddings, F47), Utraquism weddings (F248), Tokugawa
  funerals (F95), Islam both (funerals a labelled simplification); everything else stays the household's. Officiant =
  first-hired clergy of the colony's highest temple, only for adherents of the faction's state religion; shrine priests
  never. Config `religion.relationsLink`. `RitesTest` (7). Historical Basis F247-F248. D-R43, R-R13 done, R-R52..R-R53.
  Merged with PR #89 (fd88312, 0.72.0-religion5a, 43/43 GameTests).
- Religion Phase 5b (0.76.0-religion5b; religion design sections 24 to 26), three parts in one PR: (1) the Town Hall's
  Religion bookmark: `core/ReligionViews` builds pages `rel:overview|composition|customs|clergy|policy|reform|codex`
  and actions `rel:setpolicy:<p>`, `rel:convert:<t>` (through `ReligionService.policy`/`reform`), dispatched in
  `DiplomacyService.view` (also while diplomacy is off); `ui/WindowReligion` (layout
  `colonynations_layoutreligion.xml`), `TownHallTabs.REL_TAB_ID` while `NationsConfig.religion()`; (2) the temple tab
  "Clergy and congregation": `clergy/TempleInfoModule` (stores nothing, writes `core/TempleViews` rows in
  `serializeToView`), `ui/TempleInfoModuleView`, `ui/WindowTemple` (sends MineColonies' `MarkBuildingDirtyMessage` on
  open), producer `ClergyModules.TEMPLE_INFO`; (3) pure `ReligionSoakTest` (200 days, 10 factions, all on and
  missions off) and `docs/religion/soak-report.md`. The daily-run GameTest also builds every page, checks the tab and
  asks `FaithLink` for an officiant. D-R44, D-R45, R-R53 updated, R-R54..R-R56 (R-R55/R-R56 are balance questions
  for Scott, defaults kept). Not built: the optional map layer. Merged as PR #93 (21ee4f8, CI green, 43 of 43
  GameTests) and installed on the PC 2026-12-07 with Colony Relations 0.6.0-faith. Spec 07 is complete; what is left
  is Scott's in-game check (Religion bookmark, a temple's "Clergy and congregation" tab) and his answers to the open
  D-R/R-R questions.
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
  15.13, D-C58 to D-C63, R-C58 to R-C60): 15 core buildings and 77 unlocks as data (copied from HB 21 and checked
  against it), slots (three, one of each, the fourth refused, a demolished slot shut 20 days), the AI's review every 10
  days (build, raise or replace), upkeep, effects (Legitimacy, Stability, Influence, envoy haste, war strength, council
  effectiveness, the capital's upkeep cut; outputs, defence and the calendar in simulated towns; the rest as keys for the
  Emerald Economy), Balance of Power inputs `capital_<type>`, the Great Temple as a pilgrimage destination (weight 2),
  `CoreBuildingEvent`, `/colonynations capital core <faction> [review]`. Part 2 in the same PR (design 15.14, D-C64,
  D-C65, R-C61, R-C62): the 15 core buildings as players' huts (19 jobs; the Great Temple is Religion's temple building
  with its clergy), placed only in the capital when unlocked and a slot is free (the fourth refused, GameTest 7
  `CoreHutGameTests`), fees per level and the replacement cost as dues, an unbuilt hut free to remove. No blueprints
  until Phase 6, so a player's core hut cannot be built yet (R-C61).
- Capital Settlements (spec 08) Phase 5 part 3, the Core Buildings page and "Demolish" (0.84.0-capitals5b, PR #102, merged b72a50a, CI green 45 of 45 GameTests; capitals
  design 15.15, check list 15.16, D-C66 to D-C69, R-C63): the own faction's capital page of the Faction panel (the
  capital's crown row has a "Core" button; slots, staff, strength, upkeep, effects now, cooling days, buildings outside
  the slots, the government's unlocks with fee, upkeep, today's check and the historical note), the Sovereign's
  two-press "Demolish" (the hut is taken down, the cooldown and the replacement cost follow), and a read-only "Core
  Buildings" tab on the Palace and every core hut that opens the page. Phase 5 is complete. Next: Phase 6 (the 15 core
  buildings' blueprints through `tools/capitalgen`).
- Capital Settlements (spec 08) Phase 6 part 1, the core buildings' blueprints (0.86.0-capitals6, PR #104, merged
  52e65fe, CI green 47 of 47 GameTests; capitals design 15.17, D-C70 to D-C72, R-C64 to R-C66): the generator `tools/capitalgen` gained the 15 core
  buildings (a work block per job, job slots 1, 1, 2, 2, 3, racks, no beds) and one neutral `default` plan for each,
  drawn from what the building is for with no historical claim. 15 buildings x 3 packs x 5 levels = 225 new
  blueprints, all passing V1 to V7 on the first attempt, in the capital huts' three packs
  (`src/main/resources/blueprints/colonynations/capitals_<theme>/`) as
  `core/<building without underscores>/default/cn_<building><level>.blueprint`; 615 in all, the 390 older ones
  unchanged. Java: `CoreHuts.FORMS` and `path`, `/colonynations capital preview` takes the core building ids,
  `CapitalHutsTest` holds all 615 paths, new GameTest `CoreHutGameTests#theCoreBlueprintsLoadFromTheJar` loads the 225.
  R-C61 is resolved. Check list: design 15.18.
- Capital Settlements (spec 08) Phase 6 part 2, documented forms of the core buildings (0.86.0-capitals6, same PR as
  part 1, PR #104; capitals design 15.19, D-C73, R-C67): 21 government forms, each only where Historical
  Basis 21 quotes a physical description with a source id and the government unlocks the building (for example the Polis
  shipsheds, Marienburg, the Suleymaniye). 315 more blueprints (21 x 3 packs x 5 levels), all passing V1 to V7 on the
  first attempt; 930 in all, the 615 earlier ones unchanged. Forms found but not built are listed in design 15.19; four
  buildings keep only the default plan (R-C64 reduced). New `CoreHuts.form(core, government)` for Phase 7's AI builder;
  GameTest `theCoreBlueprintsLoadFromTheJar` loads 540. No new codex text. Check list: design 15.19. Phase 6 is
  complete; next Phase 7 (runtime generation and balance).
- Capital Settlements (spec 08) Phase 7 part 1, the balance soak (tests and docs only, no version change; capitals
  design 15.20, D-C74, R-C68, R-C69): `FactionSoakTest.twoHundredDaysWithCapitalsOn` runs spec 08's day in the 200-day
  soak of 10 AI factions on three seeds. No AI war took a capital (highest war score at a peace 34.5, the goal needs
  60); 13 captures forced on day 120 cost -25.4 Legitimacy and -16.9 Stability on average, half gone in about 14 days;
  core upkeep is 29% and construction fees 59% of AI income while the buildings go up, with no arrears; each
  government's core buildings at day 200 are in design 15.20. Merged as PR #107 (13975fe).
- Capital Settlements (spec 08) Phase 7 part 2, the generator in Java and capital packs at runtime (0.91.0-capitals7;
  capitals design 15.21 to 15.23, D-C75 to D-C80, R-C70 to R-C73, R-C30 resolved): `capital/gen/` ports the seven steps
  and gives all 930 shipped blueprints byte for byte (`CapitalGeneratorTest`); `core/CapitalGenService` generates "Colony
  Nations Capitals: <pack>" for a player capital's style pack without a shipped theme on a background thread, writes it
  to the instance's `blueprints/colonynations_capitals_<name>_<hash>/` with an index, registers it with Structurize from
  that thread, falls back per building and form to Minecolonies Original with one log line. Config
  `capitals.gen.runtime`, `capitals.gen.maxAttempts`; `/colonynations capital gen [<pack>]`; GameTests
  `CapitalGenGameTests` ("Caledonia"). Merged as PR #110 (7f988b0, CI green, 52 of 52 GameTests). Spec 08's roadmap is complete.
- Capitals: Scott's answers to Q-C4 to Q-C8 (2026-12-08, 0.94.0-capitals8, capitals design 15.24, D-C81, D-C82): a
  capital an enemy took is the capital again when freed in the same war (`capitals.liberationReturns` true); the three
  shipped packs stay; TEST capitals untouched; "Envoy Hall" stays; Scott reviews the 930 blueprints in game himself
  (check lists 15.8, 15.16, 15.18, 15.23). Q-C1 to Q-C3 stay open with their defaults.
- Open for Scott, Factions 02 (`docs/factions/risks-and-questions.md`, defaults in place): Q-F1 panel key comma, Q-F2 the
  Sovereign cannot leave while others are members, Q-F3 who may conduct diplomacy for a player faction, Q-F4 invites
  last 7 days, Q-F5 leaving costs 5 Stability, Q-F13 player factions build no roads yet, Q-F14 cut-off costs Stability
  for every faction.
- Open for Scott, Government (`docs/government/risks-and-questions.md`, defaults in place, nothing blocked):
  D-G1 who rules a player colony (the player, with a Regent seat), D-G2 ministry opening order (Steward 2, Envoy 3,
  Marshal 4, Works and Spiritual 5), D-G3 which governments a player may pick (style pack or climate), D-G4 AI towns
  have named ministers only, D-G5 one-time choice (reform since Phase 6), D-G19 player factions are never overthrown,
  D-G20 reform and revolution numbers, D-G21 government events and how rarely AI governments change, D-G6 to D-G9 (names kept, captive labour
  later, Treasury and Popular Support later, built inside Colony Nations). Risks: R-G1 14 history items still
  `UNVERIFIED` (none used by a mechanic), R-G5 most trait effects are text only until later phases, R-G7 schema 2 is
  one-way, R-G10 Town Hall bookmarks are getting crowded, R-G11 see below.
- Open for Scott, Nations (`docs/09-risks-open-questions.md`): Q1 to Q18, none answered (Colony Trade overlap,
  density, grouping player colonies, marriage alliances, hostile rank, currency, letters, map, envoys, visible
  caravans, barter, Trade Post, real project structures, bonuses for the player's colony, event pace, AI politics
  pace, war, plantation/florist buildings).
- Test issue (R-G11, issue #24, closed by PR #26): `toolsandplanting` failed twice in about 17 runs. Most likely cause:
  MineColonies makes citizens sick at random (about 3.5% per run for the farmer), and a sick citizen in a town with no
  hospital never works again. AI towns now hand a sick citizen its cure (`provisioning.cureSickCitizens`), and the
  test checks that. Not proven from the failing run's log, which had no diagnostics; the test now logs the farmer's
  state, so a failure with another cause will show it. Details: `ci-and-testing.md`.
- Open bug (R-G19, issue #35): a hamlet founded in the Colonial style placed only its town hall (PR #34's CI run
  47656201067). A Valeborn settlement of a Merchant Republic always plans Colonial. Cause not proven (hypothesis in
  the issue: the grid cell is too big for the claim). Settlement ids share one counter with envoys, treaties and
  events, so a test that takes an id changes later tests' style rotation: every founding GameTest now pins its style.
- Thread work resumed 2026-12-06 ~09:48 UTC in the cloud project (the local migration was reversed). Scott gave
  full permission for specs 00 to 08: every phase without asking between phases, merging green PRs, installing
  with a backup (never while Minecraft runs). Charter approval items still go to him. Order: issue #24 (done), then spec 02
  Factions (Phases 1 to 4 merged in PRs #27 to #30, Phase 5 in a PR), then Government Phases 2 to 7,
  then specs 03 to 08.
- Not tested in a real client: the Government window and bookmark have never been drawn (CI has no client).
- Spec 09, Realm Ledger (Scott's upload 2026-12-08 07:21 UTC; cloud thread "Build Realm Ledger book UI", branch
  `claude/project-thread-5dwee4`): one BlockUI book for every faction-wide screen, plus the project-wide
  Single-Player Verification Audit. Scott chose on 2026-12-08 that his 00-08 permission covers 09 too. Phase 0 (docs
  only, no version change): `mods-src/colonynations/docs/ledger/` (ground-truth, design, single-player-audit with
  evidence appendices, risks-and-questions D-L1..D-L14, R-L1..R-L17, Q-L1, roadmap 0 to 6 with 3a/3b/3c). Open for Scott:
  Q-L1 (does a slept night count as a day). The audit's change requests go to the module threads. Phase 0 merged as
  PR #129. Phase 1, the book shell (0.105.0-ledger1, provisional): the comma key opens the book (Faction panel while
  `ledger.enabled` is false), contents, ribbons, page turn, back and forward, places saved per world, the Realm Ledger
  item; ledger design section 10. Phase 1 merged as PR #131 (0.105.0-ledger1). Phase 2 (0.108.0-ledger2, provisional):
  page registry API version 1 (`ledger/api/LedgerApi`, server-side providers returning page snapshots, updates every 10
  server ticks on change), Today, Realm and Diplomacy pages built from the Faction panel's server code; ledger design
  section 11. Spec 10's pages register through it. Phase 2 merged as PR #135. Phase 3a part 1 (0.109.0-ledger3a,
  provisional): Government, War and Settlements pages through the Town Hall's Government bookmark (design 12). Merged as
  PR #137. Phase 3a part 2 (0.110.0-ledger3a2, provisional): the capital and Core Buildings page; hut window and Locate
  building moved to Phase 3c (D-L24). Merged as PR #138. Phase 3b (0.112.0-ledger3b, provisional): Faith through the
  Religion bookmark, Economy's trade and projects pages, Territory's cover with the map button, and the IMC route other
  mods use for Logistics and People (design 13). Merged as PR #139. Phase 3c part 1 (0.114.0-ledger3c, provisional):
  the earlier screens link into the book (a "Book" row on Town Hall bookmark pages, Capitals' Show link, settlement rows
  to spec 10's settlement page) and 15 chapter hotkeys, unbound by default (design 14, `docs/ledger/migration.md`).
  Merged as PR #142. Phase 3c part 2 (0.116.0-ledger3c2, provisional): a Buildings page per colony whose hut button
  opens MineColonies' own window within 15 blocks, else outlines the hut and says where it is (design 15). Merged as
  PR #143. Phase 4 part 1 (0.119.0-ledger4a, provisional): alerts on Today (grouped, dismiss, mute per chapter, expiry
  on a tick clock that survives reload) and the Chronicle with 120-day retention (design 16). Merged as PR #145.
  Phase 4 part 2 (0.122.0-ledger4b, provisional): the decision queue on Today with decision cards, toasts for Critical
  alerts, "since you last looked" for the Chronicle (design 17). Merged as PR #149. Phase 4 part 3
  (0.124.0-ledger4c, provisional): up to 5 pinned trackers on the HUD (design 18); Phase 4 complete. Merged as PR #151.
  Phase 5 part 1 (0.126.0-ledger5a, provisional): XII. Codex, an article per government and per religious tradition with
  its sources (design 19). Merged as PR #153. Phase 5 part 2 (0.127.0-ledger5b, provisional): the Index chapter,
  A-Z and search with a search box in the book, over what the reader knows (design 20). Merged as PR #154. Phase 5 part 3
  (0.128.0-ledger5c, provisional): "since you last looked" counts per chapter on the contents, ribbons and covers
  (design 21); Phase 5 complete. Merged as PR #156. Phase 6 part 1 (0.130.0-ledger6a, provisional): server
  budgets measured, the UX test plan, the link to spec 10's leader page (design 22). Merged as PR #157. Phase 6 part 2
  (0.132.0-ledger6b, provisional): text size, colourblind palette with "+"/"!" marks, keyboard rows, tooltips, labels
  shrink to fit, pseudo-locale pack and overflow check (design 23). Phase 6 part 3 (0.134.0-ledger6c, provisional):
  World Settings saved per world (design 24, D-L50), the Ledger clock counting a slept night (Scott answered Q-L1 yes on
  2026-12-08, D-L51), the spec 09 completion report (`docs/ledger/completion-report.md`). Spec 09's roadmap is complete;
  next: Scott's in-game checks (ux-test-plan.md); installed in MineColonies Addons Test on 2026-12-08 with 0.142.0-capitals13.

## Colony Freight (`colonyfreight`)

- `main`: 0.6.0-phase6, all spec phases (0 to 6, with the 6b benchmark and GameTests) merged.
- Installed: 0.6.0-phase6 from run 47585802392 (59318bb), before the Dispatcher fix. Not played yet.
- PR #18 (the Dispatcher fix: `assignment.fillAhead` false, `waveStacks` 16, `[bench-xN]` repeats) merged by Scott
  2026-12-07 (57b79d6). Scott was told not to seat a Dispatcher until it lands; the installed jar predates it.
- PR #100 (0.6.1-tickbudget, branch `claude/project-thread-7dtlq4`): a Dispatcher pass is spread over ticks within
  the 1 ms budget; 94-99% of busy ticks stay within it, some single steps still take 5-15 ms (D33).
- Next after #100:
  GameTests for Dock put-away and KPI sampling (D31); the in-game checks listed as "Still open" per phase in
  `docs/08-roadmap.md`; companion IMC code in Colony Trade and Colony Nations (D21).
- Questions: Q1 to Q8 were all answered by Scott on 2026-12-05 (`docs/09-open-questions.md`). What is still open
  is the outcome, not a question: the spec's target (mean lead time at least 30% lower than plain MineColonies) is
  missed. After the fix, normal load is level (-1.0%, within run-to-run noise) and heavy load completes 5.4% more
  orders. Whether to keep chasing the target or accept this is Scott's call.

## Project-wide

- Backups: the charter says keep the last 5. The backups folder had 23 entries at the last count (after the Colony
  Nations 0.6.1 install, 2026-12-05 evening Denver time). Nobody pruned them, because pruning was raised with Scott
  and not answered. Ask him which to keep before deleting anything; never delete the newest.
- Issues #1, #2, #3, #7 (P0) and #4 (P1) are still open from the first audit, though the audit worked around most of
  them in the instance (`project-status.md`). The charter says P0 first; ask Scott whether to close them.
- PR #6 (repo scaffold) is still open and has never had a CI run.
- `CLAUDE.md` still says the addons compile against NeoForge 21.1.238 while the instance runs 21.1.268. Raising
  `neo_version` changes what every addon builds against; propose it as its own PR.
