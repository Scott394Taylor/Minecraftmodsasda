# Balance of Power (spec 04): risks, readings and open questions

## Open decisions of the spec (defaults kept, flagged)

- **D-P1 Pillar weights.** Default kept: 0.40 military, 0.25 diplomacy, 0.35 economics (`bop_weights/default.json`).
  The weights are divided by their sum, so a datapack may give any positive numbers.
- **D-P2 Exact BoP for allies.** Default kept: yes, while an Alliance treaty is in force (config
  `power.alliesSeeExact`, true). Other treaties (defensive pact, marriage alliance and so on) do not show numbers.
- **D-P3 Coalitions against a player faction.** Default kept: yes, under the same rules as against AI factions. Built
  in Phase 3b (design 13.9): AI factions that balance against a player's faction and are bound by alliances or
  defensive pacts form a coalition against it, and the player's Statistics tab lists it.

## Readings and game-balance choices (Phase 1)

- **D-P4 Latent share 0.5.** The spec says Walt's aggregate power "uses both" latent and mobilized values but gives no
  split. Chosen: each pillar is half latent, half mobilized (`latentShare`, data). Game balance, not a source.
- **D-P5 Population counts twice.** Population is the military pillar's latent input (the levy) and one of the
  economics pillar's latent inputs, as the spec lists it under both ("what the faction could field: population").
  A populous faction therefore gains in two pillars. Change by data if play shows it dominates.
- **D-P6 Who is compared.** Every faction that has not ended and holds a standing settlement, AI and player, is in
  the normalization, whether or not any player knows it. The spec says "normalized 0-100 across all known factions";
  reading: known to the world (the server), since a faction's own score must not change with who its viewer has met.
  What a player may *see* is filtered separately (D-P7).
- **D-P7 Foreign factions hidden in Phase 1.** The panel shows exact numbers for the player's own faction and allies
  (D-P2) and nothing about any other faction's power, not even an estimate, until Phase 2 builds intelligence levels
  and error bands. The GameTest checks the packet holds nothing for them.
- **D-P8 Guard quality bounds.** A real colony's guard quality q is clamped to 0.5..2, and a real colony with no
  guards counts 0.5 (it still has a host from its population and buildings, which the war system already fights
  with). The reference guard (iron armour, iron sword, level 20, no research) is 1. Game balance.
