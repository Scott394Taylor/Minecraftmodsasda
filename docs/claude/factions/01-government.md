# Government v2 (spec 01): as-built notes

Moved here word for word from `.claude/rules/factions.md` on 2026-12-10 so they are no longer attached to every
session that opens a Colony Nations file. Read this file before you change this module. Add new notes for this
module at the end of this file, oldest first, one bullet per phase or decision.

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
