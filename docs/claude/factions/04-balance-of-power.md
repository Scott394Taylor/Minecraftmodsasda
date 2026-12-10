# Balance of Power (spec 04): as-built notes

Moved here word for word from `.claude/rules/factions.md` on 2026-12-10 so they are no longer attached to every
session that opens a Colony Nations file. Read this file before you change this module. Add new notes for this
module at the end of this file, oldest first, one bullet per phase or decision.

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