- **D-P9 Income until spec 06.** "Emerald income" is the change in `Treasury.funds` (treasury currency plus the
  capital's market purse) per day over the stored days (up to 30). It is 0 on a faction's first day and can be
  negative; the normalization floor then drops below 0 (design section 3). Spec 06 replaces it with real income.
  Retired by Emerald Economy Phase 1a (0.41.0-economy1a, docs/economy/design.md 2.8 and 20.1): income is read from
  the ledger's books; config `economy.ledgerIncome` off brings D-P9 back.
- **D-P10 Territory hook unchanged.** `TerritoryInputs.balanceOfPower` (spec 03 Phase 5) stays 1 in Phase 1, so
  borders do not move with this PR. Phase 3b sets it from the chosen strategies (design 13.6).
- **D-P11 Theory labels.** The spec marks buck-passing and power transition `UNVERIFIED`. Both were verified to the
  level of an encyclopedia article citing the original works (ground-truth section 3); the books themselves were not
  read. The design uses the terms with those citations and says so (R-P7).

## Readings and game-balance choices (Phase 2)

- **D-P12 Intelligence levels.** The spec names four levels (no contact, envoys exchanged, trade agreement, alliance or
  spy network). Readings: "no contact" = heard of but never met (no relation); "envoys" = a relation exists, which is
  how this mod records any meeting (envoy, visit, neighbours at founding); "trade agreement" and "alliance" = those
  treaties in force (`treatyIntelligence`, data; other treaties give envoys). No spy system exists in this mod, so
  "spy network" is an API hook (`registerIntelligenceSource`) for another mod or a later module (design 10.1).
- **D-P13 Bias sizes and scope.** Paranoid +0.20, Ambitious -0.15 (`trait_modifiers/`, data). Spec 04 asks to state
  the sizes; leader traits are fictional (spec 01 section 1.4), so the numbers are game design. Applied only to AI
  factions (a player reads the numbers themselves), never toward alliance or defensive-pact partners (the spec says
  "rivals"), summed and kept within +-0.5 (design 10.3).
- **D-P14 Noise and range.** The spec gives band sizes but not how an estimate is drawn. Chosen: the middle is the
  true value times (1 + band x u), u fixed per observer, target, value and 10-day report, and the shown range is
  mid / (1 + band) to mid / (1 - band), so it always holds the truth without bias and a player cannot average the
  noise away by watching daily (design 10.2). The 10-day report period is data (`revisionDays`). Game design.
- **D-P15 What an estimate shows.** Another faction's Statistics tab shows BoP and pillar estimates with their range
  and band; the trend word appears only from trade-agreement intelligence up (the trend compares a 30-day-old value,
  which envoys would not know). Heard-of factions still show nothing, as in Phase 1 (design 10.4).
- **D-P16 World ranking screen.** The Faction panel has five tab buttons and no room for a sixth, so the spec's "world
  ranking screen" is (a) the faction list's Power sort, now by BoP estimate, and (b) a ranking block of up to 20 rows on
  the own faction's Statistics tab, each with its range (design 10.4).
- **D-P17 Threat coefficients.** 0.30 power ratio, 0.25 proximity, 0.20 offense, 0.25 intent, divided by their sum
  (data). The Walt abstract quoted in ground-truth section 3 names the four sources but gives no weights, so the
  weights are game balance (R-P11).
  Offense = 0.9 x estimated mobilized military + 0.1 x outposts near the observer (spec 05, 0 until built); siege
  capacity is counted only through the war system's strength (labelled simplification, design 11.1).
- **D-P18 Who knows goals.** Intent counts the source's goals. AI factions know each other's goals; a player faction
  counts them only once a member has dealt with the source (insight Dealt, the level at which the Faction panel
  already shows goals, spec 02). Otherwise a player's threat list would reveal hidden goals (design 11.2).
- **D-P19 Levels, events, storage.** Significant from 0.45, severe from 0.65, left only 0.03 below (hysteresis).
  `ThreatThresholdCrossedEvent` fires for changes from the second daily run on, so loading an old world does not
  announce every existing threat at once. Saved per observer: top 5, every pair at 0.40 or more, every pair above low
  (361 of 1,202 pairs in the 60-faction test); the rest is recomputed each dawn (design 11.4, 11.5). Game balance.
- **D-P20 Proximity without territory.** With the territory module off, proximity is only its capital term,
  0.30 x exp(-d / 40), d the straight distance between capitals in chunks (0 across dimensions), so threats still fall
  with distance (design 11.1). A simplification of spec 03's figure.
- **D-P21 Which pairs get a strategy (reading).** Spec 04 section 3 lists strategies "toward a threat", but Opportunist
  and Hegemonic act on weaker or distracted neighbours, which are rarely threats. Reading: every significant or severe
  threat weighs all seven; a faction that is no threat but is a neighbour (proximity 0.30 or more) that the observer
  outweighs at least 1.5 times or that is distracted weighs only Opportunist and Hegemonic, and needs a score of 0.25
  (design 12.1). Only AI factions choose; a player decides for their own faction. Game design. Since D-P40 a runaway
  leader that is no threat weighs Balance as well, with the same minimum score (design 12.6).
- **D-P22 Who sees a stance.** The own faction's panel names another faction's strategy toward it from trade-agreement
  intelligence up, the level that already shows the trend (D-P15); below that it says only that a response was chosen
  (design 12.5). Game design.
- **D-P23 Fit formulas.** The spec names the strategies and what drives them, not how much. The fits (design 12.2:
  weakness from 3 times to 9 times the observer's power, superiority from 1.5 to 3 times, Balance 0.6 without
  partners, half weight for a low own BoP in Bandwagon) are game balance, data in `threat_coefficients/` `strategy`,
  to be tuned in Phase 4. Only "very weak states are more likely to bandwagon" comes from the theory (ground-truth 3).
- **D-P24 Trait multipliers.** Spec 04 3.1 names Militaristic, Honor-bound and leader traits shifting weights "within
  bounds" without sizes. Multipliers 1.2 to 1.5 (Cautious opportunist 0.8) and the leader bound 0.6 to 1.6 are game
  design (design 12.3), data in `trait_modifiers/`.
- **D-P25 Seeking a protector.** Spec 04 lists "seek protector" under Balance for a weak faction. Balance chosen while
  the observer is weak (weakness above 0, the target over 3 times as strong) is that case: shown as "seeking a protector
  against you" and flagged `protector` in the record. Phase 3b: a protector seeker arms half as much and values a
  security treaty with any faction at least as strong as itself more (design 13.3, 13.4); the AI's ordinary treaty
  rounds then propose it. Nothing forces a pact.

## Readings and game-balance choices (Phase 3b)

- **D-P26 Goals as strategy drivers.** Spec 04 section 3 lists "Raiding goal" under Opportunist and "the Hegemony
  goal" under Hegemonic. Built as multipliers on M: primary goal x 1.3, secondary goal x 1.15 (design 12.3). The
  sizes are game design, data in `threat_coefficients/` `strategy.goals`.
- **D-P27 Effect sizes.** The spec gives the direction of every effect (section 4) and that each strategy has a cost
  (Rule 9), not how much. Every size in design section 13 (war term 10 / 8 / -5 / -15, transition 5, treaty factors,
  "Common enemy" 20 at 0.5 a day, strength +10%, defence need +100%, upkeep 0.2 emeralds per settlement, Legitimacy -5,
  tribute 5% of funds up to 20 every 30 days, drive 0.8 to 1.2, predatory intent 0.3 and 0.1) is game balance, data in
  `threat_coefficients/` `effects`, to be tuned in Phase 4. No historical claim is made by any of them.
- **D-P28 "Opportunity term" (reading).** Spec 04 section 4 says strategies feed "the strength-gap term and
  opportunity term" of spec 01's war formula. Spec 01's formula as built (government design 18.4) has a strength-gap
  term G and no term named opportunity. Reading: G stays as it is, and the opportunity term is the new strategy term S
  for Opportunist and Hegemonic, whose score already measures superiority, distraction and proximity (design 13.2).
- **D-P29 Preying on neutral neighbours.** The war review looked only at Unfriendly and Hostile rivals. An Opportunist
  "attacks or pressures a weakening or distracted neighbor" and a Hegemon "demands vassalage or tribute from weaker
  neighbors" (spec 04 section 3), which says nothing of standing. Built: such a target is also reviewed at Cold or
  Neutral standing (`effects.preyStanding`), never at Cordial or better; the declaration threshold, the casus belli
  rules, honour and treaty penalties are unchanged, and a far weaker target yields to the ultimatum instead of
  fighting. This can raise the number of wars and ultimatums (R-P17). Set `preyStanding` to `unfriendly` to undo it.
- **D-P30 What a coalition is (reading).** The spec names coalitions and the event without defining them. Built: the
  factions following Balance toward one target, connected by alliances and defensive pacts among themselves, at least
  2 (design 13.9). A coalition adds no rule; it names what the treaties already do. Balancers without such a treaty
  are not a coalition, however many they are.
- **D-P31 Tribute and vassalage split off.** Spec 04 lists "tribute, vassal treaty, favorable trade" under Bandwagon
  and "vassalage or tribute" under Hegemonic. Phase 3b builds the standing tribute payment between AI factions and the
  ultimatum for tribute; the tribute treaty and the vassal treaty (peace term `vassal_treaty`, war goals
  `vassalization` and `release_vassal`, still unavailable) are Phase 3c, because they need new treaty types, their
  breaking rules and UI. Built in Phase 3c (design section 14, D-P32 to D-P39).

## Readings and game-balance choices (Phase 3c)

- **D-P32 Who is lord.** Spec 04 lists "tribute, vassal treaty" under Bandwagon but does not say who is lord in a
  tribute treaty. Chosen: the stronger side by Balance of Power on the day of signing (the war system's strength when
  either side has no Power Index record; a tie goes to the lower id), fixed for the treaty's life (design 14.1). Game
  design.
- **D-P33 Sizes.** The spec gives none. Tribute treaty: 5% of the payer's funds, at most 20 emeralds, every 30 days,
  for 120 days. Vassal treaty: 10%, at most 40, every 30 days, permanent. Revolt at 0.9 of the lord's BoP; at most 4
  vassals per lord; treaty values lord +10, payer -8, a payer that bandwagons with the lord +24 more. All game
  balance, data in `treaties/` (generated by `tools/textgen/content.py`), to be tuned in Phase 4 (R-P22). None of them
  is a historical claim (Historical Basis section 17).
- **D-P34 What the vassal treaty is.** It includes alliance, open borders, trade agreement, non-aggression, defensive
  pact and tribute. It comes only through the war goal `vassalization` (peace term `vassal_treaty`) or an ultimatum
  for it, and is never proposed at the table (`proposable` false; reason "not offered") (design 14, 14.4).
- **D-P35 Embargoes and government treaty lists.** Treaties of submission ignore an embargo and a government's
  `allowedTreaties` list: they are no trade, and every government could submit (design 14.2). Reading.
- **D-P36 No vassal chains.** Becoming a vassal ends, without penalty, every treaty of submission the faction holds
  as lord or as payer, and a vassal may not fight for vassals of its own; a lord holds at most 4 vassals (design
  14.4). Game design.
- **D-P37 Vassalage and players.** An AI faction never makes a player's faction its vassal: spec 02's default ("Can
  AI factions recruit player settlements as vassals? Default: only by treaty the player accepts"), and the vassal
  treaty is never proposed. An AI faction fights for vassalage only against a target it follows Hegemonic toward
  (spec 04: Hegemonic "uses superiority to demand vassalage or tribute"). A player may make an AI faction its vassal
  only when wars against players are on (`government.war.againstPlayers`, default off, D-G15) (design 14.4).
- **D-P38 Revolt.** An AI vassal whose BoP reaches 0.9 x its lord's breaks the vassal treaty, with the full break
  penalties, unless it keeps its word (Honor-bound government or Honorable ruler); the lord gains a `broken_treaty`
  casus belli (design 14.3). The ratio is game balance (D-P33).
- **D-P39 AI tribute offers.** An AI faction puts a tribute treaty forward only when the weaker side bandwagons toward
  the stronger (`AiDiplomacy.tributeFits`); a demand backed by force goes through an ultimatum or a war (design 14.2,
  14.4). With the shipped data, hostile factions do not accept a tribute treaty at the table, so a hostile Hegemon
  gets submission through war and a bandwagoner keeps paying Phase 3b's standing tribute.

## Scott's decision (Phase 4)

- **D-P40 Runaway leader (Scott, 2026-12-07 00:29:50Z, decision card).** Question: "Should AI factions gang up on a
  far-ahead leader even if it is distant and peaceful?" Chosen option: "Add a runaway-leader rule". Consequence: "Any
  faction far ahead of all others draws balancing and coalitions from those who know it, even if distant and peaceful,
  including a strong peaceful player." It answers the Phase 4 question (R-P23). Built in PR 58, version
  0.36.0-power4 (design 12.6): a faction that an observer estimates strongest is a runaway leader once it is 1.5 times
  the next strongest faction the observer knows (the observer's own BoP included), with the full pull from 2.5 times;
  the observer must know a third faction; Balance is then a candidate toward it even when it is no threat (score at
  least 0.25), and a player's faction can be the leader. The 1.5 and 2.5 thresholds and the third-faction requirement
  are game balance (data `threat_coefficients/` `strategy.runawayFrom`, `runawayFull`; `runawayFrom` 0 switches the
  rule off). Before and after: design 15.7.
  - **Coalition-treaty relief (a reading, flagged: Scott may reverse it).** Not part of the card. A reading of spec 04
    section 4 ("more Defensive Pacts and Alliances among others") and game balance: two factions that both follow
    Balance toward the same third faction need one standing tier less for a defensive pact (Cordial instead of
    Friendly) and an alliance (Friendly instead of Allied). Prerequisite treaties still apply (a defensive pact still
    needs a non-aggression pact); a player's proposals get no relief, since a player has no strategy records. It
    applies to any common Balance, so it also affects coalitions against a threatening leader (R-P24). Added because
    the soak with the rule alone showed balancing but no coalition (design 13.3, 15.7). To undo it, empty
    `effects.coalition.relief` in `threat_coefficients/`.

## Risks

- **R-P1 Guard types by job id.** A guard's training skill is read by its MineColonies job id (knight, ranger,
  marksman, huscarl, druid; ground-truth 1.2). A guard job from another addon falls back to the best of Adaptability,
  Agility and Mana: a simplification.
- **R-P2 Weapon levels.** The weapon input is MineColonies' own item level (`Compatibility.getItemLevel`), which it
  derives from the vanilla tier's attack bonus. The vanilla numbers (wood and gold 0, stone 1, iron 2, diamond 3,
  netherite 4) were not read from source here: `UNVERIFIED`. The design uses whatever level MineColonies returns, so a
  wrong table changes only the worked example's numbers, not the code path.
- **R-P3 Research counts effects, not strengths.** The 11 military research effects mean different things (additions,
  multipliers, unlocks), so research counts how many are unlocked, 2% each. A simplification.
- **R-P4 Inputs that do not exist yet.** Outposts (spec 05), vassals (no vassal treaty; Phase 3; counted since Phase
  3c, design 14.5), a shared religion bloc (spec 07) and real emerald income (spec 06) count 0 or are stand-ins until
  those modules land. Scores will shift when they do; the trend shows such a shift as a change of standing for one
  30-day window.
- **R-P5 Relative scores.** Every input is a share of the largest faction's, so if every faction doubles, every score
  stays the same, and a lone faction scores 100 in every input it has. The trend shows changes of standing, not of
  absolute size (design section 3). This follows the spec ("normalized 0-100 across all known factions").
- **R-P6 Cost of reading guards in a big world.** The daily run was timed in a unit test (1.648 ms for 60 factions,
  180 settlements, 120 treaties, without real colonies). Reading real colonies' guards walks every citizen of every
  real colony once a dawn; its cost in a large world is not measured yet. The GameTest logs the time of the whole
  computation; Phase 4's soak reports tick cost. Phase 4 (design 15.5): the soak reads no guards (abstract towns,
  design 15.2); the pipeline took at most 14.69 ms on a day after day 1 for 10 factions.
