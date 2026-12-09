---
paths:
  - "docs/specs/**"
  - "mods-src/colonynations/**"
---

# Factions modules (specs 00 to 08), as of 2026-12-07

- Scott sent the set on 2026-12-06: `docs/specs/factions/00_Shared_Project_Rules.md` plus 01 Government v2,
  02 Factions and Faction Panel, 03 Territory Borders on Xaero's map, 04 Balance of Power, 05 Outposts,
  06 Emerald Economy, 07 Religion, 08 Capital Settlements.
- Precedence: 00 wins over 01-08 when they disagree. Its Rule 1 (historical accuracy: cite sources, label
  `UNVERIFIED`, label simplifications) outranks everything. On its own topic a numbered spec overrides the older
  addon specs in `docs/specs/` (00 lists exactly how).
- Decision: "Factions core" = Colony Nations. The modules are packages inside `mods-src/colonynations`, each one
  switchable in the server config, not separate mods.
- Order: 01 first (Phase 0 historical research + code ground truth, then Phase 1), then 02 to 08 in order.
- Done: Government v2 Phase 0 and 1 (version 0.7.0-government1) is on `main` through PR #23 (merge f488a42). It
  replaced the 5 old governments (council, merchant_republic, monarchy, theocracy, tribal_chiefdom) with 13,
  including Sultanate (save schema 2, a one-way migration: council -> polis, theocracy ->
  ecclesiastical_principality, tribal_chiefdom -> clan_chiefdom), added 16 government traits, 12 leader traits,
  9 climates from NeoForge `c:` biome tags, six council seat jobs (`colonynations:council_<seat>`) as worker
  modules on the Town Hall, and a Government bookmark. Data comes from `tools/textgen/government.py`. Config section
  `government`: `enabled`, `councilJobs`, `councilAutoFill` (false), `playerAnyGovernment` (false).
- Docs: `mods-src/colonynations/docs/government/` (historical-basis, ground-truth, design with all formulas and
  worked examples, risks-and-questions R-G1..R-G16 and D-G1..D-G12, roadmap with phases 0 to 7).
