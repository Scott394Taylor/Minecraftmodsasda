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

## Questions for Scott (none blocking)

None new. The three open decisions above use the spec's defaults; Scott can change D-P1 by datapack and D-P2 by
config.