- **R-P7 Theory sources at second hand.** Walt's four sources of threat are quoted from his own 1988 article abstract;
  buck-passing (Mearsheimer 2001; Christensen and Snyder 1990) and power transition (Organski 1958) are cited through
  Wikipedia and Ma and Kang (2024). Phase 3's strategy weights must not lean on details of those books that were not
  read; any such detail is labelled `UNVERIFIED`.
- **R-P8 Phase 3 needs a Historical Basis.** Spec 04 section 3.1: each government's strategy weights must cite
  documented foreign-policy behaviour of its model or be labelled `UNVERIFIED`. Planned as Historical Basis section 16
  (`docs/government/historical-basis.md`), same model and period per government as sections 14 and 15.
- **R-P9 Threat changes no behaviour yet.** Phase 2 computes, saves, shows and announces threats; no AI decision reads
  them until Phase 3 wires strategies. Another mod listening to `ThreatThresholdCrossedEvent` sees them now.
- **R-P10 Faction list sort changed.** Spec 02's Power sort used the war system's exact strength, which leaked an exact
  number about every foreign faction to the client. It now sorts by BoP: exact for the own faction and allies, the
  estimate's middle for others (D-P16). The order a player sees can differ from before and can change when a new
  10-day report redraws the noise.
- **R-P11 Threat weights have no source.** Walt's four sources of threat are quoted from his 1988 article's abstract,
  which gives no weights; the full article was not read (R-P7), so whether it ranks the four is `UNVERIFIED`. The
  coefficients and the intent parts' sizes are game balance (D-P17) and will be tuned in Phase 4. Phase 4 changed
  none (design 15.6).
