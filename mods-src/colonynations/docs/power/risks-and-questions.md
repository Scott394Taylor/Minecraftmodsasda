# Balance of Power (spec 04): risks, readings and open questions

## Open decisions of the spec (defaults kept, flagged)

- **D-P1 Pillar weights.** Default kept: 0.40 military, 0.25 diplomacy, 0.35 economics (`bop_weights/default.json`).
  The weights are divided by their sum, so a datapack may give any positive numbers.
- **D-P2 Exact BoP for allies.** Default kept: yes, while an Alliance treaty is in force (config
  `power.alliesSeeExact`, true). Other treaties (defensive pact, marriage alliance and so on) do not show numbers.
- **D-P3 Coalitions against a player faction.** Default kept: yes, under the same rules as against AI factions. Nothing
  forms coalitions until Phase 3; the rule is recorded here so Phase 3 builds it that way.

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
- **D-P10 Territory hook unchanged.** `TerritoryInputs.balanceOfPower` (spec 03 Phase 5) stays 1 in Phase 1, so
  borders do not move with this PR. Phase 3 sets it from the chosen strategy.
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
- **R-P4 Inputs that do not exist yet.** Outposts (spec 05), vassals (no vassal treaty; Phase 3), a shared religion
  bloc (spec 07) and real emerald income (spec 06) count 0 or are stand-ins until those modules land. Scores will
  shift when they do; the trend shows such a shift as a change of standing for one 30-day window.
- **R-P5 Relative scores.** Every input is a share of the largest faction's, so if every faction doubles, every score
  stays the same, and a lone faction scores 100 in every input it has. The trend shows changes of standing, not of
  absolute size (design section 3). This follows the spec ("normalized 0-100 across all known factions").
- **R-P6 Cost of reading guards in a big world.** The daily run was timed in a unit test (1.648 ms for 60 factions,
  180 settlements, 120 treaties, without real colonies). Reading real colonies' guards walks every citizen of every
  real colony once a dawn; its cost in a large world is not measured yet. The GameTest logs the time of the whole
  computation; Phase 4's soak reports tick cost.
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
  coefficients and the intent parts' sizes are game balance (D-P17) and will be tuned in Phase 4.

## Questions for Scott (none blocking)

None new. The three open decisions above use the spec's defaults; Scott can change D-P1 by datapack and D-P2 by
config. The Phase 2 readings (D-P12 to D-P20) are game design or readings of the spec's wording; all their numbers are
data (`threat_coefficients/`, `trait_modifiers/`).