- Government Phase 2 (0.13.0-government2, PR #32, merge a9fa618, CI green): design sections 11 to 15.
  Pure classes in `government/`: `Policies` (slots 1,1,2,2,3,4 by Town Hall level, cost 20, decree at Authority 60,
  else council vote, groups, AI review every 10 days), `GovStats` (target = resting + policies + support shift; 5%
  of the gap a day, max 1; Influence 0.5 + L/100 + policies, cap 100), `Successions` (rule table per government;
  heirs after 10 days; Holy Lordship turns to Council Rule below Stability 25; Polis elections every
  `government.electionDays`), `Delegation` (player ministries Advisory/Delegated/Autonomous for their policies,
  Influence reserve, Regent = leader seat), `GovernmentDay` (runs it daily from `NationsService.newDay`).
  Policies come from `tools/textgen/policies.py`: a unique policy must cite `basis-<gov> S<n>` (validator), shared
  ones make no claim and name a ministry. A player's policies change stats and Influence only (R-G12). R-G2 is
  resolved; 13 `UNVERIFIED` items remain (R-G1). Admin command `/colonynations government <faction>`.
- 2026-12-06 09:48 UTC Scott granted full permission for 00 to 08 (all phases, no stop between phases, merge green
  PRs, install with a backup). Order chosen: spec 02 Factions next, then Government Phases 2 to 7, then 03 to 08.
- Spec 02 docs: `mods-src/colonynations/docs/factions/` (ground-truth, design with formulas and worked examples,
  roadmap Phases 0-5, risks R-F1..R-F16 and questions Q-F1..Q-F12, keybinds.md). Phase 1 (PR #27, merged 97202c1, 0.8.0-factions1): a faction
  is still the `Nation` class; `faction/Factions.java` (pure, unit-tested) holds membership, grouping and the
  capital rule; `core/FactionService.java` writes colony ranks (Sovereign/Lord -> Officer, Member -> Friend; grants
  recorded in `Settlement.grantedRanks`, so hand-set ranks are never touched). Config section `factions`. An ended
  faction (`endedDay >= 0`) stays in the save but is skipped by AI, events and lists.
- Phase 2 (0.9.0-factions2): the Faction panel. Key `key.colonynations.panel`, default comma (Scott's `options.txt`
  binds every letter; O is Iris). `faction/FactionDirectory` (pure) is the discovery filter: a faction is listed when
  the player, their faction or a fellow member knows it; the server never sends an unmet one. `core/FactionPanelService`
  builds the cards and tabs, `ui/WindowFactions` lays them out. Shared key list: `faction/KeybindRegistry` and
  `docs/factions/keybinds.md`; Colony Relations 0.4.1-keys moved Talk to mouse 4 and Journal to Shift+Left Alt.
  Merged as PR #28 (6b9597c).
- Phase 3 (0.10.0-factions3, PR #29, merge 99dd66e, CI 47641879810 green): the faction network, design section 12.
  `faction/Network.java` (pure, `NetworkTest`) computes connectivity C = 100 x best product of link qualities
  q = 1000 / (1000 + d, halved on a road), x0.5 past an Unfriendly town, x0.8 past any other, blocked past a Hostile
  one (within radius + 200 blocks); cut off = no unblocked path. `FactionService#runNetwork` runs it at dawn. Effects
  (freight, migration, knowledge, roles from `settlement_roles/`) change only towns Colony Nations simulates; real
  colonies are measured only. Config `factions.network`. Player factions build no roads yet (Q-F13).
- Phase 4 (0.11.0-factions4, PR #30, merge 6a7544c, CI 47644322309 green): faction goals, design section 13. 11 goals and
  11 interaction entries in `goals/` and `goal_interactions/` (generated by `tools/textgen/factions.py`). A government
  weight other than 1 is a historical claim: it must cite `basis-<gov> S<n>` or `basis-goals G<n>` (Historical Basis
  section 14); the validator and `GoalsTest` check it. 2.0 = documented main aim, 1.5 = secondary/partial/debated,
  0.5 = documented opposition. Spec 02's Sultanate faith fit is unsourced and stays 1 (R-F22). Only AI factions have
  goals. "Build core building" and "fortify" are build-planner needs, not actions. Config `factions.goals`.
- Phase 5 (0.12.0-factions5, PR #31, merge 8d0498b, CI 47645962984 green), the last of spec 02: design section 14.
  `FactionSoakTest` (pure, 10 AI factions, 100 days, 3 seeds) meets the spec's three checks; wars are 0 because war is
  not built (raids, embargoes and Hostile pairs reported instead). `GoalBalanceTest` keeps every goal between 3% and
  20% of new factions' primary goals (Q-F17, a project target). `LangKeysTest` checks the code's lang keys. Admin
  command `/colonynations goals <faction> [review]`. Package names differ from spec deliverable 4 (map in 14.5).
  `build.gradle` shows test output in CI. No weight changed.
- Government Phase 3 part 1 (0.14.0-government3, PR #33, merge 665fc95, CI 47654879577 green): design section 16. `government/Ministries` (pure): seat
  effectiveness E stored per ministry each day (AI ministers' skills 15-75 rolled from seed + ministry + name; Wise
  +0.1; vacant open seat 0.5; closed seat 1); always-on effects of E (production, building, morale, Legitimacy,
  War Support, Influence, AI proposal chance); AI council every 10 days: score = need x government weight (through
  goals) x leader weight (leader traits' `ministries` data) x E - cost, course recorded as history event `council`
  (shown with insight Dealt). Config `government.ministries`. Player factions have no course (D-G12). New R-G15, R-G16.
- Government Phase 3 part 2 (0.15.0-government3b, PR #34, merge 416aaf2, CI 47656979785 green): design section 17. `tools/textgen/leader_lines.py` ->
  `leader_lines/<gov>.json` (30 lines each: 9 greetings in 3 bands, 4 accept, 5 refuse, 3 each demand/threaten/war/
  peace) and `trait_<trait>.json` (greeting/accept/refuse). A line naming an institution lists it and carries that
  institution's own `basis-<gov> S<n>`; Content drops mismatches, validator + `LeaderLinesTest` fail on them. No
  honorifics; avoid office titles still UNVERIFIED in R-G1. `government/LeaderLines.pick` (trait line 30%).
  Used by `DiplomacyService.answerText` and the Audience on the Faction panel's Diplomacy tab (proposals by envoy,
  Sovereign/Lords only). War/demand/peace lines speak since Phase 4; threaten lines wait for Phase 5. D-G13, R-G17 (no council portraits), R-G18.
  R-G19 / issue #35: a Colonial-style founding placed only the town hall; founding GameTests pin their style because
  settlement ids share `WorldState.newId` with envoys, treaties and events.
- Government Phase 4 (0.16.0-government4, PR #36, merge 726edef, CI 47660304518 green): design section 18. Package `war` (pure `Wars`, saved `War` and
  `Grievance` in `WorldState.wars/grievances`, `Relation.truceUntil`, `GovState.warWeariness`), `core/WarService`
  (daily run, news to players who met both sides, leader war/demand/peace lines, API events WarDeclared/
  BattleResolved/PeaceSigned, HostilityEvent kind `war` can cancel), data `casus_belli/`, `war_goals/`,
  `peace_terms/` from `tools/textgen/war.py` (game rules, not historical claims; unavailable goals/terms name the
  module that brings them). D = V x P x J x WS/100 x A - gap - weariness - penalties, threshold 8, review every 10
  days, ultimatum when the target's chance < 0.3; honor-bound needs a casus belli and never breaks a treaty for war;
  truce 60 days binds both sides. AI vs AI only (players: Phase 5). Config `government.war`. `/colonynations war`.
  `WarsTest` (11), GameTest `WarGameTests` (batch `colonynations_war`), soak reports wars. R-G6 updated, R-G20 (war
  frequency: 1 war + 1 ultimatum in 3,000 soak faction-days), D-G14 (reading of the declaration formula).
- Government Phase 5 part 1 (0.17.0-government5, PR #37, merge 57d11f9, CI 47663665842 green): design section 19. Config `government.war.againstPlayers`
  is OFF by default (spec 01: AI-vs-player war "only when enabled"; D-G15); also `playerVsPlayer` (off; refused while
  a war addon is loaded), `raidsMayBreakBlocks` (off), `interdictRadius` 600, `ultimatumDays` 3. An AI never declares
  on a player's faction without an ultimatum (`war/Demand`, `WorldState.demands`). AI-vs-player engagements alternate
  raids and battles, never sieges. A raid uses MineColonies' `IRaiderManager#raiderEvent` (culture `raidType`, no
  ships, spawn point most toward the enemy of 5 tries) only while MineColonies' `raidersbreakblocks` and
  `raidersbreakdoors` are false (both default true) or `raidsMayBreakBlocks` is on; otherwise it is abstract and the
  colony is untouched. Raid outcome: deaths counted while raided, end by polling `isRaided()` (R-G21). Caravans:
  seized when bound for the enemy, else intercepted with 0.5 x P along roads within 600 blocks; trade with an enemy
  counts as embargo. Peace with a player: AI offers wait for the player; player proposals answered at once
  (`Wars.acceptanceFor`). War Room (`core/WarRoom`) on a foreign faction's Diplomacy tab, Sovereign only (D-G16),
  actions `war:...` re-checked in `WarService.act`. `PlayerWarsTest` (11), GameTest `PlayerWarGameTests` (batch
  `colonynations_playerwar`: default config refuses; no block or citizen change under MineColonies' default config).
- Government Phase 5 part 2 (0.18.0-government5b, PR #38, merge f1f66c3, CI 47665854921 green): design section 20. `war/Sieges` (pure, `SiegesTest` 9):
  a built joint project between the two sides of a running war is an objective; `JointProject.heldBy` starts null at
  every war; `Projects.serves(state, p, side)` gives its benefits only to the holder while contested (pair benefits
  pause); a new project with an enemy is refused. AI-vs-player engagements: raid when battles + raids + sieges is even,
  else the side ahead besieges an objective it does not hold (18.5 numbers: 1.25 x local + 0.5 x rest; +15/-8), else a
  battle; +0.5 a day per objective held. Taking a town: `WarService.captureStep` once a second, area
  `captureRadius` 16 around the Town Hall (else colony centre), `captureSeconds` 300, clock stops while a guard
  (`IJob#isGuard`) of that colony is in the area, fails when no faction member is; taken = occupied by the player's
  side (`War.occupied` or new `War.occupiedByDefender`), +15 (+25 capital), liberation works both ways, nothing
  changes hands. `hostileGuards` (true): members get MineColonies' Hostile rank in the AI's real towns while at war
  (`Settlement.hostileTo`, removed at peace). GameTest `SiegeGameTests` (batch `colonynations_siege`, X=168000).
  D-G18, R-G23 (guard combat unseen).
- Government Phase 6 part 1 (0.19.0-government6, PR #39, merge 7610654, CI 47668185312 green): design section 21. `government/Reforms` (pure, `ReformsTest` 12):
  unrest = Stability below 35 for 20 days (`GovState.lowDays`); AI crisis on review days (government 120+ days old)
  with chance clamp(0.25 + (35 - S) / 50, 0.25, 0.75): Legitimacy 40+ opens a reform to a culturally eligible type
  (selection weights of section 3 without the current one; Nordic Spruce Jarldom has none), below 40 a rising.
  Reform: 10-day debate, council vote = policy approval (decree at Authority 60), transition 20 days (Stability -10),
  change via `Governments.reform` (new traits, Authority resting value, AI name form, old unique policies end,
  Legitimacy -10). Rising: 10 days, fades at Stability 35+, else revolution (new government) or coup (same), new ruler
  through `Succession.succeed(..., forced outcome)`, Stability 20, Legitimacy 30, no policies, half Influence, 30 days
  disorder (simulated output x 0.75). Player: Reform page (`gov:reform`, `reform_start`, `reform_abandon`), cost
  `government.reformCost` 40; never overthrown (D-G19). D-G20 reading of the spec, R-G24 balance (soak: no faction
  below Stability 54.7, so no crisis without events). API `StabilityThresholdEvent`. `/colonynations government <f> revolt`.
- Government Phase 6 part 2 (0.20.0-government6b, PR #40): design section 22. `government/GovEvents` (pure,
  `GovEventsTest` 11), `data/GovEventDef`, data `government_events/` from `tools/textgen/gov_events.py` (schema
  `government_event.schema.json`). 24 events, 20 can happen (jizya, devshirme, captives, ransom wait for Phase 7 with
  `available: false`). An event naming governments cites `basis-<gov> S<n>` for each and has a `.note` saying what
  the source documents and what is a game situation; any-government events cite nothing (validator + test). New
  Historical Basis sources: Pharaonic S9 (Weni's harem trial; he judged alone, charge not stated, Callender's
  succession reading is a suggestion), Sapa S5 (Inca Civil War; dates uncited, "no clear rules of succession" cites
  Davies 1995), section "Government events". Review day, 30-day gap, chance `government.eventChance` 0.3, weight 1
  (any-government 0.5) x3 with the event's policy, `requires` policies; succession events on a new AI ruler's day
  (0.5). AI answer = max utility + noise 2; player: Events page (`gov:events`, `gov:event_answer:<id>`), 5 days, then
  the free default; AI-only answers (ruler, new heir) never offered. Lasting effects `GovState.mods` feed
  `GovStats.target` and `WorldSim`. History `gov_event`. `/colonynations government <f> event <id>`. 200-day soak
  (`FactionSoakTest#twoHundredDays...`): 3 wars, 108 treaties, 0 government changes, 98 events, lowest Stability 46.9:
  D-G21 (AI governments at peace do not fall; Scott may want otherwise), R-G24, R-G25.
- Government Phase 7 part 1 (0.21.0-government7, PR #41, merge a750ad1, CI green on one re-run of the flaky `toolsandplanting`): design section 23. `war/Captives` + `war/CaptiveGroup` (pure,
  `CaptivesTest` 16), `WorldState.captives` (holder, home, war, count, since). Taken in `Wars` (battle, settlement
  siege won/lost, abstract raid lost by the AI) and `Sieges` (objective taken/held): `min(lost, round(lost x 0.5 x
  (1 + lead/100)))`; only simulated towns lose people, so players only hold captives. Costs: Stability target
  -40 x min(ratio, 0.375) (`GovState.captiveRatio`), flight 0.003 + 0.02 x ratio a day, revolt above 0.25, opinion
  -5 - 2 per captive (cap -25) and allies -5. Labour only where `captiveLabor` is in the government data (Jarldom
  farm, Polis mine, Pharaonic farm), capital of simulated towns, 0.5 rate (`WorldSim`). Exits from `captiveExits`
  (Holy Lordship exchange only; others ransom + exchange; Jarldom manumission): ransom 12 emeralds (treasury
  currency then capital `Market.purse`; player holder -> `GovState.ransomDue` -> PAY caravan in
  `GovernmentService.deliverRansoms`), exchange + ransom clauses at every peace (`peace_terms` `clause`), AI review
  days decide. Events captives_flee and ransom_offer now available (jizya/devshirme still `available: false`).
  Captives page (`gov:captives`, `gov:captive_release|free|ransom:<home>`), config `government.captives.enabled`,
  `enableCaptiveLabor`, `/colonynations government <f> captives <from> <count>`. Soak with 5 forced wars
  (`twoHundredDaysWithFiveForcedWarsAndCaptives`): 52 taken, highest ratio 0.33. D-G22 readings, R-G26 balance.
- Government Phase 7 part 2 (0.22.0-government7b, PR #42, merge ef6d590, CI 47675506751 green): design section 24. `government/Sultanate` (pure,
  `SultanateTest` 12) and `government/Treasury` (AI emeralds: treasury currency, then capital `Market.purse`; ransom
  uses it too). Mechanics belong to institutions in the government data (`jizya`, `devshirme`, `janissaries`,
  `rulers_fifth`), AI factions and simulated towns only. Jizya = population x `protectedShare` (config, 0.3, a stand-in
  until module 07) x 0.25 x 0.15/day into treasury currency. Levy every 60 days (`levyDay`), 0.05 of protected people
  of towns that are not the capital or City tier, 4/5 corps, 1/5 palace (Authority +1), Stability -2, morale -5.
  Corps (`GovState.janissaries`, -1 = not founded): founded max(2, 5% of people), pay 0.2/day, Loyalty +1 paid / -3
  unpaid, accession donative 5 each (`donativeFor`), revolt below 25 (S -10, A -5, L -5, arrears paid, Loyalty 50),
  retire 0.005/day, war strength 3 x (0.5 + L/200) in `Wars.strength`. Ruler's fifth in `Captives.take` (signature now
  takes Content). Events jizya_dispute (trigger `jizya`, effect `jizya` mod) and devshirme_resistance (trigger
  `levy_due`, effect `skip_levy` = mod `levy` -1) available: all 24 events can happen. Config `government.sultanate`
  (`enabled`, `protectedShare`). History `sultanate`, news `colonynations.news.sultanate.*`. D-G23 readings, R-G27.
- Government Phase 7 part 3a (0.23.0-government7c, PR #43, merge 8c75010, CI green first try, with Colony Relations 0.5.0-unfree): design section 25.
  `war/CaptiveCitizens` + `war/CaptiveMark` (pure, `CaptiveCitizensTest` 12), `WorldState.captiveCitizens` keyed by
  citizen UUID (MineColonies reuses citizen ids: `CitizenManager#createAndRegisterCivilianData`). `core/CaptiveKeeper`
  every 40 ticks: a faction's captives live in its capital while it is a loaded real colony (AI: up to 0.25 of beds,
  `TownKeeper` gives free people the rest and counts free = citizens - captives; player: free beds only), arrive as
  adults, leave newest first when the count falls, manumitted ones stay free, a dead/removed captive citizen lowers the
  count; status: partner cleared (`setPartner(0)`), guard and undocumented jobs removed, documented job given
  (`captiveLabor.jobs` in government data: farmer/miner; validator checks), skills capped at 0.5 x free average, no
  council seat. `integration/RelationsLink` sends IMC `romance_veto` (`BiPredicate<IColony, Integer>`) to Colony
  Relations, whose `integration/Vetoes` feeds RomanceGate rule 1b (unfree, after the child rule, not configurable).
  `RealColonies.snapshot(state, colony, s)` counts free citizens only. `government/Franchise` (pure, `FranchiseTest`):
  Popular Support = per-citizen happiness of adults who are not captives; `government.polisFranchise` HISTORICAL =
  Polis adult men (Historical Basis Polis S8, Britannica "Ecclesia"). Config `government.captives.realCitizens`.
  GameTest step `realCaptives`; hook `CaptiveKeeper.wantedOverride`. D-G24, R-G28.
- Government Phase 7 part 3b (0.24.0-government7d, PR #44, merge 9fbbbae, CI 47679252688 green first try): design section 26. `tools/validate_data.py`
  `content_rule_checks` + `content_rule_selftest`: no killing rite (sacrifice/immolate/bloodletting words, or a killing
  word next to a rite word) in any lang value except `.note` keys (the codex) or any data identifier; no person word or
  spawn egg in any item id, trade good or give/receive resource. Institution audit
  `docs/government/institution-audit.md`: each institution has `status` mechanic (28) / office (7) / planned (33) /
  waits + `module` (9: 04 fealty; 06 ration_economy, no_internal_market, mint, mine_wages; 07 temple_exemption,
  conquest_conversion, communal_autonomy; 08 mitma), from `INSTITUTION_STATUS` in `tools/textgen/government.py`; the
  Institutions page shows it; `GovernmentContentTest#everyInstitutionHasAStatusAndTheAuditAgrees` keeps audit and data
  in step. R-G3 resolved: Mining Free Town S5 = Bulín, Právněhistorické studie 2 (1956) (mining freedom, court, wages);
  S3 thesis only for the urbura fraction and 32 shares, unused. R-G29 (word lists).
- Government Phase 7 part 3c (0.25.0-government7e, PR #45, merge 26a9a79, CI 47681718900 green first try): design section 27. `government/Institutions.java` (pure,
  `InstitutionsTest` 19) gives the 33 planned institutions rules (now `mechanic`; 61 mechanics, 7 seats, 9 waits) plus
  Divine Kingship's battles (Legitimacy +-3). Rules belong to institution ids in the data (`Institutions.has`), each
  id in one government. Hooks: `GovStats.target`/`influencePerDay(content, Nation)` (skald, poet, status order, Council
  of Ten, mining court, inspectors, subordinate lords); `Policies.approval(content, n, policy)` (baronial council votes
  heavy_taxes/conscription, Great Council never decrees; reforms pass null); `Ministries.aiSkills(..., 5, 95)`
  (sortition); `WorldSim` town output/build/consumption/growth (`Economy.Mods` 4th field)/morale/defence (simulated
  towns only); `Wars.strength` (rice assessment levy, timar, retinue, ship levy, status order, hired companies),
  battles, `Wars.review` + `ProposalEvaluator` reason `assembly` (AI Polis below Support 40); `Reforms.day` (Council of
  Ten uncovers half the risings); `GovEvents` (inspectors halve corruption_scandal; new choice-only effect `drain` on
  mines_flood resets ore depletion); `Envoys.send` (relay runners = trade road); `TradeService` (closed ports count as
  an embargo without a trade agreement); `Institutions.day` from `GovernmentDay.run` (satire, royal progress, famine
  relief, companies' pay, metics' tax, compensation and cattle raids for AI). New `GovState.companiesPaidDay`,
  `drainedDay`; history type `institution`; lang from `tools/textgen/institutions.py` (effect line per institution);
  config `government.institutions.enabled`. Soak: 120 compensations, 13 cattle raids, wars 2 (was 3). R-G30.
- Territory and Borders (spec 03) Phase 0 and 1 (0.26.0-territory1): docs `mods-src/colonynations/docs/territory/`
  (ground-truth, design, roadmap, risks-and-questions R-T1..R-T10, D-T1..D-T6). Pure package `territory/`: `Grid`
  (32 x 32 chunk regions, sparse), `TerrainRules` + `TerrainCache` (data `terrain_costs/`: biome tags by priority, lake
  depth rule, slope bands, road; estimate vs real), `Influence` (S = tier base x capital 1.5 x population x drive x
  Stability factor; lambda 8 x reach; I = S e^(-D/lambda); I_min 0.25), `FieldJob` (one multi-source Dijkstra per
  faction with start offsets = exact max over sources; footprint only), `OwnershipJob` (RAW with river/coast snap,
  contested 15%, forced settlement centres and colony claims; SMOOTH majority 6 of non-barrier neighbours; ENCLAVE;
  COMMIT hysteresis 1.1 x for 3 evaluations), `TerritoryEngine` (time-sliced), `TerritoryCodec` (save v1),
  `TerritoryInputs` (from WorldState; naval = drive or Seafaring trait). Expansion drive per government in
  `expansion_drive/` (generated by `tools/textgen/territory.py`), tiers high/moderate/low_trade/low_consolidating,
  each citing Historical Basis section 15 (`basis-expansion`, sources E1-E4); validator `territory_checks`.
  Server: `core/TerritoryService` (engine per dimension with settlements, 500 us per tick, samples loaded chunks or
  the generator, never loads; refines on `ChunkEvent.Load`; claims at dawn from `IColony#getLoadedChunks`), saved
  per dimension as `colonynations_territory`, API `territoryOwner/territoryContested/territorySize`, events
  `TerritoryChangedEvent`, `ChunkOwnerChangedEvent`, `BorderContestedEvent`, `/colonynations territory`, config
  section `territory`. Tests `TerritoryTest` (16), GameTest `TerritoryGameTests` (batch `colonynations_territory`,
  X 200000). Scott decided D-T1 2026-12-06 18:34 UTC: two client Mixins into Xaero (one per map) for Phase 2.
  Merged as PR #46 (merge e969db3, CI 47687298361 green, 17/17 GameTests; slice p95 1.2 ms, max 5.3 ms).
- Territory Phase 2 (0.27.0-territory2): design section 8. Server `core/TerritorySync` with pure
  `territory/SyncPlanner` (one per player): palette = own faction + factions met (insight >= MET, D-T8; config
  `territory.sync.visibility` known|everything), `TerritoryView` hides unmet holders and unmet challengers,
  `RegionCodec` RLE varints (empty region 3 bytes), changed regions first then a sweep of `radiusRegions` 16 nearest
  first (rest 100 ticks), "forget" messages, `ByteBudget` 8 KB/s + 64 KB burst (D-T7). Payloads
  `TerritoryPalettePayload` (entries with colour, name, government, relation; settlement markers exact once visited,
  else 250-block rounding) and `TerritoryRegionPayload`, sent only where `NetworkRegistry.hasChannel`. Client
  `ui/TerritoryClient` + pure `ClientTerritoryStore` (lock-free, versioned) + `TerritoryColors` (fill 30%, outline
  90% on outer edges only, contested stripes by (x+z) parity, Xaero colour packing, region hash with 4 neighbours).
  Xaero: `integration/xaero/WorldMapTerritoryHighlighter` (`super(false)` = explored chunks only), Mixin
  `mixin/worldmap/WorldMapHighlighterRegistryMixin` + `colonynations.worldmap.mixins.json` (client, required false,
  `requiredMods = ["xaeroworldmap"]`, R-T14), compile-only CurseMaven 9067277. Schematic map `ui/ScreenTerritoryMap`
  (F6; markers, legend, drag/zoom, fill fades below 4 px per chunk). Keys semicolon (layer) and F6 in
  `KeybindRegistry`. Client config `TerritoryClientConfig` (`colonynations-client.toml`). `Factions.colorAvoiding`
  (30 degrees from factions within 2,000 blocks; existing colours unchanged). Tests `TerritorySyncTest` (9),
  `FactionsTest#colourAvoidsNearbyFactions`, GameTest step 6 (payload contents for a viewer who met 1 of 3 factions).
  Risks R-T11 (edge order), R-T12 (Xaero zoom fade/width/markers), R-T13 (draw order), R-T14, R-T15.
  Merged as PR #47 (merge 52590ab). Gotcha found there: `ModConfigSpec.defineInList` must get `Arrays.asList`, not
  `List.of` (NeoForge calls `contains(null)` when it writes a default config; `List.of` throws).
- Territory Phase 3 (0.28.0-territory3): design section 9. Minimap layer `integration/xaero/MinimapTerritoryHighlighter`
  (extends `xaero.common.minimap.highlight.ChunkHighlighter`) via the second and last D-T1 Mixin
  `mixin/minimap/MinimapHighlighterRegistryMixin` + `colonynations.minimap.mixins.json` (`requiredMods =
  ["xaerominimap"]`), redraws through `integration/xaero/MinimapRefresh` (`requestRefresh`, only when `ModList` has
  `xaerominimap`), compile-only CurseMaven 9067173. Crossings: pure `territory/EntryTracker`; server checks every 10
  ticks, posts `api/event/FactionEnteredEvent` (every faction), sends `TerritoryCrossingPayload` (factions not on the
  palette as ""); client toast `ui/TerritoryToast`, cooldown 30 s per faction (D-T10). Visibility `explored` (D-T9):
  `ExploredSet` (bit per chunk) per player in `persist/ExploredSavedData` (`colonynations_explored`, per dimension,
  marked in every mode, `exploreRadius` 8), `TerritoryView` blanks unexplored chunks and reports unmet factions found
  on explored ones (`SyncPlanner.drainUnseen`) which join the palette. Config: server `exploreRadius`; client
  `showOnMinimap`, `enteringToast`, `enteringToastCooldownSeconds`. Tests `TerritorySyncTest` (13), GameTest step 6
  mode explored. Risks R-T16..R-T19. Merged as PR #48 (merge 744b9b5, CI green first try).
- Territory Phase 4 (0.29.0-territory4): design section 10. Pure `territory/Adjacency` (per pair: border chunk edges
  and contested chunks both ways; each 32 x 32 region counts its cells' east and south edges; the ownership pass
  reports regions where an owner, contested flag or contested runner-up changed (`OwnershipJob.adjacencyRegions`,
  `TerritoryEngine.drainAdjacencyRegions`) and that region plus its west and north neighbours are recounted; full
  count only on load or new terrain rules), `CapitalPath` (A* over sampled chunks only, mean of both factions' costs,
  estimate octile x `TerrainRules.minCost`, 20,000 nodes, 100 us a tick, pairs within 80 chunks, once a day),
  `BorderEffects` (a = L/64, c = C/16, pressure = (a + c)/2; one "Shared border" opinion modifier per relation moving
  towards -+20 x pressure by 0.5 x pressure a day, fading by 0.5; dispute chance min(0.025, 0.002 C); proximity
  (0.35 a + 0.25 c + 0.30 e^(-Dcap/40) + 0.10 min(1, O/4)) for spec 04; caravan risk x (1 - 0.25 a); border project
  terms + 4 a), `BorderDay` (daily; only pairs with a relation; disputes only between AI factions not at war/truce/
  allied = incident `border_skirmish` + casus belli `border_dispute` for the victim, HostilityEvent kind
  `border_dispute`), `Traffic` (caravans + player crossings, 7-day mean, memory only). Server `core/TerritoryAdjacency`.
  Hooks: `TradeService.route/routeOf` via `TerritoryService.borderRoute`, `Projects.borderValue` + `ProjectDef.border`
  (trade_road, bridge_harbor, market_fair), `Events.contestedWith` (player event "A Line in the Grass" also on
  contested land). API `territoryAdjacency`, `territoryNeighbours`, `BorderDisputeEvent`; `/colonynations territory
  adjacency <faction>`; config `territory.adjacency`. Tests `AdjacencyTest` (15), `ProjectsTest` (+1), GameTest step 7.
  D-T11 readings, D-T12 defaults, R-T20..R-T22. Outposts (05) and religion (07) wait for their modules.
  Merged as PR #49 (merge 9e0ee7b, CI green first try).
- Territory Phase 5 (0.30.0-territory5), the last of spec 03: design section 11. Drive modifier
  `TerritoryInputs.driveModifier` = clamp(goal x traits x power, 0.7, 1.4): goal = 1 + 0.3 x (Goals `expansion`
  factor - 1), leader traits' `expansionDrive` (Ambitious +0.1, Cautious -0.1, in `tools/textgen/government.py`), power
  = hook `TerritoryInputs.balanceOfPower` (1 until spec 04 sets it). Founding reach = clamp(Goals.reach x tier
  `founding`, 0.4, 1.6) (`Founding.foundingReach`; tiers 1.25/1.0/0.8/0.75 in `expansion_drive/*.json`), scaling both
  `joinDistance` and `maxSettlements`. A COMPLETE `bridge_harbor` joint project gives both partners naval capacity
  (`TerritoryInputs.harbour`; R-T7 no MineColonies port building known). Config `territory.drive` (`goalWeight`,
  `modifierMin`, `modifierMax`, `harbourGivesNaval`, `tierFounding`). `CapitalPath` uses `LongFloatMap` and estimate
  `TerrainRules.minCost(roads)` (roads only if a side has roads). `TerritoryService.estimate` (public) is the
  unloaded-chunk sample path; `TerrainProbe.biomeTags(BiomeSource, RandomState, ...)`. Tests `DriveTest` (4),
  `TerritoryPerfTest` (20 factions/70 settlements benchmark printing `[perf]`; same borders at any slice size),
  `FactionSoakTest#twoHundredDaysWithAndWithoutTerritory` (wars 3 -> 5, D-T14), GameTest step 8 (vanilla overworld
  noise generator sample cost). Puretest must run from the repo (TestContent reads `src/main/resources` relative to
  the working directory; from elsewhere content is empty). D-T13, D-T14, R-T23, R-T24.
  Merged as PR #50 (merge 45dedb8). Its GameTest measured the vanilla noise generator at about 5.9 ms per unloaded-chunk
  estimate (design 11.7): one estimate cannot be split, so a slice took 12x its budget.
- Territory 5.1 (0.30.1-territory5.1), design section 11.8: `core/TerrainWorker` estimates unloaded chunks on one
  background daemon thread ("Colony Nations terrain", lowest priority). `TerritoryEngine.Sampler.defer(x, z)` (default
  false) hands a chunk over; `FieldJob.request(max, skip)` with a request cursor never hands one out twice; a slice
  with only deferred chunks left returns (`waits`). `TerritoryService.drainWorker` writes answers into the cache at the
  start of each territory tick (answers for chunks sampled meanwhile are dropped; failed ones are estimated on the
  server thread). 8 errors turn the thread off for the session (`forgetDeferred` hands chunks back). Config
  `territory.estimateThread` (default true). `runNow`/`stepOnce` stay synchronous. `NationsService.clear()` closes it.
  Generator thread safety is `UNVERIFIED` from source (R-T25); GameTest step 8 compares worker and server-thread
  estimates while both run. Unit test `deferredSamplesGiveTheSameBordersAndAreNeverAskedTwice`.
  Merged as PR #51 (merge 3af3997, CI green): server thread 8.29 us per unloaded chunk (was about 5,000), 400 of 400
  thread answers equal server-thread estimates (design 11.8). Spec 03 is complete.
- Balance of Power (spec 04) Phase 0 and 1 (0.31.0-power1): docs `mods-src/colonynations/docs/power/` (ground-truth,
  design, roadmap, risks-and-questions D-P1..D-P11, R-P1..R-P8). Pure package `power/`: `PowerSources` (inputs per
  pillar, latent/mobilized: levy, host, influence, trust, allies, population, territory, connectivity, funds, income,
  production, trade; host = `Wars.strength` x guard quality Q x war record R x naval 1.1), `PowerIndex` (norm 0-100
  with floor min(0, min), pillar 0.5 latent + 0.5 mobilized, BoP = weighted mean 0.40/0.25/0.35, rank, 30-day trend
  +-5), `PowerDay` (daily run; allies in two passes from partners' hard power), `PowerRecord` (`WorldState.power`,
  version 1; schema stays 2). Server `core/PowerService` after the government day: guard quality from real colonies
  (armour `ItemStackUtils.getArmorLevel`, weapon `Compatibility.getItemLevel`, primary skill by guard job id, count of
  11 military research effects; q = clamp(r / 1.80303, 0.5, 2), 0.5 with no guards), territory counts, providers
  registered through `INationsApi.registerPowerInput`; posts `PowerRankChangedEvent`. Data `bop_weights/` from
  `tools/textgen/power.py` (validator: treaty order Alliance > Defensive Pact > Non-Aggression > Trade). Panel:
  Statistics tab bars for own faction and Alliance partners only (config `power.alliesSeeExact`); nothing about other
  factions' power is sent. `/colonynations power [now|faction <id>]`. Tests `PowerIndexTest` (4), `PowerSourcesTest`
  (6, perf 1.648 ms per dawn for 60 factions), GameTest step 4c in `FactionPanelGameTests`. Nothing else reads the
  index yet; `TerritoryInputs.balanceOfPower` stays 1 until Phase 3.
  Merged as PR #52 (merge f8bedd8, CI green: 17/17 GameTests, 48 factions ranked in 2.46 ms).
- Balance of Power Phase 2 (0.32.0-power2, PR #53, merge a56b072, CI green): design sections 10 (perception) and 11 (threat), D-P12..D-P20,
  R-P9..R-P11. `power/perception` (`Intel` NONE/ENVOYS/TRADE/ALLIANCE from relation, trade_agreement, alliance or a
  spy registered through `registerIntelligenceSource`; bands 0.40/0.20/0.15/0.05; `Perception.estimate`: mid = true x
  (1 + bias) x (1 + band x u), range mid/(1+band)..mid/(1-band), u stable per observer/target/value/10-day report;
  bias Paranoid +0.20, Ambitious -0.15, AI only, not toward alliance/defensive-pact partners). `power/threat`
  (`Threat`: (0.30 PowerRatio + 0.25 Proximity + 0.20 Offense + 0.25 Intent)/sum; intent parts in design 11.2;
  levels 0.45/0.65, hysteresis 0.03; `ThreatDay` daily run after the Power Index, saves top 5 per observer, >= 0.40
  or level > 0 in `WorldState.threats`, record version 1, schema stays 2; no events on the first run). Data
  `threat_coefficients/`, `trait_modifiers/` (from `tools/textgen/power.py`). API `perceivedPower`, `threat`,
  `threats`, event `ThreatThresholdCrossedEvent`. Panel: estimates on met factions' Statistics tab (heard-of: nothing),
  threat list and ranking block on the own tab, faction list Power sort by BoP estimate (no exact strength leak).
  Commands `power threats <faction>`, `power perceive <observer> <target>`; config `power.threat`. Tests
  `PerceptionTest` (5), `ThreatTest` (7, perf 4.56-4.91 ms per dawn for 60 factions), GameTest step 4c bands.
  No AI behaviour reads threats yet.
- Balance of Power Phase 3a (0.33.0-power3a, PR #54, merge 20202a9, CI green): design section 12, D-P21..D-P25, R-P12..R-P14. Phase 3 split: 3a = choice,
  3b = effects. Pure `power/strategy` (`Strategy` 7 ids, `Strategies` math: score = W(gov) x M(traits) x fit, fits in
  design 12.2; `StrategyDay` daily run after `ThreatDay.runFull` (which now also returns all records and the World);
  `StrategyRecord` in `WorldState.strategies` keyed `observer|target`, plus `WorldState.strategiesDay` so the first
  run ever posts no events; schema stays 2). Pairs: threats of level >= 1 weigh all 7; non-threat neighbours
  (proximity >= 0.30) with superiority or distraction weigh only Opportunist/Hegemonic and need score 0.25. AI
  factions with a government only. Hysteresis: hold 30 days, sharp change 0.15, margin 1.10. Honour
  (`Wars.keepsWord`): no Bandwagon while allied/pacted with someone at war with the target; no Opportunist/Hegemonic
  toward a treaty partner. Data `strategy_weights/<gov>.json` (Historical Basis section 16 `basis-strategies`, sources
  B1-B18; every weight != 1 cites; Mining Free Town empty + `UNVERIFIED` note; no Buck-pass weights),
  `trait_modifiers/` gains `strategies` multipliers (10 traits), `threat_coefficients` gains `strategy` settings, all
  from `tools/textgen/power.py`; validator `strategy_checks`. API `strategy`, `strategies`, `strategiesToward`,
  `StrategyChangedEvent`. Panel block "How others respond to you" (strategy named from trade-agreement intel up).
  Commands `power strategies <faction>`, `power strategy <observer> <target>`. Config `power.strategies`.
  `StrategyTest` (9; 2.06 ms per dawn for 60 factions). Without territory, proximity <= 0.30 so no opportunities
  (R-P13).
- Balance of Power Phase 3b (0.34.0-power3b, PR #55, merge e624d13, CI green on the one re-run): design section 13, D-P26..D-P31, R-P15..R-P19. Pure
  `power/strategy/StrategyEffects` (static hooks; `enabled` is a volatile flag `PowerService.effects` sets each dawn
  from config `power.strategies` + `power.strategyEffects`; `NationsService.clear` resets it) and `Coalitions`.
  Hooks: `Wars.plan` + `warTerm` (Opportunist +10 x min(1, score), Hegemonic +8 x, Seclusion/Buck-pass -5,
  Bandwagon/Accommodate -15, power transition +5; `Plan.strategy`); `Wars.review` also weighs an
  Opportunist/Hegemonic target at Cold or Neutral standing (`effects.preyStanding`, D-P29); `Wars.factor` x
  `strengthFactor` (1 + 0.10 x armament); `WorldSim` defence need x `needFactor`; `Diplomacy.evaluate` and
  `AiDiplomacy.value` + `treatyValue` (security x shared threat; aligned; protector; opposed); `ThreatDay.facts`
  predatory intent (+0.3 / +0.1 each, max 0.2; player observers need trade intel; "others" never counts the
  observer); `Strategies.multiplier` x goal multipliers (`strategy.goals`). `StrategyEffects.day` each dawn: stance
  in `GovState.stance` (armament, legitimacy -5 while bandwagoning, stability -3 x armament while upkeep is unpaid;
  added in `GovStats.target`), upkeep 0.2 x armament x settlements via `Treasury.spend`, tribute min(20, 5% funds)
  every 30 days to AI lords only (`GovState.tributeDay`; R-P15), "Common enemy" opinion modifier (to 20 x shared
  threat, 0.5 a day). Money and opinion move once per day (`WorldState.effectsDay`), so `power now` charges nothing
  twice. `TerritoryInputs.balanceOfPower` = immutable drives map (0.8..1.2). Coalitions: Balance toward one target
  + connected by alliance/defensive pact (`StrategyDay.BINDING`), >= 2 members, id kept while a member is shared;
  `WorldState.coalitions`, `coalitionsDay`; `CoalitionFormedEvent` only on FORMED and not on the first run. All
  sizes in `threat_coefficients/default.json` `effects` (from `tools/textgen/power.py`), game balance. API
  `coalitions()`, `strategyStance(id)`. Commands `power coalitions`, stance line in `power strategies <faction>`.
  Panel: coalition rows against the own faction (met members only). `StrategyEffectsTest` (10); GameTest step 4c
  checks the effects ran on the real server. Not built: tribute/vassal treaties (3c), extra guards in real colonies
  (R-P16). `FactionSoakTest` still does not run the power pipeline (Phase 4).
- 0.34.1-power3b.1 (PR #56, merge dd8a96c): `PowerService` spreads the dawn run over the three ticks after the dawn tick (stage 1
  index, 2 threats, 3 strategies + effects + coalitions; `PowerService.tick()` is called before the clock advances;
  `computeNow` still runs everything at once and cancels a pending run; `pending()` for tests). GameTest time limits
  (territory slice p95, events soak day and tick cost) are multiplied by `gametest/RunnerSpeed.factor` (1 to 3, from a
  fixed calibration workload against a reference CI runner; never tightens a limit): see
  `docs/claude/ci-and-testing.md` "Time limits and runner speed".
- Balance of Power Phase 3c (0.35.0-power3c, PR #57): design section 14, D-P32..D-P39, R-P20..R-P22 (R-P15 resolved
  for treaties), Historical Basis section 17. Pure `diplomacy/Subordination` (volatile `enabled` = `power.enabled` and
  config `power.vassals`, set by `DiplomacyService.onNewDay` after treaties expire; `NationsService.clear` resets it).
  Data from `tools/textgen/content.py` `TREATIES` (schema `treaty.schema.json`, validator checks): `tribute_treaty`
  (any standing, 120 days, 5% of funds max 20 every 30 days; values lord +10, payer -8, +24 while the payer
  bandwagons) and `vassal_treaty` (permanent, includes alliance/open borders/trade/non-aggression/defensive
  pact/tribute, `proposable` false, 10% max 40, `revoltRatio` 0.9, `maxPerLord` 4); new `TreatyDef` fields. Lord =
  `Subordination.stronger` (higher BoP at signing, else `Wars.strength`, tie lower id) in `Treaty.lord`.
  `Subordination.value` added in `Diplomacy.evaluate` and `AiDiplomacy.value`; embargo and `allowedTreaties` do not
  stop submission (D-P35); the vassal treaty is refused `NOT_OFFERED`; AI puts tribute forward only when the weaker
  side bandwagons toward the stronger (`AiDiplomacy.tributeFits`, D-P39). `Subordination.day`: withdraw when off or a
  side ended; an AI vassal at >= 0.9 x its lord's BoP revolts unless `Wars.keepsWord` (break penalties, lord gains
  `broken_treaty`); payment every 30 days via `Treasury.spend`: AI lord `Treasury.income`, player lord
  `GovState.tributeDue` -> PAY caravan with ransoms (`GovernmentService.deliverRansoms`), player payer from its
  abstract treasury (R-P20); 3b's standing tribute skips a lord paid by treaty. War (`tools/textgen/war.py`): goals
  `vassalization`/`release_vassal` and their terms available; `Wars.goalsFor` (any or no casus belli), `Wars.check`
  "vassal" (no war between lord and vassal), `Wars.submissionRefused` ("vassal_player": an AI never vassalizes a
  player's faction, D-P37; "vassal_goal": attacker is a vassal, target already serves it, 4 vassals, AI attacker not
  Hegemonic), `Wars.applyTerm` -> `Subordination.submit` (first withdraws the vassal's own treaties of submission,
  D-P36) or `release`; the Hegemon's ultimatum now demands `vassal_treaty` (tribute when off; unit test renamed
  `aHegemonPressesANeutralNeighbourIntoSubmission`). `bop_weights` vassal 1.0, tribute 0.2; intelligence alliance /
  trade; `StrategyDay.BINDING` and `Perception.ALLIED` include the vassal treaty. `AiDiplomacy.decide` never breaks a
  treaty for a faction that keeps its word. Save `Treaty.lord`, `Treaty.paidDay`, `GovState.tributeDue` (schema stays
  2). Line in `power strategies <faction>`, panel treaty list shows who pays, composer tribute lines.
  `SubordinationTest` (7), 476 unit tests. GameTest `PowerStrategyGameTests` (batch `colonynations_power`, X 72000):
  spec 04's two strategy tests on the real server, then tribute, vassalage and a revolt; GameTest hook
  `PowerService.testProximity` pins proximity 0.7 for its pairs.
  Merged as PR #57 (merge d4b0eaa, 2026-12-07 ~00:05 UTC, CI green: the GameTest's weak faction had BoP 1.42 against
  53.38, threat 0.864, chose Bandwagon).
- Balance of Power Phase 4 (soak plus D-P40, PR #58, 0.36.0-power4): design section 15, R-P23..R-P25, one question
  for Scott (should a runaway leader draw balancing regardless of distance and intent), answered by D-P40 (below).
  The first run changed only `FactionSoakTest`: new overload `run(seed, days, events,
  forcedWars, territory, power, headStart)`; `power` runs at the end of each day `PowerDay.run`, `ThreatDay.runFull`,
  `StrategyDay.run`, `StrategyEffects.day` + drives into `TerritoryInputs.balanceOfPower`, `Coalitions.run` (as
  `PowerService` after the government day) and `Subordination.day` right after `AiDiplomacy.day` (as
  `DiplomacyService.onNewDay`); `headStart` = faction index given 2,000 emeralds (`Treasury.income`) and 60 more
  people in its capital on day 0 (soak choices). Old overloads unchanged (power off, no head start); static hooks
  reset in a `finally`. Stand-ins: territory chunk counts from the soak's engine; proximity `BorderEffects.proximity`
  with the day's adjacency, capital term = straight capital distance in chunks x `TerrainRules.minCost()` within 80
  chunks (server: `CapitalPath`); outposts 0; q = 1; no spies. Test `twoHundredDaysBalanceOfPowerWithAHeadStart` (3
  seeds x 200 days x 10 AI factions, territory on): merchant republic (index 5, x 0 z 3000, `low_trade`) ahead
  without and with the pipeline, then the sultanate (index 4, x 0 z 0, its neighbour) with; asserts off records
  nothing, on ran, worst BoP day after day 1 < 50 ms (soak choice), BoP within 0..100 and not NaN. Local run
  2026-12-07: merchant republic BoP day 1 87.92-92.96 vs at most 63.73, first 301 of 600 days, rank 3/2/4 on day 200;
  threat from it at most 0.4542 (proximity 0.0, intent <= 0.2079): no coalition or Balance against it, only 31
  days of Seclusion; 8 coalitions, all against others. Sultanate: threat up to 0.6782, 9 observers threatened at
  once, Balance 680 strategy-days in seed 1, 2 coalitions (2 members, 20 coalition-days) in seed 1 only, first on day
  200 in all 3 seeds. No Bandwagon anywhere, so no tribute/vassal treaty, no revolt. Pipeline off/on: wars declared
  4/2, battles 13/0, treaties 109/115, hostile pairs on day 200 4/2. Pipeline cost 676.38 ms over 600 days (merchant
  runs), worst day after day 1 14.69 ms (sultanate seed 1). No tuning change in that run (design 15.6).
- D-P40 (Scott, decision card 2026-12-07 00:29:50Z, "Add a runaway-leader rule"; also in PR #58, version 0.36.0-power4):
  design 12.6. The faction an AI observer estimates strongest is a runaway leader at R = clamp((perceived / rival -
  1.5) / (2.5 - 1.5)), rival = max(next-highest perceived BoP it knows, its own BoP), only if it knows a third
  faction; Balance fit toward a threat max(T, R) x ..., toward a non-threat R x ...; such a pair needs score >= 0.25;
  partners include a contact that also sees B as runaway; a player can be the leader; `StrategyRecord.runaway` saved;
  command label "a runaway leader"; `strategy.runawayFrom` 0 switches it off. Shared threat (13.3) also counts two
  factions balancing the same runaway leader. Coalition-treaty relief (a reading of spec 04 section 4, flagged to
  Scott, may be reversed): factions that both Balance toward the same third faction need one standing tier less for
  a defensive pact or alliance (`effects.coalition.relief`; `ProposalEvaluator.required`); prerequisites still
  apply; player proposals get none. Soak after (design 15.7): merchant republic Balance 0 -> 283 strategy-days, still
  no coalition (its lead fades before the non-aggression then defensive pact ladder); sultanate coalition-days 20 ->
  77, most members 2 -> 3. Historical Basis section 16 subsection "Balancing a runaway leader (D-P40)" (B19 Crowe
  1907, B20 Lesaffer 2014; thresholds, third faction and relief are game balance). PR #58 merged 2026-12-07
  (479fa32); spec 04 is complete.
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
- Versioning (agreed with the Capitals and Religion threads, 2026-12-07): from now on no thread reserves version
  numbers; each PR takes the next free minor on `main` when it merges `main` before its final CI.
- Thread split (Scott, 2026-12-07 02:14, 02:16 and 02:37 UTC): spec 06 (Emerald Economy) runs in its own cloud thread "Build
  Emerald Economy faction module" (branch `claude/project-thread-o6p7lf`, package `com.aexm.colonynations.economy`);
  spec 07 (Religion) in "Build Religion faction module" (branch `claude/project-thread-f56kkx`, package
  `com.aexm.colonynations.religion`); spec 08 (Capital Settlements) in "Build Capital Settlements faction module".
  This thread ("Build faction government modules") does spec 05 only. Outposts touch points for spec 08:
  `Factions.nextCapital` (two passes, D-O19) and the shared peace term `cede_settlement` (outposts design 10.4, 10.6).
  Agreed between threads: Historical Basis sections 18 Outposts, 19 Emerald Economy, 20 Religion, 21 Capitals (in
  `docs/government/historical-basis.md`); Phase 0 PRs are docs only with no version bump; for code PRs whoever merges
  second rebases on main and takes the next free minor; shared files are edited additively only; each thread edits
  only its own rows in shared docs; ask the owning thread before changing a signature (Outposts calls
  `Treasury.funds(state, n, day)` and `Treasury.spend(state, n, cost, day)`; spec 06 keeps both).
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
- Emerald Economy (spec 06) Phase 3a (0.85.0-economy2b, same PR as 2b, design 20.6): `economy/citizen/Purchasing`; each
  dawn `MarketDay` sets a simulated town's purchasing power (food, goods and luxury output per person over the needs
  basket at its dawn prices, D-E23) and morale term 10 x h, which `WorldSim` adds; sharing formula ready for 3b.
  `FactionSoakTest` runs the economy dawn (exchange modes, prices) as the server does. R-E24. Next: 3b, citizen trade.
- Emerald Economy (spec 06) Phase 3b (0.88.0-economy3b, design 20.7): ledger accounts HOUSEHOLD (`h:<sid>|<citizen>`) and
  PAYROLL (`p:<sid>`) in `MoneySupply.total`; `EconomyRecord.households/payroll/citizens/paydays`;
  `core/CitizenTradeService.tick` (after `EconomyService.tick`) runs `CitizenTrade.due` batches (8 adults, L slots a
  minute, per-settlement phase), stalls = `BuildingMarket.getContainers` racks in loaded chunks, seller = payroll
  (player town) or purse (AI town); `colonynations_economy` happiness once a minute; tags `colonynations:clothing`,
  `colonynations:luxury` from `tools/textgen/economy.py`. GameTest TradeGameTests stage 6c `citizenTrade`.
- Emerald Economy (spec 06) Phase 4a part 1 (0.90.0-economy4a1, design 20.8): pure `economy/tax/Taxes.dawn` runs in
  `EconomyService.onNewDay` after `MarketDay` (and in `FactionSoakTest`); AI factions only, capital neither taxed nor
  paid; categories TAX, WAGES, MINTED; `price_rules` fields taxCoin, wagePerWorker, unpaidWagesStability,
  mintPerOreUnit, mintCap, mintBufferDays; institutions `mint` and `mine_wages` are mechanics (audit 68/2);
  `-Dcolonynations.taxesOff=true` turns the step off. Kind and labour taxes wait for 4b (D-E27).
- Emerald Economy (spec 06) Phase 4a part 2 (0.93.0-economy4b2, PR #112, design 20.9): `Taxes.playerColonies` taxes each citizen's
  wage of yesterday (`CitizenTrade.State.wage`, `incomeDay`) from the household to the faction (a payout delivered as
  emeralds), rate `Taxes.playerRate` = taxCoin x tax policy x (1 + the capital Treasury's `tax`) x coin share; `Taxes.playerTaxes`
  false while War 'N Taxes is loaded (D-E7). Pure `economy/mint/CoinMint` (per item = mintPerOreUnit x item value / ore
  unit value; tag `colonynations:mint_ore` = raw iron and raw copper valued as their ingots; whole items while they fit
  the day's cap); `EconomyService.mint` (Treasury page button `gov:treasury_mint`; lang `colonynations.economy.mint.*`);
  `Taxes.mintCap` = (rules.mintCap + capital `mintCap`) x 2 with the `mint` institution. Capitals OK'd the reworded
  `colonynations.capital.huts.tax` line. GameTest TradeGameTests stage 8e.
- Emerald Economy Phase 4a part 3 (0.93.0-economy4b2, design 20.10): `TradeService.personRefusal` (in-person selling
  needs Friendly+, `Market.Refusal.NOT_FRIENDLY`; `foreignCitizenTrade` false refuses all in-person trade), `Market.Terms.trade`
  (`unitSell` x (1 + trade), the town's purse pays), `MarketDay.damp` (capital `priceDrift`). Capitals OK'd the reworded
  `colonynations.capital.huts.trade` line. GameTest TradeGameTests stage 5b.
- Emerald Economy Phase 4b part 1 (0.93.0-economy4b2, design 20.11): pure `economy/geo/EmeraldCountry` (set, richness,
  mining at dawn before taxes, booked `mined`), server `core/EmeraldCountryService` (scan once per start: tag + ore
  features via `Biome#getGenerationSettings().features()` incl. nested + config; samples 9 chunks a tick at y 256 via
  the biome source; `EconomyRecord.emeraldSet` fingerprint resamples), `Settlement.emeraldRichness` (-1 = unsampled),
  `price_rules.emeraldsPerMineLevel` 0.10, config `economy.geography.mining`/`extraBiomes`, biome tag generated by
  `tools/textgen/economy.py` (Terralith entries `required: false`). GameTest `EconomyGameTests.emeraldCountryIsReadWithoutLoadingChunks`.
- Emerald Economy Phase 4b part 2 (0.93.0-economy4b2, design 20.12): `EconomySettings.legacyPurseIncome` default false
  (`Market.purse` refills only when `purseRefill()`), `MoneyLedger.attrition` (0.002/day of AI town purses + households,
  booked destroyed `attrition`), `Taxes.townLine` (each town purse pays its line to the faction; economy off =
  `Treasury.income`), used by `Sultanate.day` (jizya) and `Institutions` (metics). `SultanateTest` runs with the economy
  off. `FactionSoakTest.twoHundredDaysWithAndWithoutThePurseRefill` prints `[refill-soak]`.
- Emerald Economy Phase 4b part 3 (0.95.0-economy4b4, PR #115, after Capitals PR #113 (0.94.0, merge 446b23b), design 20.13): pure `economy/geo/EmeraldPolitics`
  (Mineral Wealth x(1 + 0.5 R_near), R_near on a 4-chunk grid within 24 chunks stored in `EconomyRecord.near`;
  `contestedBonus` +2 to `Wars.Plan.emerald` for `Cession.cedes` goals when the target holds richness > 0 and the
  attacker none; emerald-poor = 30-day income < upkeep (`EconomyRecord.poor`): `propose_trade` x1.25, `raid` x1.15,
  conquest V x1.15, `AiDiplomacy.tributeFits` asks tribute as the stronger side). Hooks `Goals.goalHook`/`actionHook`
  (default 1; `Goals.resetHooks()`), set by `EmeraldCountryService.hook`; config `economy.geography.politics`.
  `Wars.Plan` has a new component `emerald` before `score`. `FactionSoakTest.twoHundredDaysWithAndWithoutEmeraldPolitics`.
- Emerald Economy Phase 4b part 4 (same version, design 20.14): `territory/Adjacency.Counts` has a 4th component
  `emerald` (emerald-country chunk sides of shared border edges; the 3-arg constructor stays; `Counts.plus`), counted
  only while `Adjacency.emerald(test)` is set (unknown chunks queued, `drainUnknownEmerald`); `BorderEffects.pressure`
  = min(1, base + `emeraldWeight` x emerald / (2 border)), `emeraldWeight` 0 unless the economy sets it (config
  `economy.geography.borderWeight` 0.25). `EmeraldCountryService.borders` samples 9 queued chunks a tick.
  `TerritoryGameTests` adjacency check compares the three territory counts only.
- Emerald Economy Phase 4b part 5 (0.98.0-economy4b5, design 20.15): pure `economy/tax/Storehouse.dawn` after `Taxes.dawn` (server
  `EconomyService.onNewDay`, `FactionSoakTest`): AI factions' non-capital ABSTRACT/REAL holdings (not outposts while
  `Outposts.settings.enabled()`) move min(stock, min(0.9, kind + labour) x output, room) per resource to the capital
  stock; kind = taxKind x pi x (1 - c) where the mode's `tax` has "kind", labour = labourShare x pi where it has
  "labour"; modes `rations`/`redistribution` with `storehouse` issue shortfalls (need x issueDays - stock, shared by
  need) and set `Settlement.economyMorale` = moraleWeight x h(adequacy, adequacyFloor). Goods only, no money.
  `price_rules` taxKind, labourShare, issueDays, adequacyFloor, adequacyFood/Goods/Luxury; config `economy.storehouse`;
  `Storehouse.active` (soak switch); `ration_economy` mechanic (audit 69/7/0/1). `StorehouseTest` (6), soak
  `twoHundredDaysWithAndWithoutTheStorehouse` prints `[storehouse-soak]`.
- Emerald Economy Phase 5 (0.99.0-economy5, design 20.16): pure `economy/market/PriceLevel` (weight, of, ratio, mean;
  measurement only), `PriceLevelTest` (3). `FactionSoakTest.economyTrace` prints `[economy-day]` rows; every run's
  `econ` map now has P (min, max, day 1/100/200, NaN days), "EconomyDay worst ms", "economy dawn worst ms", sources and
  sinks a day (early second half, last ten days), "created/destroyed day 100", "source <cat>", "sink <cat>"; with the
  trace, "treasury <gov>", "income a day <gov>", "price factor <res>", "at the floor <res>".
  `twoHundredDaysEconomySoak` (territory + power on, shipped valuation table) prints `[economy-soak]` and asserts D-E42.
  Spec 06 completion report: `docs/economy/completion-report.md`. R-E43 (P at the floor), R-E44 (treasuries no attrition).
- Religion (spec 07) Phase 0 (docs only, version unchanged; cloud thread "Build Religion faction module", branch
  `claude/project-thread-f56kkx`): `mods-src/colonynations/docs/religion/` (ground-truth: MineColonies has no religious
  hut or job, no API for a new citizen activity, jar style packs cannot add to other packs; design with conversion,
  devotion, Stability, custom, friction formulas and worked examples; roadmap 0, 1, 2a, 2b, 3, 4, 5a, 5b; risks
  R-R1..R-R21, decisions D-R1..D-R22) and Historical Basis section 20 in its own file `docs/religion/historical-basis.md`
  (nine traditions, F1-F246; stub `basis-religion` in the government file). Sources corrected the spec: Clan Chiefdom is
  Latin Christianity (Gaelic Irish church), Jarldom's period spans the conversion (c. 995-1000), Inca is an ethnic core
  with an imposed state cult, Shogunate sent no missionaries, Ottoman Islam had no missionary office (dervishes as a
  reading), Mining Free Town had two confessions (Catholic, Utraquist). Open for Scott: D-R1 (a Mixin so citizens walk
  to services; default no Mixin: clergy AI, MineColonies' pause, leisure controller).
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
- Religion D-R1 (Scott, decision card 2026-12-07 03:41 UTC, "Add one Mixin for services"): one Mixin into MineColonies'
  citizen AI so citizens walk to the temple at service and festival times; built in Phase 2b; with D-T1's two Xaero
  Mixins it is the third and last allowed without asking again.
- Religion Phase 2a part 1 (0.44.0-religion2a; religion design section 13): temple hut `colonynations:blockhuttemple`,
  building `colonynations:cn_temple` (`clergy/BuildingTemple`, max level 5, own block-entity type), job
  `colonynations:clergy` (`JobClergy`, `EntityAIClergy`), worker module `ClergyModules.CLERGY_WORK` (key
  `colonynations_clergy_work`, built inside the building entry supplier so runtime ids match), workers 1,1,2,2,3.
  Pure `religion/Temples`; `ReligionDay.Temple` coverage (real: `ReligionService.temples`; simulated: building records
  `cn_temple`), state religion only (D-R26). 55 generated blueprints in five jar packs "Colony Nations Temples: <Theme>"
  (`tools/blueprints/gen_temples.py`, CI `--check`); D-R27 sizes/materials are game choices; R-R24 not seen in game.
  `TemplesTest` (4); GameTests temple hires clergy, 55 blueprints load. Spec 08's Great Temple extends `BuildingTemple`
  and reuses the clergy job.
- Religion Phase 2a part 2 (same build and PR #69; design section 14): AI towns plan `cn_temple`
  (`building_profiles/cn_temple.json` from `religion.py`, D-R30; `BuildPlanner` skips it unless `Temples.plannable`),
  build it from the temple packs (`Materializer.templeBlueprint`, used by `Construction` too) and staff it by
  MineColonies' auto-hiring. Titles via `Temples.clergyTitle` on the panel and in `religion town`; MineColonies' windows
  keep "Clergy" (D-R29). `gen_temples.py --check` only scans `temples_*` (Outposts owns `walls/`). Merged as PR #69
  (merge dbe21c1, CI green, 26/26 GameTests).
- Religion Phase 2b part 1 (0.49.0-religion2b1; religion design section 15): 25 customs (`customs/`, Rule 9, sourced
  F ids, pilgrimages wait for 5a) on a 120-day year (`religion.yearDays`); pure `religion/Customs` (calendar, m = 0.5 +
  D/100, paid shares, `Overlap` with festival_calendar/almonry/church_estates: larger applies, `townMods` read by
  `WorldSim`). `ReligionDay` for AI factions only (D-R32): money through `Treasury` under `Category.RELIGION` (sink
  `treasury`; `treasury_per_50` and `income_share` paid to town purses), `B_customs`, `GovState.religion` stability
  (share term + customs) and legitimacy. `CustomsTest` (9, money conserved). D-R31..D-R33, R-R27..R-R29. Next: part 2
  (D-R1 Mixin, happiness modifier, relief, leisure, `temple_exemption`, player factions, deadlock GameTest).
- Religion Phase 2b part 2 (0.52.0-religion2b2, PR #76 merged b06c3cd, CI green, 34/34 GameTests; religion design section 16): the D-R1 Mixin is built
  (`mixin/citizen/CitizenAIServiceMixin` on MineColonies' `CitizenAI` constructor and `calculateNextState()` RETURN;
  config `colonynations.citizen.mixins.json`, not required, marker `ServiceKeeper.Hooked`). Citizens chosen by
  `religion/Services` (pure) walk to the nearest temple or the Town Hall (`clergy/EntityAIService`) instead of work or
  idle during a custom's hours; `core/ServiceKeeper` (minute tick from `NationsService`) puts happiness modifier
  `colonynations_religion` (weight 2, factor 1 + 4 h, relief below 4 until 5, D-R34) on adherents. Player factions keep
  customs (D-R32 ended), purse customs unpaid for them (D-R35); no pause or leisure fallback, no benefit without the
  Mixin (D-R36). `temple_exemption` multiplies a Pharaonic town's levy by 1 - clergy/population. `ServicesTest` (6),
  GameTest `ServiceGameTests` (batch `colonynations_service`, X 286000 Z 50000). R-R30 (MineColonies update risk), R-R31.
  R-R32: a 10-hour festival keeps adherents at the service nearly all day; GameTests that wait on real workers over a day
  pin their colony to no services (`ServiceKeeper.testToday = Map.of(id, Services.Today.NONE)`, null at the end).
- Religion Phase 3 (0.61.0-religion3; religion design section 17): pure `religion/Spread` (p = min(1, base x K x
  (1 - d/100) x C x H x P); K = share x u + border pull, max over foreign factions of 0.5 u sigma e^(-dist/300) within
  `conversionBorderRadius` 600 or across a shared Territory border; policy table design 17.1; one draw over all targets),
  simulated towns by stochastic rounding (converts join at 30), migrants via one line in `faction/Network.migrate`
  (weighted draw). Real citizens (`ReligionDay.convertReal`): free adults with a faith older than today; share weighs town
  1, spouse 3 (`ICitizenData#getPartner`), coworkers 1 (same `getWorkBuilding` position). Config `religion.conversion`,
  `conversionBase` 0.01, `conversionBorderRadius`, `conversionBorderDecay`; `Town.converts` saved. `ConversionTest` (8),
  GameTest `ConversionGameTests` (batch `colonynations_conversion`, X 289000 Z 50000). D-R37, R-R33..R-R36.
- Religion Phase 4a (0.63.0-religion4a; religion design section 18): pure `religion/Missions` (rows by government, ethnic
  never, apostles universalizing only; temple slots; 17 refusals with lang `colonynations.religion.mission.fail.<id>`;
  mission 5 Influence, 30 days, K_m = 1 - 0.5^n; congregation 20 Influence + 10 emeralds, K_g 0.5, needs 10%; channels
  join the pull; a missionary out lowers its temple's coverage; AI review once a day when goal weight x free slots > 1
  within 600 blocks). Saved `ReligionRecord.missions`, `congregations`, `nextId`, `missionsDay`. `ConversionEvent` via
  `Spread.Veto` (per real citizen, per simulated town and day), `CongregationFoundedEvent`. Config `religion.missions*`,
  `congregation*`, `missionReviewDays`, `missionRadius`; admin `religion missions|mission|congregation`. `MissionsTest`
  (10), GameTests `MissionGameTests` (batch `colonynations_mission`, X 292000). D-R38, R-R37..R-R40.
- Religion Phase 4b (0.68.0-religion4b; religion design section 19): pure `religion/Conquests` (taken settlements by
  occupation and cession in `ReligionRecord.conquests`; the occupier's religion and policy decide conversions there;
  `conquest_conversion` 4.0 for 100 days then 2.0, `incorporation` 1.5; risings 0.002 x minority, Stability -5, stop below
  20%; `communal_autonomy` devotion for protected communities >= 10%) and `religion/ReligionPolicies` (allowed per
  government, 25 Influence, `Policies.approval(.., "religion_policy")`, half back + 10-day cooldown on rejection, reset on
  a reform). Occupied towns count as the sender's own for missions. Both institutions `mechanic`. Config
  `religion.conquest`, `conquestDays`, `policyChangeInfluence`; admin `religion conquests|policy`. `ConquestTest` (10).
  D-R39, R-R41..R-R43. Next: 5a.
- Religion Phase 5a part 1 (0.72.0-religion5a; religion design section 20): pure `religion/FaithRelations` (Shared faith
  +10, Religious friction -8 f for pairs in contact by border or mission, pious leader -5 added, f in
  `ReligionRecord.friction` for `ThreatDay.facts`, intent.religion 0.10; treaty value +5 in `Diplomacy.evaluate` and
  `AiDiplomacy.value`; Goals `other_religion`; bloc provider `diplomacy.latent.ext_religious_bloc`; incidents -10 fading
  60 days, kept 120 days, `ReligiousIncidentEvent`). Config `religion.relations`; admin `religion relations`.
  `FrictionTest` (14). D-R40, R-R44..R-R46. Next: 5a part 2.
- Religion Phase 5a part 2 (0.72.0-religion5a; religion design section 21): pure `religion/HolyWars` (casus belli
  `holy_war` in `war.py`, no source; tradition data `holyWar` rows with basis: Latin monarchy, merchant_republic,
  ecclesiastical_principality, military_order_state; Islam sultanate needs `spiritual_seat`; needs a relation, a
  different state religion and an incident in 120 days (both ways) or 30% co-religionists in a target settlement; renewed
  daily, removed when the grounds lapse or the switch is off; run by `ReligionService` after the incidents) and
  `religion/StateReligions` (player reform: `Policies.approval(content, n, null)`, 60 Influence, half back and 30-day
  cooldown when turned down, 20-day transition with -20 in the religion Stability term, Legitimacy -10, policy reset,
  `chosen`; AI Jarldom conversion on the missions review day 0.02, x2 with a Latin mission or congregation). Faction
  history type `religion`. Config `religion.holyWar`, `reform`, `reformInfluence`, `jarldomConversion`; admin `religion
  holywar [<faction>]`, `religion reform <faction> [<tradition>]`. `HolyWarTest` (15; 60 factions 0.75-0.97 ms a day).
  D-R41, R-R45 closed, R-R47..R-R49. Next: 5a part 3 (pilgrimages: message Capitals first; Colony Relations IMC).
- Religion Phase 5a part 3 (0.72.0-religion5a; religion design section 22): pure `religion/Pilgrimages`: static registry
  `registerDestinations(id, Provider)` (`Provider.destinations(WorldState, tradition)` -> `Destination(settlementId,
  factionId, weight)`; agreed with Capitals, keep stable), own provider `colonynations:capital_temple` (capital's highest
  temple >= 3 from `ReligionRecord.Town.temple`, weight 1), a centre must be standing, held by the named faction of that
  state religion; published reach gates `Customs.kept` for customs of kind `pilgrimage` (pilgrimage, ise_pilgrimage,
  eleusis, hajj in `religion.py`, pause 0.02 hours 10); `State.pilgrimageTo` (highest weight, then nearest);
  `ReligionDay.Result.departures` -> news. Config `religion.pilgrimages`; admin `religion pilgrimages`. `PilgrimageTest`
  (9), `CustomsTest` 29 customs. D-R42, R-R50..R-R51.
- Religion 5a part 4 (design 23; same PR): IMC to Colony Relations 0.6.0-faith from `integration/FaithLink`
  (`citizen_faith`, `faith_affinity`, `rite_officiant`); pure `religion/Rites`; tradition data `rites` with cited bases
  (validator + `TraditionsContentTest`, sources F1-F248). Any IMC receiver must use `getIMCStream(Predicate)`: the
  unfiltered stream removes other mods' messages (R-R52). D-R43, R-R53. Merged with PR #89 (fd88312).
- Religion 5b (0.76.0-religion5b; design 24-26): Town Hall Religion page = server rows in `core/ReligionViews` (prefix
  `rel`, dispatched in `DiplomacyService.view` before the diplomacy-off check like `gov`), client `ui/WindowReligion`
  (a `WindowNations`), bookmark `TownHallTabs.REL_TAB_ID` while `NationsConfig.religion()`. Long rows: send one
  translatable row and let `WindowNations.fit` continue it (never `getString()` a translatable on the server). Temple
  tab = `clergy/TempleInfoModule` (no NBT; rows from `core/TempleViews` in `serializeToView`, codec
  `NationsViewPayload.Row.CODEC`) + `ui/TempleInfoModuleView` + `ui/WindowTemple`; producer `ClergyModules.TEMPLE_INFO`
  after `CLERGY_WORK` (runtime ids must match on both sides). Mission/apostle labels use the tradition's own titles
  (`Missions.row(...).title`). `ReligionSoakTest` (200 days, 10 factions) prints `[soak] religion ...`; report
  `docs/religion/soak-report.md`. D-R44, D-R45, R-R54..R-R56. Map layer not built (optional in spec 07).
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
- The cloud project thread "Build faction government modules" works on Factions again (branch
  `claude/project-thread-y3grm8`). Never reuse `claude/project-thread-y09okx`.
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
- Realm Ledger (spec 09, `docs/specs/factions/09_Unified_Book_UI_Prompt.md`, received 2026-12-08; thread "Build Realm
  Ledger book UI", branch `claude/project-thread-5dwee4`). Spec 09 also owns the project-wide Single-Player
  Verification Audit rule (one player, offline world; timers in game ticks; settings per world; no online calls).
  Phase 0 (docs only, no version change): `mods-src/colonynations/docs/ledger/` ground-truth (BlockUI tag
  v1.21.1-1.0.212-snapshot, MineColonies 1.1.1420, NeoForge 371c514c8 = 21.1.238), design, single-player-audit
  (SP-1..SP-12, fixes S09-1..S09-9, change requests CR-* by owner), evidence appendices, risks-and-questions
  (D-L1..D-L14, R-L1..R-L17, Q-L1), roadmap (0, 1, 2, 3a, 3b, 3c, 4, 5, 6). Key facts: BlockUI throughout, Codex
  included (D-L1; neither Patchouli nor Modonomicon shows live data); MineColonies drops building actions beyond 15
  blocks (`IRangeRestrictedPacket.DEFAULT_RANGE`), so "Open hut window" only in range (D-L2); NeoForge SERVER configs
  are shared by all worlds unless `<world>/serverconfig/<file>` exists (D-L6 copies it on first in-game edit);
  modded HUD layers must hide themselves under F1/F3; sleep and `/time` change only the time of day, not game time;
  whether a paused integrated server answers packets is `UNVERIFIED` (R-L3). Module package
  `com.aexm.colonynations.ledger`, config section `ledger`, save `colonynations_ledger`. Q-L1 (slept night = a day?)
  is open for Scott; default no (elapsed game time).
- Realm Ledger Phase 1, the book shell (0.105.0-ledger1, provisional): as-built notes in ledger design section 10.
  `ledger/book` pure (`Chapter` 15 chapters with ribbon colour and phase label, `LinkId` `<chapter>/<page>[/<entity>]`,
  `History` 64 back/forward, `BookLayout` spread 392 x 243 while BlockUI's fit >= 1, else single 208 x 243),
  `ledger/data` (`LedgerMemory`, SavedData `colonynations_ledger` per player UUID, entry version 1), configs in their own
  files (D-L15: `colonynations-ledger-server.toml` `ledger.enabled/pauseWhileOpen/giveBook`,
  `colonynations-ledger-client.toml` `layout/animations`), packets `ledger_request`, `ledger_open` (sent before the
  window opens, R-L3), `ledger_save` (on close). The comma key (`key.colonynations.panel`, now "Realm Ledger") opens the
  book; with `ledger.enabled` false it opens the Faction panel as before (`WindowFactions.openFromLedger`, D-L14).
  Window `ledger/client/WindowLedger` (layouts `gui/ledger/book.xml`, `book_single.xml`; MineColonies textures by
  reference), `RibbonPane`, `PageTurnPane` (render time only), `LedgerScreen` (mouse 4/5). Item
  `colonynations:realm_ledger` given once at first faction membership (D-L16), recipe book + emerald, texture
  `tools/art/realm_ledger.py` (CI `--check`). Covers point at today's screens (D-L17). Lang from
  `tools/textgen/ledger.py`. Tests `BookTest` (7), `LedgerLayoutTest`, GameTest `LedgerGameTests` (batch
  `colonynations_ledger`). Owners' answers to the audit are in single-player-audit section 6; spec 10's screens are
  reserved in design section 4. In game: R-L3, GUI scales 1 to 4, R-L17.
- Realm Ledger Phase 2 (0.108.0-ledger2, provisional): as-built notes in ledger design section 11. API version 1 is
  pages only (D-L18): `LedgerApi.registerPage(PageDef(chapter, page, parent, module, provider))`, duplicate refused;
  `PageProvider.build(LedgerContext)` -> `PageSnapshot(title, blocks, status)` of `LedgerBlock` (Component, style
  plain/header/good/warn/muted, link or action + label); max 256 blocks, 32 KB (`LedgerPages.fit` trims). Packets
  `ledger_page_request(link, action)`, `ledger_page(link, found, page)`; `LedgerPages` rebuilds the one open page per
  player every 10 server ticks, sends on hash change, keeps an action's status 100 ticks (D-L20); stops on empty link,
  close, logout, server stop. Client `LedgerClient` caches 64 pages, remembers unknown links; paused = no updates, the
  page says so (D-L21). `ledger/pages/FactionPages` (module "factions"): today/cover, realm/cover + 5 tabs,
  diplomacy/cover + 6 per-faction pages (entity = faction id) from `FactionPanelService.detail/list` (discovery rule
  kept; tab buttons -> links, other buttons -> server actions) (D-L19). GameTest `LedgerPagesGameTests` (batch
  `colonynations_ledger`): server filtering after the codec, deep links, pin, trim, watch. R-L18 (rebuild cost).
  Spec 10's audit answers folded into single-player-audit section 6.
- Realm Ledger Phase 3a part 1 (0.109.0-ledger3a, provisional): ledger design section 12. `ledger/pages/TownHallPages`
  (module "townhall"): Government pages = the Town Hall Government bookmark through `DiplomacyService.view(player,
  colonyId, dim, "gov:<page>[:<entity>]")` on the faction's capital colony if the player manages it, else the first managed
  colony (D-L22); bookmark page buttons -> links (`linkFor`), other "gov:" buttons -> actions, non-"gov:" actions ignored.
  Also war/captives, settlements/outposts, economy/treasury, economy/markets. War cover = `Wars.wars` with enemy named only
  via `FactionDirectory.mayView`; Settlements cover = panel Settlements tab. GameTest `LedgerTownHallGameTests` (X 720000).
  PR #137 merged (0.109.0). Part 2 (0.110.0-ledger3a2, provisional): `settlements/capital` = panel tab `CoreViews.TAB`
  (panel "capital" buttons -> that link); SP-12 review: no op-only player control in these chapters (D-L24); hut window and
  Locate building moved to Phase 3c. PR #138 merged (0.110.0).
- Ledger Phase 3b (0.112.0-ledger3b, provisional; design 13): `ledger/pages/BookmarkPages` (module "bookmarks", route
  table `Route(chapter, page, request, entity)`): Faith = Religion bookmark ("rel:<page>", actions only
  `rel:setpolicy:`/`rel:convert:`), Economy cover (links) + Nations bookmark trade/projects pages (board, market,
  contracts, confirmcancel, pboard, pview, projects, pconfirmleave; "nation:<id>" -> diplomacy/talks; actions
  `TradeService.isAction || ProjectService.isAction`); buttons for pages the book lacks become plain text (D-L28).
  `ledger/pages/TerritoryPages`: map button = client action `LedgerBlock.TERRITORY_MAP` ("client:" prefix, D-L25,
  handled in `BookPages.fromSnapshot`), land per dimension, neighbours named only at insight MET (D-L27). IMC receiver
  `ledger/imc/LedgerImc` + pure `ImcContract` (method `ledger_register`, chapters logistics/people only, BiFunction
  provider with entity/action/day/faction, D-L26); Logistics/People local covers say installed-but-not-connected or not
  installed. `LedgerApi.removeForTest`. GameTest `LedgerChaptersGameTests` (X 728000), pure `ImcContractTest`.
- Ledger Phase 3b merged as PR #139 (0.112.0). Phase 3c part 1 (0.114.0-ledger3c, provisional; design 14, checklist
  `docs/ledger/migration.md`): `ledger/pages/TownHallLinks` maps a Town Hall request to its book page (gov ->
  TownHallPages, rel -> Faith, out -> settlements/outposts, trade/project actions -> economy, else Nations routes or
  diplomacy/cover) and `DiplomacyService.handle` (window path only, never the book's own `view()` calls) prepends a row
  "Open this page in the Realm Ledger" with action `book:<link>` while `ledger.enabled`; `WindowNations` closes and calls
  `LedgerClient.openAt(link)` (D-L29). Chapter hotkeys `key.colonynations.ledger.<chapter>` (15, unbound by default,
  `KeybindRegistry.UNBOUND` skipped by `internalConflicts`, D-L30). `ClientPayloads.onOpenFactionPanel` (Capitals "Show")
  opens diplomacy/faction or settlements in the book, falls back to the panel when off (D-L31). Realm/faction settlement
  rows link to `settlements/settlement/<id>` only when spec 10 registered that page (D-L32).
- Ledger Phase 3c part 1 merged as PR #142 (0.114.0). Part 2 (0.116.0-ledger3c2, provisional; design 15):
  `ledger/pages/HutPages` (module "huts", page `settlements/buildings[/<colony id>:<dimension>]`): own player colonies
  with `ACCESS_HUTS`, then each colony's buildings with a client action `client:hut:<colony>,<x>,<y>,<z>,<dim>` (pure
  `ledger/book/HutAction`, RANGE 15); no access and no colony give the same line. Client `ledger/client/HutClient`:
  "Open" within 15 blocks (closes the book, `IBuildingView#openGui(false)`), else "Locate" (MineColonies'
  `HighlightManager` + `TimedBoxRenderData` 60 s, a core-package class: R-L20; chat line with distance and direction).
  Links at the end of the Settlements cover and the capital page (`HutPages.withLink`). D-L33 (no layer over the book).
- Ledger Phase 3c part 2 merged as PR #143 (0.116.0). Phase 4 part 1 (0.119.0-ledger4a, provisional; design 16):
  Ledger clock `LedgerSavedData.ticks` (server ticks, saved `#ticks`; world keys start with `#`). Pure `ledger/track/`
  `Alert` (Critical/Decision/Info, lifetimes 1/2/3 days of 24,000 ticks, D-L34; args starting `#` are lang keys, D-L35),
  `Alerts` (per player, 64 max, refresh same message, group lines, dismissLine, mute per chapter), `Chronicle`
  (world-wide, `chronicleDays` default 120 then 30-day month counts, 4,000 max). `ledger/LedgerTracking` listens to
  Colony Nations' `api/event/*` (war, peace, treaties, met, government, leader, capital lost, founded, outpost
  captured, bankruptcy, state religion, incident); alerts only for player factions (owner + members). Pages
  `ledger/pages/TrackPages`: Today alert lines and latest entries, `chronicle/cover[/<chapter>]`, `settings/alerts`
  (server page, D-L36). Chronicle entries show only when the reader knows every faction named (D-L37). GameTest
  `LedgerTrackingGameTests`. R-L21: pause = no ticks is `UNVERIFIED`.
- Ledger Phase 4 part 1 merged as PR #145 (0.119.0). Part 2 (0.122.0-ledger4b, provisional; design 17):
  `ledger/pages/DecisionPages` (module "decisions"): queue of open diplomatic events (`WorldState.events`) and the
  pending government event, ordered by pure `ledger/track/Urgency` (D-L8); Today lists 5, page `today/decisions`;
  card `today/decision/<event id>` = Nations bookmark `event:<id>` through `BookmarkPages` (Choose = `evchoose:`,
  D-L38); government card = `government/events`. Critical alert -> `LedgerToastPayload` -> client `LedgerToast`
  (client option `toasts`; muted chapter: none; `LedgerTracking.toastsWanted` for tests). Chronicle `added` (saved
  `#added`) + `LedgerMemory.chronicleSeen` (saved `seen`): "since you last looked" (D-L39). GameTest
  `LedgerDecisionsGameTests`.
- Ledger Phase 4 part 2 merged as PR #149 (0.122.0). Part 3 (0.124.0-ledger4c, provisional; design 18): trackers.
  `LedgerApi.registerTracker(TrackerDef(kind, module, provider))` -> `TrackerSnapshot(label, progress, countdown,
  link)`, null = over (unpins). Kinds `event`, `govevent` (`DecisionPages`). Pins: pure `ledger/track/Trackers`
  (5 max, saved `pins`); actions `track:pin:<kind>:<entity>` / `track:unpin:` handled in `LedgerPages.build` for any
  page; Settings page `settings/trackers`. `LedgerTracking.sendTrackers` every 20 ticks -> `LedgerTrackersPayload`.
  Client `ledger/client/TrackerHud`: layer `colonynations:ledger_trackers` above boss_overlay, hidden F1/F3, drawn on
  top of chat/container screens with click-to-open; client options hudScale/hudOpacity/hudLeft/hudTop (D-L40).
  Per-chapter unread marks and cover status lines moved to Phase 5 (D-L41). Spec 10 may register siege trackers.
- Ledger Phase 4 part 3 merged as PR #151 (0.124.0, Phase 4 complete). Phase 5 part 1 (0.126.0-ledger5a, provisional;
  design 19): `ledger/pages/CodexPages` (module "codex"): `codex/cover`, `codex/governments`, `codex/government/<id>`,
  `codex/faiths`, `codex/faith/<id>`, built only from existing lang keys and data; sources = `basis` anchor (+ `<anchor>
  S<n>` per institution); no anchor = not shown (D-L42). `validate_data.py` `codex_checks`. GameTest
  `LedgerCodexGameTests` (Jarldom in three clicks). Merged as PR #153.
- Ledger Phase 5 part 2 (0.127.0-ledger5b, provisional; design 20): `ledger/book/SearchIndex` (pure: normalize,
  `toEntity`/`fromEntity`/`link`, prefix match per word, order by chapter, max 100, `byLetter`) and
  `ledger/pages/IndexPages` (module "index": `index/cover`, `index/letter/<a..z|0>`, `index/search/<words>`). Entries
  built per request for the reader: chapters, own faction and settlements, `FactionDirectory.visible` names, leader and
  settlements only at `Diplomacy.MET` (D-L44), Codex articles by id words (D-L43). Search box `find`/`findgo` in
  `book.xml` and `book_single.xml`; `WindowLedger` swallows keys while the box has focus (Enter searches). R-L24
  (cost, Phase 6). GameTest `LedgerIndexGameTests`. Merged as PR #154.
- Ledger Phase 5 part 3 (0.128.0-ledger5c, provisional; design 21, D-L45, R-L25): `ledger/track/Unread` (pure counts
  per chapter: alerts after `LedgerMemory.looked[chapter]`, muted 0, cap 99), markers saved as `looked`; set by
  `LedgerPages.left` when the book changes chapter, shows its own page, closes (`closed(ServerPlayer)`) or the player
  logs out. `LedgerTracking.unread`/`sendUnread` (`LedgerUnreadPayload`, on change, once a second); client contents
  "N new", ribbon dot + hover "(N new)", server cover status line `unread_since`. GameTest `LedgerUnreadGameTests`.
  Phase 5 complete. Merged as PR #156 (0.128.0).
- Ledger Phase 6 part 1 (0.130.0-ledger6a, provisional; design 22, R-L26): GameTest `LedgerPerfGameTests` (40 met
  factions; every page < 32 KB and < 50 ms x runner factor), `docs/ledger/ux-test-plan.md` (U1-U7 with GameTests and
  results), Diplomacy faction page links spec 10's `diplomacy/leader/<id>` when registered. Merged as PR #157 (8461ea8).
- Ledger Phase 6 part 2 (0.132.0-ledger6b, provisional; design 23, D-L46..D-L49, R-L28, R-L29): pure
  `ledger/book/BookAccess` (`TextSize` 0.6/0.7/0.85/1.0 with `linesPerRow`, `Palette` STANDARD or Okabe-Ito
  #0072B2/#D55E00, `mark` "+ "/"! ", `step`, `scrollTo`, `labelScale` floor 0.45; `BookAccessTest` 5); client options
  `ledger.textSize`, `ledger.palette` (Settings rows); `WindowLedger` Up/Down/Enter rows ("> " marker), Page Up/Down,
  Tab to the search box; XML `tooltip` on back/fwd/contents/find; `tools/l10n/ledger_text.py` (`pseudo <dir>` resource
  pack over en_us.json, `check` overflow estimate, a CI step; UNVERIFIED glyph widths). Results in `ux-test-plan.md`.
- Ledger Phase 6 part 3 (0.134.0-ledger6c, provisional; design 24, D-L50, D-L51, R-L30): `ledger/pages/WorldSettingsPages`
  (`settings/world`; every SERVER config of colonynations captured from ModConfigEvent; owner or op only; `ConfigValue.set`
  in memory, then `ModConfigSpec.save()` if `<world>/serverconfig/<file>` is in use, else TomlWriter REPLACE_ATOMIC to that
  copy; the shared `config/` file is never written), pure `ledger/book/SettingSteps` (`SettingStepsTest` 3), GameTest
  `LedgerWorldSettingsGameTests`. Scott's Q-L1 answer (2026-12-08, slept night = a day): pure `ledger/track/LedgerClock.step`
  moves the Ledger clock by the time of day's forward jump (`LedgerClockTest` 3); alerts expire every 20 server ticks.
  `docs/ledger/completion-report.md` maps spec 09's acceptance criteria. Next: Scott's in-game checks.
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
- Single-player mode for Factions core and specs 01-05 (0.136.0-singleplayer provisional; Scott approved the Realm
  Ledger audit's fixes 2026-12-08 17:35 UTC): `docs/factions/single-player.md`. Server config `factions.multiplayer`
  (default false; pure flag `Factions.multiplayer`) hides invite/accept/leave/stay, the Members tab and other members'
  colony ranks (the owner keeps ranks in FakePlayer-owned faction colonies, D-F1) and turns player-vs-player war off;
  events roll while any player is in the world and Delegation counts the owner present (SP-2); captures, conversations
  and a pending outpost "Abandon" are saved in `WorldState.pending` (`persist/PendingRecord`, SP-4, R-O68 resolved); a
  clock-driven new day runs as seven stages over ticks (`NationsService.stages`, `spreadNewDay`, `finishDawn` on
  commands/stop, GameTest `DawnGameTests`); the entering toast counts game ticks. A slept night is a day already (Q-L1).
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