- **R-P12 Strategies now change behaviour.** Until Phase 3b strategies were only chosen and shown. From 0.34.0 they
  move wars, treaties, opinion, armament, treasuries and borders (design 13). A world saved before it starts applying
  them at the first dawn; config `power.strategyEffects` false returns to Phase 3a's behaviour.
- **R-P13 No opportunities without the territory module.** Proximity without territory is at most 0.30 (D-P20,
  0.30 x exp(-d / 40)), reached only at distance 0, so the opportunity rule (proximity 0.30 or more, D-P21) never
  fires and Opportunist or Hegemonic appear only toward threats. With territory on (the default), shared borders and
  contested land lift proximity above 0.30. Phase 4 checks whether the threshold should scale when territory is off.
  Not checked: the Phase 4 soak ran with territory on (design 15.3).
- **R-P14 Weights from one or two episodes.** Most 1.5 weights in Historical Basis section 16 rest on one documented
  episode (labeled "Partial" there), and three rest on Martin and Grube's preliminary, debated reading of Calakmul
  (G8). They tilt a choice, they do not decide it alone: fit and traits move a score as much.

- **R-P15 A player's faction receives no tribute.** **Resolved for treaties in Phase 3c** (design 14.3): a player lord
  receives treaty tribute by caravan. The standing (no-treaty) tribute of Phase 3b still goes to AI lords only.
  Before Phase 3c: an AI faction that bandwagons with a player's faction pays the Legitimacy cost but no emeralds,
  because paying a player needs an agreement the player accepts: the tribute treaty of Phase 3c. Until then
  bandwagoning with a player is cheaper than with an AI faction.
- **R-P16 Armament does not reach real colonies' guards.** Spec 04 says "armament policy (guard targets)". Armament
  raises war strength and makes simulated towns build defences sooner; a materialized AI colony hires no extra guards
  because of it. The Provisioner could raise guard hut targets later; not built.
- **R-P17 More wars and ultimatums.** The strategy term and the wider review (D-P29) can raise the number of wars,
  and each Hegemon with a far weaker neighbour and a grievance now presses it for tribute (since Phase 3c for a vassal
  treaty, design 14.4). The 100-day faction soak does not run the power pipeline, so the effect on a long game is not
  measured yet: Phase 4's soak (200 days, 10 factions) measures it and tunes the sizes. D-T14 (borders raised soak
  wars from 3 to 5) is the same concern. Phase 4 (design 15.5): with the pipeline the soak had fewer wars, not more
  (2 declared against 4, no battle against 13; 3 seeds, the same head start). No size changed.
- **R-P18 Upkeep and tribute against small purses.** A hamlet's purse earns 1.75 emeralds a day; upkeep at full
  armament is 0.2 per settlement per day, tribute at most 20 every 30 days. Checked only in unit tests with single
  factions; whether poor factions fall into unpaid upkeep (Stability -3) for long is a Phase 4 question. The Phase
  4 soak does not report upkeep; still open.
- **R-P19 Two strategies without a numeric cost.** Buck-pass and Accommodate cost nothing in emeralds or stats; their
  cost is what they give up (no arming, no shared-threat alliances; the war value held down toward a power that may
  turn hostile). Rule 9 asks that every strategy has costs; this reading is labelled here rather than inventing a fee.

- **R-P20 A player's faction pays only from its abstract treasury.** A player's faction that pays tribute pays from its
  abstract treasury; no caravan carries goods from a player's colony to an AI lord (design 14.3). Tribute toward a
  player lord does travel by caravan.
- **R-P21 Vassalization cascades.** A strong Hegemon can gather up to 4 vassals, each of which raises its diplomacy
  pillar like an ally (design 14.5) and pays it tribute. How far this goes over a long game is not measured; Phase
  4's soak (200 days, 10 factions) measures it. Phase 4: no vassal treaty arose in the soak (R-P25), so this is
  still unmeasured.
- **R-P22 Revolt threshold and tribute sizes untested over long runs.** The revolt ratio 0.9 and the tribute sizes
  (D-P33) are checked in unit tests and one GameTest only. Whether vassals revolt too often or never, and what tribute
  does to small purses (R-P18), is a Phase 4 soak question. Phase 4: no treaty of submission and no revolt in the
  soak (R-P25); still a question for play.

- **R-P23 A leader that is distant and peaceful draws no balancing (Phase 4 finding). Resolved by D-P40.** Spec 04
  section 4's table says a runaway leader draws a "Balancing coalition". In the soak (design 15.5) the merchant
  republic started at BoP 87.92 to 92.96 against at most 63.73 and drew no coalition and no Balance in any seed. Spec
  04's threat formula (section 2.2; design 11.1) weighs power only 0.30: with proximity 0.0 (its lands touched nobody,
  its capital beyond the capital term's 80 chunks) and intent at most 0.2079, its threat stayed at 0.4542 or below,
  under the significant level 0.45 for every observer but one, and strategies are chosen only toward significant
  threats. That one observer chose Seclusion (31 days), the fits' answer to a distant threat (design 12.2). This is
  Walt's balance of threat (ground-truth section 3), not the table's wording. Question for Scott below; default kept
  until D-P40: balancing follows threat. Outcome: Scott chose to add a runaway-leader rule (D-P40, design 12.6). With
  it the merchant republic drew 283 Balance strategy-days (0 before) in the same seeds, but still no coalition: its
  runaway window was shorter than the pact ladder (design 15.7).
- **R-P24 Coalitions are rare and short (Phase 4 finding).** A leader that is a threatening neighbour (the sultanate:
  threat up to 0.6782, 9 observers threatened at once) drew 680 Balance strategy-days in seed 1, but only 2
  coalitions, of at most 2 members and 20 coalition-days, and none in seeds 2 and 3, because a coalition needs its
  members linked by an alliance or defensive pact (D-P30, design 13.9). Watch in play. Possible tuning if play shows
  too few: count other treaty links, or give more value to pacts between factions that share a threat (design 13.3,
  `threat_coefficients/` `effects`). Not changed. After D-P40: the coalition-treaty relief (design 13.3) lets factions
  that balance against the same target sign a defensive pact at Cordial and an alliance at Friendly. With the rule
  and the relief the sultanate still drew 2 coalitions (seed 1), but they lasted 77 coalition-days (20 before) with
  up to 3 members (2 before) (design 15.7). Coalitions against a distant leader still need the pact ladder (a
  non-aggression pact, then a defensive pact), which took longer than the merchant republic's lead lasted.
- **R-P25 Treaties of submission do not arise from the AI alone (Phase 4 finding).** No faction chose Bandwagon in 3
  seeds x 200 days of either soak, so the AI put no tribute treaty forward (D-P39) and no vassal treaty came from a
  war or ultimatum; no vassal revolted. They need a very weak faction (perceived share from 0.75) or one with a low
  own BoP, facing a significant threat (design 12.2), or a Hegemon pressing a far weaker neighbour (design 14.4).
  Their rules are tested by `SubordinationTest` and the GameTest `PowerStrategyGameTests` (design 14.8) instead; R-P21
  and R-P22 stay unmeasured over long runs.

## Questions for Scott (none blocking)

- **Should a runaway leader draw balancing regardless of distance and intent? (Phase 4, R-P23.) Answered on
  2026-12-07: Scott chose to add the rule (D-P40).** Spec 04 section 4 says a runaway leader draws a "Balancing
  coalition". As built, factions balance against threat (power, proximity, offense and intent; design 11.1), so a
  leader far ahead that is distant and peaceful draws none (design 15.5). A new rule could make a large lead a reason
  to balance on its own. Default kept until the answer: balancing follows threat. Built as design 12.6; the
  coalition-treaty relief that came with it is a reading Scott may reverse (D-P40).

Otherwise none new. The three open decisions above use the spec's defaults; Scott can change D-P1 by datapack and D-P2
by config. The Phase 2 readings (D-P12 to D-P20) are game design or readings of the spec's wording; all their numbers
are data (`threat_coefficients/`, `trait_modifiers/`). The Phase 3a readings (D-P21 to D-P25) are the same kind; their
numbers are data too (`threat_coefficients/` `strategy`, `trait_modifiers/`, `strategy_weights/`). The Phase 3b
readings (D-P26 to D-P31) likewise: all sizes are data (`threat_coefficients/` `effects`). The one that changes play
most is D-P29 (Opportunist and Hegemonic factions may press Neutral neighbours); it is one data value to undo. The
Phase 3c readings (D-P32 to D-P39) likewise: all sizes are data (`treaties/`), and config `power.vassals` switches
treaties of submission off. Phase 4's first run changed no reading and no number (design 15.6); D-P40 then added the
runaway-leader rule and the coalition-treaty relief, both data (`threat_coefficients/` `strategy.runawayFrom`,
`runawayFull`, `effects.coalition.relief`), with before and after in design 15.7.
