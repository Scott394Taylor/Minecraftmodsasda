# Balance of Power (spec 04): design

Factions module 04 inside Colony Nations, package `com.aexm.colonynations.power` (pure, unit-tested) plus
`core/PowerService` (server side). Spec: `docs/specs/factions/04_Balance_of_Power_Prompt.md`. Phase 0 answers:
[ground-truth.md](ground-truth.md). Risks, readings and open decisions: [risks-and-questions.md](risks-and-questions.md).
Roadmap: [roadmap.md](roadmap.md). Every number here is game balance unless a line cites a source; the theory behind
the module (Walt's balance of threat) is cited in ground-truth section 3.

## 1. What Phase 1 builds

The Power Index of spec 04 section 1: for every faction, each dawn, a score from 0 to 100 built from three pillars
(military, diplomacy, economics), each with a latent half (what the faction could field) and a mobilized half (what it
fields now), a world rank and a 30-day trend. It is saved, shown in the Faction panel (own faction and allies only),
queryable through the API, and listed for operators by command. It changes no behaviour yet: perception and threat are
Phase 2, strategies and their effects on wars, treaties and opinion are Phase 3 (section 9).

Spec package map: `power` = this package (the spec's `perception`, `threat` and `strategy` packages come as
subpackages in Phases 2 and 3); `api` = `api/INationsApi` and `api/event/PowerRankChangedEvent`; `ui` =
`core/FactionPanelService` (Statistics tab); `net` = the panel's existing payloads; `data` = `data/BopWeightsDef`
(`bop_weights/`); `config` = `config/NationsConfig` section `power`; `command` = `command/PowerCommands`.

## 2. Inputs (spec 04 section 1.1; `power/PowerSources`)

Every input is one number per faction. The factions compared are every faction that has not ended and holds at least
one standing settlement (`PowerSources.live`), AI and player alike (spec 02: a player's colonies form a faction).

| Pillar | Half | Input (key) | What it reads |
|---|---|---|---|
| Military | latent | `levy` | population (sum of its holdings' populations): the people it could call up |
| Military | mobilized | `host` | the war system's host x guard quality x war record x naval (2.1 to 2.3) |
| Diplomacy | latent | `influence` | the government's Influence (0 to 100) |
| Diplomacy | latent | `trust` | mean trust (0 to 100) over its relations with other live factions; 50 if it has met none. Broken treaties lower trust (diplomacy module) |
| Diplomacy | mobilized | `allies` | allies' power weighted by treaty strength (2.4) |
| Economics | latent | `population` | population (same number as the levy, see D-P5) |
| Economics | latent | `territory` | chunks of territory held in every dimension (spec 03) |
| Economics | latent | `connectivity` | mean connectivity (0 to 1) of its settlements' network (spec 02); 0 if none is known |
| Economics | mobilized | `funds` | emeralds it can pay now: treasury currency + its capital's market purse (`Treasury.funds`) |
| Economics | mobilized | `income` | emeralds gained per day since the oldest stored day (up to 30 days back); 0 on the first day (until spec 06) |
| Economics | mobilized | `production` | goods produced per day over all its settlements, every resource summed (`Economy.production`) |
| Economics | mobilized | `trade` | trade volume with every other live faction |

Inputs the spec lists that do not exist yet count 0 and are named so later phases fill them: outposts (spec 05),
a shared religion bloc (spec 07), emerald income proper (spec 06). Vassals count since Phase 3c, through the vassal
treaty's weight in `allies` (2.4, 14.5). Other mods add inputs through the API (2.5).

### 2.1 Host

    host = Wars.strength(faction) x Q x R x (naval ? 1.1 : 1)

`Wars.strength` is the number the war system already fights with (spec 01): the power of every unoccupied holding
(`Strength.of` = population x (0.5 + 0.5 x average building level), plus the settlement's defence from fortifying
buildings) times morale from Stability, the Marshal's effectiveness and government traits, plus standing corps and
war institutions. Fortifications and walls are in it through each settlement's defence. Naval capacity is the
territory module's (a seafaring government or a finished harbour project; spec 03 Phase 5).

### 2.2 Guard quality of real colonies (Q)

Simulated towns have no real guards, so Q only changes the share of the host that comes from real MineColonies
colonies (a player's colonies, and AI towns that have been built in the world):

    Q = sum over unoccupied holdings of power(s) x q(s) / sum of power(s)        (q = 1 for a simulated town)
    q(s) = clamp(mean over the colony's guards of r / r_ref, 0.5, 2.0)          (0.5 if it has no guards)
    r = (1 + 0.1 x armour + 0.1 x weapon) x (1 + level / 99) x (1 + 0.02 x research)
    r_ref = r of a guard in iron armour (3) with an iron sword (2) at level 20, no research = 1.5 x 1.20202 = 1.80303

- `armour`: mean MineColonies armour level of the four armour slots (`ItemStackUtils.getArmorLevel`: leather and gold
  1, chainmail 2, iron 3, diamond 4, netherite 5; an empty slot 0).
- `weapon`: the best sword, bow or crossbow in the guard's inventory by MineColonies' own item level
  (`Compatibility.getItemLevel`).
- `level`: the guard's primary combat skill from its job (knight and huscarl Adaptability, ranger and marksman
  Agility, druid Mana; ground-truth 1.2). Max level 99.
- `research`: how many of the colony's 11 military research effects are unlocked (ground-truth 1.4).

**Worked example** (unit test `PowerSourcesTest#guardRatingWorkedExample`): a guard in diamond (4) with a diamond
sword (3) at level 50 in a colony with 3 military research effects has r = (1 + 0.4 + 0.3) x (1 + 50/99) x 1.06 =
1.7 x 1.50505 x 1.06 = 2.71210, so q = 2.71210 / 1.80303 = 1.504. A naked level-0 recruit has r = 1, q = 0.555.

### 2.3 War record (R)

    R = clamp(1 + 0.1 x wins - 0.1 x losses + 0.05 x enemy settlements held now, 0.7, 1.3)

Wins and losses count wars that ended in the last 100 days, on either side including as an ally; a white peace counts
neither way (unit test `warRecordCountsRecentWinsLossesAndHeldTowns`: 2 wins, 1 loss, 2 towns held = 1.2).

### 2.4 Allies (two passes)

Treaty strength (spec 04: Alliance > Defensive Pact > Non-Aggression > Trade): alliance 1.0, defensive pact 0.7,
marriage alliance 0.5, non-aggression 0.3, trade agreement 0.2, research exchange 0.15, open borders 0.1 (since Phase
3c also vassal treaty 1.0 and tribute treaty 0.2, section 14.5). Between two factions only the strongest treaty in
force counts. Pass 1 computes every faction's military and economics pillars without allies; a faction's hard power
is

    hard(p) = (0.40 x Military(p) + 0.35 x Economics(p)) / 0.75
    allies(n) = sum over factions p with a treaty with n of strength(n, p) x hard(p)

Pass 2 normalizes `allies` like any input and computes the diplomacy pillar again. Using hard power (not the
partner's full score) keeps a faction's diplomacy from feeding on its partners' diplomacy.

### 2.5 Other mods' inputs

`INationsApi.registerPowerInput(provider)` adds an input (pillar, latent or mobilized, id) that is normalized and
averaged like the built-in ones. A provider that throws counts 0 for that faction, and the server logs it once.

## 3. Normalization, pillars, composite, rank, trend (spec 04 section 1.2; `power/PowerIndex`)

    norm(x)   = 100 x (x - lo) / (hi - lo),   lo = min(0, smallest value), hi = largest value, over all factions
    latent    = mean of the pillar's latent inputs (normalized); mobilized = mean of its mobilized inputs
    pillar    = 0.5 x latent + 0.5 x mobilized          (latentShare 0.5; one half alone if the other has no input)
    BoP       = (0.40 x Military + 0.25 x Diplomacy + 0.35 x Economics) / (0.40 + 0.25 + 0.35)
    rank      = 1 for the highest BoP; a tie goes to the lower faction id
    trend     = BoP today - BoP on the oldest stored day within 30 days: rising at +5 or more, falling at -5 or less

- The floor `lo` is 0 unless an input is negative (only income can be), so most inputs are a share of the largest:
  the strongest faction in an input gets 100. An input that is 0 for every faction says nothing and is left out of
  the mean (for example territory while the territory module is off).
- The weights are divided by their sum, so a datapack's weights need not add up to 1 and BoP stays 0 to 100.
- Scores are relative: if every faction doubles, every score stays the same (R-P5). The trend therefore shows a change
  of standing, not of absolute size.
- Two decimals are stored.

## 4. Worked example: a trade republic and a military order (spec 04 section 1.2)

Two factions, chosen numbers (unit test `PowerIndexTest#theWorkedExampleOfDesignSection4`): a Merchant Republic
(model: Venice) that is rich and well connected with a small host, and a Military Order State (model: the Teutonic
Order) with a large host, two recent victories and a thin treasury. They hold a trade agreement (strength 0.2).

| Input | Republic raw | Order raw | Republic norm | Order norm |
|---|---|---|---|---|
| levy (population) | 120 | 80 | 100 | 66.67 |
| host | 66 (60 x naval 1.1) | 168 (140 x war record 1.2) | 39.29 | 100 |
| influence | 70 | 30 | 100 | 42.86 |
| trust | 65 | 40 | 100 | 61.54 |
| territory (chunks) | 900 | 1,100 | 81.82 | 100 |
| connectivity | 0.9 | 0.6 | 100 | 66.67 |
| funds | 900 | 200 | 100 | 22.22 |
| income per day | +10 | -2 | 100 | 0 (lo = -2) |
| production per day | 150 | 90 | 100 | 60 |
| trade volume | 400 | 400 | 100 | 100 |

- **Military**: Republic 0.5 x 100 + 0.5 x 39.29 = **69.64**; Order 0.5 x 66.67 + 0.5 x 100 = **83.33**.
- **Economics**: latent (100 + 81.82 + 100) / 3 = 93.94 and (66.67 + 100 + 66.67) / 3 = 77.78; mobilized
  (100 + 100 + 100 + 100) / 4 = 100 and (22.22 + 0 + 60 + 100) / 4 = 45.56. Republic **96.97**, Order **61.67**.
- **Hard power**: Republic (0.40 x 69.64 + 0.35 x 96.97) / 0.75 = 82.40; Order (0.40 x 83.33 + 0.35 x 61.67) / 0.75 =
  73.22. **Allies**: Republic 0.2 x 73.22 = 14.64, Order 0.2 x 82.40 = 16.48; normalized 88.87 and 100.
- **Diplomacy**: latent (100 + 100) / 2 = 100 and (42.86 + 61.54) / 2 = 52.20. Republic 0.5 x 100 + 0.5 x 88.87 =
  **94.43**; Order 0.5 x 52.20 + 0.5 x 100 = **76.10**.
- **BoP**: Republic 0.40 x 69.64 + 0.25 x 94.43 + 0.35 x 96.97 = 27.86 + 23.61 + 33.94 = **85.40**, rank 1; Order
  0.40 x 83.33 + 0.25 x 76.10 + 0.35 x 61.67 = 33.33 + 19.02 + 21.58 = **73.94**, rank 2.

The order fields more now (military 83 against 70), but the republic's wealth, reputation and network give it more
aggregate power, which is what Walt's "aggregate power" includes (size, population, economic capability; ground-truth
section 3). Who is more threatening is a different question, answered in Phase 2 by proximity, offensive capability
and intent.

## 5. Daily run and cost (`power/PowerDay`, `core/PowerService`)

Each day, on the first server tick after the dawn tick: the server reads guard quality from every real colony and
territory counts, `PowerDay.run` gathers the inputs, computes the index, writes each faction's `PowerRecord`
(`WorldState.power`, by faction id: score, rank, pillars, raw and normalized inputs, and up to 30 days of BoP and
funds), drops records of factions that ended, and returns rank changes, which the server posts as
`PowerRankChangedEvent`. An error keeps the day before's records and is logged (at most 5 times).

The dawn run is spread over three ticks (0.34.1, `PowerService.tick`): the index on the first tick after the dawn
tick, the threats (section 11.4) on the second, the strategies with their effects and coalitions (sections 12.5 and
13.8) on the third. The dawn tick itself carries every other module's day, and the three parts together had grown to
more than half of a new day's cost on the test server (56 AI settlements, 45 factions: 4.6 to 12 ms of 12 to 23 ms
per day, GitHub runners of 2026-12-06). Until its stage has run, a reader sees the day before's value (at most three
ticks, 0.15 s). `/colonynations power now` and the GameTests still work everything out in one go
(`PowerService.computeNow`), which also replaces a run still pending. If the server stops between the dawn and the
third tick, that day's run is skipped and the next dawn works it out.

Cost (unit test `PowerSourcesTest#sixtyFactionsCostLittle`, one run in this sandbox): 60 factions, 180 settlements and
120 treaties take **1.648 ms per dawn**, once every 24,000 ticks. Reading guards walks each real colony's citizens
once a day; its cost is logged by the GameTest's `balance of power:` line (time for the whole computation).

Save: `WorldState.power` is a new map in the existing JSON save; older saves load with it empty (schema stays 2);
each record carries `version` 1.

## 6. API and events (spec 04 "Public API")

- `INationsApi.balanceOfPower(faction)`: exact `PowerInfo` (score, rank of N, each pillar with latent and mobilized,
  trend over the stored days and its word). `powerRanking()`: all, rank 1 first. Exact: deciding what a player may
  see is the caller's job (section 7).
- `INationsApi.registerPowerInput(provider)` (section 2.5).
- `PowerRankChangedEvent(faction, oldRank, newRank, bop)`, each dawn, for each faction whose rank moved (never on its
  first day). Phase 2 adds `perceivedPower`, `threat`, `threats`, `registerIntelligenceSource` and
  `ThreatThresholdCrossedEvent` (section 11.5); strategy changed and coalition formed come with Phase 3.

## 7. Faction panel (spec 04 section 5; `FactionPanelService.power`)

The Statistics tab gains a Balance of Power block:

    Balance of Power 62.4 of 100, rank 2 of 9, rising (+7.1 over 30 days)
    Military [######----] 64.0 (could field 50.0, fields now 78.0)
    Diplomacy [#####-----] 48.5 (...)
    Economics [#######---] 71.2 (...)
    Each pillar compares this faction with every other faction: 100 is the strongest in the world.

- Exact numbers only for the player's own faction and, while an Alliance treaty is in force, for that ally (spec 04
  open decision, default yes; config `power.alliesSeeExact`). Since Phase 2 every other faction the player has met
  shows an estimate with its error band instead (section 10.4), and only that estimate is in the packet (GameTest step
  4c of `FactionPanelGameTests`).
- Bars are ten cells of `#` and `-` (the default font draws both the same width). The trend line is green when
  rising and amber when falling.
- The own-faction threat list and the world ranking by the player's estimates: Phase 2 (sections 10.4 and 11.6).

## 8. Commands, config, data

- `/colonynations power` (operators): the world ranking with each pillar and trend. `/colonynations power faction
  <id>`: pillars, latent and mobilized, and every raw and normalized input. `/colonynations power now`: works it out
  now and says how long it took.
- Config section `power`: `enabled` (true), `alliesSeeExact` (true), `threat` (true, Phase 2), `strategies` (true,
  Phase 3a), `strategyEffects` (true, Phase 3b).
- Phase 2: `/colonynations power threats <faction>` (the threats it perceived at dawn, with the four terms, its
  intelligence and the BoP it believes) and `/colonynations power perceive <observer> <target>` (one estimate next to
  the true value).
- Datapack `bop_weights/default.json` (generated by `tools/textgen/power.py`, schema `schemas/bop_weights.schema.json`,
  checked by `tools/validate_data.py`: a `default` file must exist, treaty weights must name known treaties and keep
  Alliance > Defensive Pact > Non-Aggression > Trade): pillar weights, latent share, treaty weights, guard rating,
  war record, naval multiplier, trend days and threshold.

## 9. Later phases (spec 04 roadmap)

- **Phase 2, perception and threat**: built, sections 10 and 11.
- **Phase 3a, strategy choice**: built, section 12. Balance, Bandwagon, Buck-pass, Opportunist, Hegemonic, Seclusion,
  Accommodate, weighted by the 13 governments (Historical Basis section 16, cited per government), government and
  leader traits, with hysteresis and the Honor-bound rule; `strategy_weights/`; `StrategyChangedEvent`.
- **Phase 3b, strategy effects and coalitions**: built, section 13. The war formula and review, treaty value, opinion
  drift, armament and its upkeep, the costs of bandwagoning, the territory drive hook
  (`TerritoryInputs.balanceOfPower`), predatory intent, coalitions and `CoalitionFormedEvent`.
- **Phase 3c, tribute and vassal treaties**: built, section 14. The tribute treaty and the vassal treaty (peace term
  `vassal_treaty`, war goals `vassalization` and `release_vassal`), so that Bandwagon and Hegemonic end in a treaty
  and a player's faction can receive tribute (R-P15); vassals in the diplomacy pillar; the spec's two strategy tests
  as GameTests (`PowerStrategyGameTests`, 14.8).
- **Phase 4, balance and soak**: built, section 15. 200 days, 10 factions, one with a large economic head start
  (`FactionSoakTest`): whether a balancing coalition forms, strategies chosen, wars, treaties, tick cost. The findings
  are R-P23 to R-P25. By Scott's decision D-P40 (2026-12-07) it also adds the runaway-leader rule (section 12.6) and
  the coalition-treaty relief (13.3), version 0.36.0-power4; before and after in 15.7. The spec's GameTests for error
  bands (Phase 2), the weak faction that bandwagons or seeks a protector, and Honor-bound factions that never break
  treaties (Phase 3c) already run. Spec 04 is complete once PR 58 merges.

## 10. Perception (Phase 2; spec 04 section 2.1; `power/perception`)

### 10.1 Intelligence

What faction A knows of faction B sets the error band of every estimate A makes of B (spec 04 section 2.1; bands in
`threat_coefficients/default.json`, `intelligence`):

| Level (`Intel`) | When (reading, D-P12) | Band |
|---|---|---|
| none | A has heard of B but they have never met (no relation) | 40% |
| envoys | they have met: a relation exists (in person, by envoy, or as neighbours at founding) | 20% |
| trade | a trade agreement is in force | 15% |
| alliance | an alliance is in force, or another mod reports a spy (`registerIntelligenceSource`) | 5% |

Treaty to level is data (`treatyIntelligence`); a treaty not listed there gives no more than envoys. A player's
observer is their faction; a player with no faction has no contact with anyone. The own faction is exact.

### 10.2 The estimate

    u      = stable noise in [-1, 1] per (observer, target, value, report period); a report period is 10 days
    mid    = clamp(true x (1 + bias) x (1 + band x u), 0, 100)
    range  = [mid / (1 + band), mid / (1 - band)], clamped to 0..100 (low rounded down, high up)

The value estimated: BoP, each pillar, and the military pillar's mobilized half (the threat's offense term). Without
bias the true value is always in the range: mid / (1 + band) <= true because 1 + band x u <= 1 + band, and
mid / (1 - band) >= true because 1 + band x u >= 1 - band (unit test `theTrueValueIsAlwaysInsideTheRangeWithoutBias`,
20,000 random cases). The noise is FNV-1a over the ids mixed with the period (splitmix64), so one report holds for 10
days and averaging days does not reveal the true value; a new report redraws it.

**Worked example.** B's true BoP is 60, A has met B (band 0.20), and this period's noise is u = 0.5:
mid = 60 x 1.1 = 66.00, range 66 / 1.2 = 55.00 to 66 / 0.8 = 82.50, which holds 60. With a trade agreement (0.15),
mid = 64.50, range 56.09 to 75.88; with an alliance (0.05), mid = 61.50, range 58.57 to 64.74.

### 10.3 Biased rulers

`trait_modifiers/<trait>.json` gives a trait's `perception` bias (spec 04: "Paranoid leaders overestimate rivals;
Ambitious leaders underestimate them. State each bias size"):

| Trait | Bias | Meaning |
|---|---|---|
| Paranoid (leader) | +0.20 | rivals look 20% stronger than its reports say |
| Ambitious (leader) | -0.15 | rivals look 15% weaker |

Leader traits are fictional (spec 01 section 1.4), so the sizes are game design. The bias applies only to AI
factions (a player judges for themselves), never toward partners in an alliance or defensive pact (spec: "rivals"),
and sums over traits within +-0.5. In the example above a Paranoid ruler's mid is 66 x 1.2 = 79.20, range 66.00 to
99.00: it no longer holds the true 60, which is the point of the bias (unit test
`biasedRulersMisjudgeRivalsButNotAllies`).

### 10.4 What players see (spec 04 section 5)

- **Another faction's Statistics tab** (met factions; heard-of ones show nothing, as in Phase 1): "Balance of Power
  about 66.0 (55.0 to 82.5), from envoys' reports, error up to 20%", then each pillar as a bar of its middle with its
  range, and the trend word only from trade-agreement intelligence up (D-P15). Exact numbers stay for the own faction
  and, with `power.alliesSeeExact`, alliance partners (Phase 1). Only these estimates go into the packet.
- **The faction list's "Power" sort** now sorts by BoP: exact for the own faction and allies, the estimate's middle
  for every other met faction. Until Phase 1 the card carried the war system's exact strength for sorting; that exact
  number no longer reaches the client.
- **World ranking**: the own faction's Statistics tab lists every met faction and the own one by the middle of the
  player's estimates (up to 20 rows), with each range (D-P16: the spec's "world ranking screen" is this list and the
  sort, because the panel has room for five tabs).

## 11. Threat (Phase 2; spec 04 section 2.2; `power/threat`)

### 11.1 Formula (Walt's four sources of threat)

Walt: "Threats are a function of power, geographic proximity, offensive capability, and perceived intentions" (1988,
ground-truth section 3). Spec 04 makes it a weighted sum; the abstract quoted there gives no weights, so the
coefficients are game balance (`threat_coefficients/default.json`; R-P11):

    Threat(A from B) = (0.30 PowerRatio + 0.25 Proximity + 0.20 Offense + 0.25 Intent) / (0.30 + 0.25 + 0.20 + 0.25)

Every term is 0..1, so the threat is 0..1 (the panel shows it as 0..100).

| Term | Normalized as | Inputs |
|---|---|---|
| PowerRatio | P / (P + own); 0.5 at parity and when both are 0 | P = B's BoP as A estimates it (section 10), own = A's exact BoP |
| Proximity | the territory module's figure, already 0..1 (spec 03 Phase 4) | 0.35 shared border + 0.25 contested land + 0.30 exp(-capital cost distance / 40) + 0.10 outposts |
| Offense | min(1, 0.9 x m / 100 + 0.1 x min(1, outposts / 4)) | m = B's mobilized military as A estimates it; outposts near A (spec 05, 0 until built) |
| Intent | 1 at war with A; else min(1, sum of the parts below) | B's goals, past aggression, grievances, trust, opinion, ultimatum, religion |

Proximity without the territory module (D-P20): 0.30 x exp(-d / 40), d = straight distance between the capitals in
chunks (the capital term alone; 0 in different dimensions). Offense counts siege capacity through the host (the war
system's strength includes war institutions); no separate siege measure exists (labelled simplification).

### 11.2 Intent parts (spec 04 2.2 "Hostile intention")

| Part | Adds | Reason id |
|---|---|---|
| At war with A | intent = 1, nothing else counts | `at_war` |
| B's goal Territorial Expansion | 0.5 (secondary goal: half) | `goal:territorial_expansion` |
| B's goal Raiding and Tribute / Hegemony | 0.6 / 0.5 when A is the weaker side by the goal interaction's rule (spec 02: strength at most 0.75 of B's), else 0.2 / 0.2 | `goal:<id>` |
| Wars B started against A in the last 100 days | 0.3 each, at most 0.6 | `wars_on_you` |
| Wars B started against others in the last 100 days | 0.1 each, at most 0.2 | `wars_on_others` |
| A's grievances (casus belli) against B still open | 0.1 each, at most 0.3 | `grievance` |
| Trust below 50 (broken treaties lower trust) | 0.3 x (50 - trust) / 50 | `distrust` |
| Opinion below 0 | 0.3 x (-opinion) / 100 (named from -26, Unfriendly) | `hostile_opinion` |
| An open ultimatum from B to A | 0.4 | `ultimatum` |
| Religious friction (spec 07) | weight 0 until the Religion module | `religion` |
| B follows Opportunist or Hegemonic toward A (Phase 3b, section 13.7) | 0.3 | `predatory` |
| B follows Opportunist or Hegemonic toward others (Phase 3b) | 0.1 each, at most 0.2 | `predatory_others` |

Goals are known between AI factions; a player faction counts B's goals only once a member has dealt with B (insight
Dealt, when the Faction panel shows goals; D-P18).

### 11.3 Worked example (spec 04: a strong distant faction is less threatening than a weaker expansionist neighbour)

A has BoP 50 (unit test `ThreatTest#workedExampleAStrongDistantFactionThreatensLessThanAWeakerExpansionistNeighbour`).

| | B1: strong, distant | B2: weaker neighbour |
|---|---|---|
| BoP as A estimates it | 80 | 40 |
| PowerRatio | 80 / 130 = 0.6154 | 40 / 90 = 0.4444 |
| Proximity | 0.02 (far) | 0.70 (long shared border) |
| Mobilized military (estimate) | 85: Offense 0.9 x 0.85 = 0.765 | 45: Offense 0.405 |
| Intent | maritime trader, trust 60, opinion +10: 0 | Territorial Expansion 0.5 + distrust 0.3 x 10/50 = 0.06 + opinion -20: 0.06 = 0.62 |
| Threat | 0.1846 + 0.0050 + 0.1530 + 0 = **0.343** (low) | 0.1333 + 0.1750 + 0.0810 + 0.1550 = **0.544** (significant) |

### 11.4 The daily run and its cost (`power/threat/ThreatDay`)

Each dawn right after the Power Index: for every live faction A, every live faction B that A knows (a relation, B
known to A's faction, or for a player faction a member who has heard of B): A's estimate of B, the four terms, the
threat, its level and the intent's reasons. Indices of treaties, wars, grievances and ultimatums are built once per
run. Saved in `WorldState.threats` (key `observer|source`, record `version` 1): each observer's 5 highest, every
pair at 0.40 or more, and every pair at a level above low; the rest is recomputed the next dawn. An error keeps
yesterday's threats and is logged (at most 5 times).

Cost (unit test `ThreatTest#sixtyFactionsCostLittle`, average of the timed days after 9 warm-up days, three runs in
this sandbox): 60 factions with 1,202 known pairs take **4.56 to 4.91 ms per dawn**, once every 24,000 ticks; 361
pairs are saved (60 observers x top 5 = 300, plus the pairs at 0.40 or more). It runs on the server thread at dawn
with the Power Index (1.648 ms, section 5); GameTest step 4c logs the time of the real run.

### 11.5 Levels and events

Levels: significant at 0.45, severe at 0.65; a level is left only when the threat falls below its threshold minus
0.03 (hysteresis, so a threat near a threshold does not flicker). `ThreatThresholdCrossedEvent(observer, source,
oldLevel, newLevel, threat)` fires each dawn for every pair whose level changed, up or down; not on the very first run
(D-P19). API: `perceivedPower(observer, target)` (an estimate, as section 10), `threat(observer, source)` (worked out
now), `threats(observer)` (saved, highest first), `registerIntelligenceSource(id, predicate)` (spies).

### 11.6 The own faction's threat list (spec 04 section 5 "Own-faction view")

The own faction's Statistics tab lists up to 5 threats, highest first: "Northmark: threat 54 of 100, significant",
the four terms ("power 44, proximity 70, offense 41, intent 62 (each of 100)") and why ("aims at Territorial
Expansion, broken trust"). Each faction's chosen strategy toward the player is listed below it (section 12.5).

## 12. Strategies (Phase 3a; spec 04 section 3; `power/strategy`)

Phase 3a decides and shows what each AI faction does about each threat. Phase 3b (section 13) wires the choice into
wars, treaties, opinion, armament and territory.

### 12.1 The seven strategies

Spec 04 section 3 names them; the theory behind the names is in ground-truth section 3 (Walt's balance of threat,
"very weak states are more likely to bandwagon with the rising threat"; buck-passing after Mearsheimer, "particularly
common in multipolar" systems).

| Strategy | Id | Spec 04 meaning | Chosen toward |
|---|---|---|---|
| Balance | `balance` | alliances against the threat, arming; a very weak faction seeks a protector | a threat or a runaway leader (12.6) |
| Bandwagon | `bandwagon` | align with the threat: tribute, vassalage, favourable trade | a threat |
| Buck-pass | `buck_pass` | let a third party face the threat | a threat |
| Opportunist | `opportunist` | strike a weakening or distracted neighbour | a threat or an opportunity |
| Hegemonic | `hegemonic` | use superiority to demand submission or tribute | a threat or an opportunity |
| Seclusion | `seclusion` | ignore the threat unless adjacent, fortify | a threat |
| Accommodate | `accommodate` | good relations with a strong but non-hostile power | a threat |

Pairs (reading D-P21): every AI faction A takes every faction B whose threat to A is significant or severe (level 1 or
2, section 11.5), and every B that is no threat but is a neighbour (proximity 0.30 or more) that A outweighs
(superiority above 0) or that is distracted (above 0). A threat pair weighs all seven; an opportunity weighs only
Opportunist and Hegemonic and needs a score of 0.25 or more, else A does nothing about B. Since D-P40 A also takes a B
that is no threat but that A sees as a runaway leader: such a pair weighs Balance as well, with the same minimum score
of 0.25 (section 12.6).

### 12.2 Fit to the situation

    score(k) = W(government, k) x M(traits, k) x fit(k)

Fit is 0..1. It uses the day's threat record (section 11): T the threat, r = P / (P + own) the power ratio, p the
proximity, i the intent, own A's exact BoP and P B's BoP as A estimates it. Game balance, numbers in
`threat_coefficients/default.json` `strategy` (D-P23):

| Term | Formula |
|---|---|
| weakness w | clamp((r - 0.75) / 0.15): 0 while B is under 3 times A, 1 from 9 times ("very weak", Walt) |
| superiority | clamp((own / P - 1.5) / 1.5): 0 below 1.5 times B, 1 from 3 times |
| lowBop | clamp(1 - own / 40) |
| advantage | clamp(2 x (1 - r)): 1 while A is at least as strong |
| distraction | 1 when B is at war with a third faction; else 0.5 when B's 30-day trend falls (shown from trade-agreement intelligence up, D-P15); else 0 |
| partners | A has an ally or defensive-pact partner other than B, or a contact (a relation) that also feels B as a significant threat or also sees B as a runaway leader (12.6) |
| others exposed | another faction closer to B than A (higher proximity) feels B as a significant threat |
| runaway R | how far B runs ahead of every other faction A knows, 0..1; 0 unless B is a runaway leader in A's eyes (section 12.6, D-P40) |

| Strategy | fit |
|---|---|
| Balance | toward a threat: max(T, R) x (1 - w) x (0.6 + 0.4 x partners); toward a faction that is no threat: R x (1 - w) x (0.6 + 0.4 x partners) |
| Bandwagon | T x max(w, 0.5 x lowBop) x (0.5 + 0.5 p) |
| Buck-pass | others exposed ? T x (1 - p) : 0 |
| Opportunist | p x distraction x advantage |
| Hegemonic | p x superiority |
| Seclusion | T x (1 - p) |
| Accommodate | r x (1 - i) |

Balance chosen while w > 0 is shown as "seeks a protector" (D-P25): a weak faction balances by leaning on allies
rather than by arming alone.

**Worked example** (spec 04 test "a weak faction next to a strong hostile one chooses Bandwagon or seeks a protector";
unit test `StrategyTest#workedExampleAWeakFactionSeeksAProtectorOrBandwagons`). A is a Clan Chiefdom (weights
balance, bandwagon, opportunist 1.5, section 12.3) with BoP 15, no traits. B is estimated at 70, proximity 0.7,
offense 0.8, intent 0.6.

- r = 70 / 85 = 0.8235; T = 0.30 x 0.8235 + 0.25 x 0.7 + 0.20 x 0.8 + 0.25 x 0.6 = 0.7321 (severe)
- w = (0.8235 - 0.75) / 0.15 = 0.4902; lowBop = 1 - 15 / 40 = 0.625, half of it 0.3125 < w
- Bandwagon: 0.7321 x 0.4902 x (0.5 + 0.35) x 1.5 = **0.4575**
- Balance with an ally: 0.7321 x 0.5098 x 1.0 x 1.5 = **0.5598**; alone: x 0.6 = **0.3359**
- Accommodate 0.8235 x 0.4 = 0.3294; Seclusion 0.7321 x 0.3 = 0.2196; Buck-pass, Opportunist, Hegemonic 0
- With an ally A seeks a protector (Balance 0.5598 > 0.4575); alone it bandwagons (0.4575 > 0.3359).

### 12.3 Weights and traits

W comes from `strategy_weights/<government>.json` (generated by `tools/textgen/power.py`): every weight other than 1
cites Historical Basis section 16 (`basis-strategies B<n>`, `basis-<government> S<n>` or `basis-goals G<n>`) and
the validator and `StrategyTest#everyGovernmentHasWeightsWithABasisOrAnUnverifiedNote` refuse one without. Mining
Free Town has none and an `UNVERIFIED` note (no foreign policy of the town itself in the sources read). No government
weighs Buck-pass: no source read documents it for any model.

M = product of the government traits' multipliers x clamp(product of the leader traits' multipliers, 0.6, 1.6)
(spec 04 3.1: "Leader traits shift weights within bounds"). From `trait_modifiers/` (game design, D-P24):

| Trait | Kind | Multipliers |
|---|---|---|
| Militaristic | government | balance 1.3, opportunist 1.3 |
| Expansionist | government | opportunist 1.3, hegemonic 1.2 |
| Isolationist | government | seclusion 1.5, buck_pass 1.3 |
| Mercantile | government | accommodate 1.4 |
| Ambitious | leader | opportunist 1.3, hegemonic 1.2 (and perception -0.15, section 10.3) |
| Cautious | leader | balance 1.2, bandwagon 1.2, opportunist 0.8 |
| Wise | leader | balance 1.2 |
| Greedy | leader | bandwagon 1.2 |
| Cruel | leader | opportunist 1.3 |
| Paranoid | leader | none (perception +0.20, section 10.3) |

Honor-bound is a rule, not a multiplier (section 12.4).

Goals (Phase 3b, D-P26). Spec 04 section 3 names two goals as drivers: Opportunist "Raiding goal", Hegemonic
"High-BoP factions with the Hegemony goal". M is also multiplied by `threat_coefficients` `strategy.goals`: primary
goal Raiding and Tribute x 1.3 for Opportunist, primary goal Hegemony x 1.3 for Hegemonic; as a secondary goal half
the shift (1 + 0.3 x 0.5 = 1.15). The sizes are game design. Unit test `StrategyEffectsTest#goalsShiftStrategyWeights`.

### 12.4 Hysteresis and honour

Spec 04 3.1: "Strategies persist for a minimum period unless the threat changes sharply." A kept strategy changes only
when (`Strategies.keepOrSwitch`):

- it is no longer a candidate (blocked, or the pair turned from threat to opportunity); or
- the threat moved by 0.15 or more since the day it was chosen; or
- 30 days have passed since it was chosen and the best strategy scores at least 1.10 times the kept one.

Honour (spec 04 3.1: "An Honor-bound faction never breaks treaties to change strategy"): a faction that keeps its word
(government trait Honor-bound or leader trait Honorable, the war system's `Wars.keepsWord`) cannot choose Bandwagon
toward B while it holds an alliance or defensive pact with someone at war with B, and cannot choose Opportunist or
Hegemonic toward a faction it holds any treaty with. The record lists what was blocked (`bandwagon:honour`).
Unit test `StrategyTest#anHonourBoundFactionNeverBreaksATreatyToChangeStrategy`.

### 12.5 Daily run, events, API, panel, commands

Each dawn right after the threats (section 11.4), from the same run's full threat list: every AI faction with a
government (player factions decide for themselves), every pair of section 12.1. Saved in `WorldState.strategies`
(key `observer|target`, record `version` 1: strategy, since day, threat at choice, day, threat, score, threat or
opportunity, protector, every candidate's score and every fit, blocked; since D-P40 also the runaway factor, 12.6) and
`WorldState.strategiesDay`; schema stays 2. A pair no longer worked out ends its strategy. An error keeps yesterday's
and is logged (at most 5 times).

`StrategyChangedEvent(observer, target, oldStrategy, newStrategy, score)` fires for every change, a new strategy
(old null) and an end (new null); not on the first run ever (`strategiesDay` -1), so loading an old world announces
nothing. API: `strategy(observer, target)`, `strategies(observer)`, `strategiesToward(target)` (record `StrategyInfo`).

Cost (unit test `StrategyTest#sixtyFactionsCostLittle`, the strategy step alone, average over 50 dawns after 9 warm-up
dawns): 60 factions, 142 pairs with a strategy: **2.06 ms per dawn**. In that random world with the territory module
off the choices were Balance 128, Accommodate 10, Seclusion 3, Buck-pass 1; no opportunity, because proximity without
territory never reaches 0.30 (R-P13). GameTest step 4c logs the real run's time.

Panel: the own faction's Statistics tab shows "How others respond to you" under the threat list: up to 5 met AI
factions with a strategy toward it, most threatening first, "Northmark: balancing against you: looking for allies and
arming (since day 41)". Which strategy is shown only from trade-agreement intelligence up, like the trend (D-P22);
below that "Northmark has chosen a response to you". Config `power.strategies` (default on; needs `power.threat`).

Commands: `/colonynations power strategies <faction>` (each target, strategy, score, since) and
`/colonynations power strategy <observer> <target>` (worked out now: weight x traits x fit = score for every
candidate, what was blocked and why).

### 12.6 Runaway leader (D-P40)

Spec 04 section 4: "A runaway leader (BoP far above others): balancing coalition forms against it; more Defensive
Pacts and Alliances among others." Under the threat rule alone a leader far ahead that is distant and peaceful drew
no Balance in the Phase 4 soak (15.5, R-P23). Scott decided on 2026-12-07 to add a runaway-leader rule (D-P40): "Any
faction far ahead of all others draws balancing and coalitions from those who know it, even if distant and peaceful,
including a strong peaceful player." The rule is a simplification chosen for game play; it departs from Walt's balance
of threat (ground-truth section 3). Its historical background is in Historical Basis section 16, "Balancing a runaway
leader (D-P40)".

The rule (`StrategyDay.Index.runaways`, `Strategies.runaway`, `Strategies.fits`):

```
B is a runaway leader in A's eyes only when B is the faction A estimates strongest (perceived BoP from A's threat
records) and A knows at least one faction besides B
rival = max(the next-highest perceived BoP among the other factions A knows, A's own exact BoP)
R     = clamp((perceived(B) / rival - runawayFrom) / (runawayFull - runawayFrom))      runawayFrom 1.5, runawayFull 2.5
R     = 1 when rival is 0; R = 0 when the rule is off (runawayFrom 0)
```

- **Thresholds.** 1.5 times and 2.5 times are game balance, data in `threat_coefficients/default.json` `strategy`
  (`runawayFrom`, `runawayFull`; generated by `tools/textgen/power.py`, schema updated). `runawayFrom` 0 switches the
  rule off.
- **A third faction.** With only B known, B is a stronger neighbour, not the leader of a field: R is 0.
- **Fit** (12.2). Toward a threat Balance takes max(T, R); toward a faction that is no threat it takes R alone, so the
  pull grows smoothly from 1.5 times (at exactly 1.5 times it is 0). The other fits are unchanged.
- **Candidates.** Toward a faction that is no threat: Opportunist and Hegemonic when it is an opportunity (12.1, as
  before), and Balance when R is above 0. Such a pair needs a score of at least 0.25 (`opportunityMin`, the same
  minimum as an opportunity), else A does nothing about B.
- **Partners** (12.2) also counts a contact (a relation) that also sees B as a runaway leader.
- **Players.** A player's faction can be the runaway leader (the targets include every known faction); only AI
  factions choose (D-P21).
- **Save.** `StrategyRecord` gains `runaway` (0..1, saved; old saves read 0). `threatPair` stays false for a runaway
  pair.
- **Command.** `/colonynations power strategies <faction>` shows such a pair as "a runaway leader" (lang
  `colonynations.command.power.pair_runaway`), next to "a threat" and "an opportunity".
- **Effects.** Balance toward a runaway leader works like any Balance (13.1): armament = threat x 1.0 with its real,
  lower threat (about 0.4 for a distant leader), the opposed treaty value toward the leader (13.3), and coalitions
  (13.9) by the same rule. Two factions that both balance against the same runaway leader share it as a common threat
  (13.3), and a defensive pact or alliance between them needs one standing tier less (the coalition-treaty relief,
  13.3).

Unit test `StrategyTest#theRunawayFactorGrowsFromOneAndAHalfToTwoAndAHalfTimes`: 59 against 40 (1.475 times) gives 0,
80 against 40 (2 times) 0.5, 120 against 40 1, a rival of 0 gives 1. Balance fit toward a faction that is no threat
with R 1: 0.6; with R 0.25 (threat 0.4): 0.15; no R and no threat: 0. Toward a threat with T 0.5: R 0.25 gives 0.3, R
1 gives 0.6. Off at `runawayFrom` 0.

**Worked example** (unit test `StrategyTest#aRunawayLeaderDrawsBalanceEvenWhenDistantAndPeaceful`). Three monarchies:
a at BoP 30, b at 90, c at 30. a knows b (perceived 90; threat 0.225 = 0.30 x power ratio 0.75, proximity 0, intent
0, level low) and c (perceived 30).

- rival = 30 (c, and a's own 30); 90 / 30 = 3 times, so R = 1.
- w = 0 (power ratio 0.75). Balance = 1.5 (monarchy weight, 12.3) x 1 x (1 - 0) x 0.6 (no partners) = **0.9**.
  Balance is the only candidate; it is not "seeking a protector"; the record keeps `runaway` 1 through a save round
  trip.
- Only b known: nothing. c at 64 (b is 1.41 times c): nothing. c at 45 (2 times): R = 0.5, Balance **0.45**.
- With a relation a-c and c also seeing b as a runaway leader: partners, Balance 1.5 x 1 x 1.0 = **1.5**.
- a and c both balance against b: shared threat 0.225 (13.3). The relief applies: a defensive pact between them needs
  Cordial, an alliance Friendly; a non-aggression pact still needs Neutral (unchanged). With a defensive pact a-c they
  form a coalition [a, c] against b (13.9).
- b made a player's faction: still balanced against. The rule off (`runawayFrom` 0): nothing.

The soak before and after the rule is in 15.7.

## 13. Strategy effects and coalitions (Phase 3b; spec 04 section 4 and Rule 9; `power/strategy/StrategyEffects`, `Coalitions`)

### 13.1 Overview

Spec 04 section 4: strategies feed "the war-declaration formula in 01 (the strength-gap term and opportunity term)",
"treaty evaluation in Factions core (the value of allies against a common threat)", "daily Opinion drift" and
"armament policy (guard targets)". Rule 9: "Balancing costs upkeep. Bandwagoning costs tribute and Legitimacy.
Opportunism risks coalitions against you."

| Strategy toward B | What it changes | Its cost (Rule 9) |
|---|---|---|
| Balance | Arms up (13.4); security treaties are worth more with factions that share the threat, less with B (13.3); may join a coalition (13.9) | Armament upkeep every day; Stability falls while it goes unpaid |
| Balance, seeking a protector | Arms half as much; a security treaty with a faction at least as strong is worth more (13.3) | Upkeep, at half |
| Bandwagon | War on B is worth 15 less; peace and trade treaties with B are worth more | Legitimacy target -5; tribute to B every 30 days (13.5) |
| Buck-pass | War on B is worth 5 less; nothing else | None of its own: the threat stays, and no shared-threat value comes from arming or allying (labelled: a missing action is the cost) |
| Opportunist | War on B is worth up to 10 more and B is reviewed for war up to Neutral standing (13.2); security treaties with B are worth less; territory drive up | Others see it as predatory (13.7), which raises their threat and their Balance fit: "risks coalitions against you" |
| Hegemonic | As Opportunist, up to 8 more; a far weaker B gives in to the ultimatum and pays tribute (13.2; since Phase 3c it becomes a vassal, 14.4) | The same |
| Seclusion | Arms half as much; war on B is worth 5 less; territory drive down | Upkeep, at half; less expansion |
| Accommodate | War on B is worth 15 less; peace and trade treaties with B are worth more; territory drive slightly down | Slightly less expansion; no shield if B turns hostile (labelled: no number) |

Every number is game balance (D-P27), data in `threat_coefficients/default.json` block `effects`, to be tuned in
Phase 4. What the spec gives is the direction of each effect; the theory behind the directions is cited in
ground-truth section 3. Historical cases of the same behaviours are in Historical Basis section 16 (tribute to a
stronger power: B3, B15; coalitions against a leading power: B2, B9, B13); they illustrate the strategies and are no
source for these sizes.

Only AI factions have strategies (D-P21), so only AI factions get these effects. A player's faction is affected from
outside: AI factions arm, ally, form coalitions against it and judge its treaty proposals by these rules (spec 04
open decision 3, default kept: coalitions form against a player's faction "under the same rules as against AI
factions").

### 13.2 War: the strategy term, the review, power transition

The government module's declaration value (government design 18.4) gains one term:

```
D = V x P x J x (War Support / 100) x A - G - W - Pen + S
S = effects.war[strategy of the attacker toward the target] x k   + transition
k = min(1, the strategy's score) for Opportunist and Hegemonic, 1 otherwise
```

| Attacker's strategy toward the target | S |
|---|---|
| Opportunist | +10 x min(1, score) |
| Hegemonic | +8 x min(1, score) |
| Balance | 0 (balancing is defensive) |
| Seclusion, Buck-pass | -5 |
| Bandwagon, Accommodate | -15 |

The spec's "strength-gap term" is G, unchanged, and already uses each side with its allies. Reading (D-P28): the
"opportunity term" is S for Opportunist and Hegemonic, because their score already measures the opportunity
(superiority, distraction, proximity; section 12.2). `Wars.Plan` reports S as `strategy`.

**Review.** The war review (government design 18.4) looks at rivals it stands Unfriendly or Hostile with. A faction
it follows Opportunist or Hegemonic toward is also reviewed while the standing is Cold or Neutral
(`effects.preyStanding`, D-P29), never at Cordial or better. The plan still needs D at the threshold (8), the hard
rules still hold (honour, truce, treaties' penalties), and without a casus belli J is 0.5 and Pen 15. A target whose
own chance is below 0.3 gives in to the ultimatum and pays the goal's term instead of fighting: this is how a
Hegemon "demands tribute from weaker neighbours" until Phase 3c adds the vassal treaty. Since Phase 3c the ultimatum
demands the vassal treaty, and tribute only while `power.vassals` is off (section 14.4).

Worked numbers [StrategyEffectsTest#strategiesMoveTheWarDeclarationValue]: an attacker with a `broken_treaty`
grievance and goal `tribute` has D = base. Opportunist with score 0.6: base + 6.0. Hegemonic with score 1.2: base +
8.0. Bandwagon or Accommodate: base - 15. Seclusion or Buck-pass: base - 5. Balance: base.
[`#aHegemonPressesANeutralNeighbourIntoSubmission`]: five hamlets against one, standing Neutral, a grievance: no review
without a strategy or with Balance; with Hegemonic the target yields to the ultimatum, which now demands a vassal
treaty (it becomes the Hegemon's vassal, section 14.4); with `power.vassals` off it falls back to tribute.

**Power transition.** Spec 04 section 4: "A declining former leader (`UNVERIFIED` power-transition label): higher
war risk when a challenger approaches parity". The theory is cited in ground-truth section 3 (Organski 1958, through
an encyclopedia; the book was not read). transition = +5 when all hold:

- the attacker's own BoP divided by the target's BoP as the attacker believes it is within 0.8 to 1.25;
- over the 30-day trend one of the two rises and the other falls (5 BoP points, the trend arrow's threshold);
- the one falling is the one ahead (a rising challenger meets a declining leader; either may strike: the challenger,
  or the leader preventively);
- the attacker knows the target's trend: trade-agreement intelligence or better (D-P15).

[`#powerTransitionRaisesTheWarValueNearParity`]: own 45 against a believed 50 (ratio 0.9), the challenger rising and
the leader falling: +5 for either side; a believed 70 (ratio 0.64): none; the one ahead rising: none.

### 13.3 Treaties and opinion: the common threat

Shared threat of A and B = the largest min(threat C poses to A, threat C poses to B) over every third faction C both
perceive as a significant or severe threat (`StrategyEffects.sharedThreat`, `sharedThreats`). Since D-P40 it also
counts a runaway leader C that A and B both follow Balance toward (12.6): the min of their two records' threat (0.225
in the worked example of 12.6). It raises pact value (security x shared threat, below) and drives the "Common enemy"
opinion drift like any shared threat.

Added to V_goals when A judges a treaty with B (`Diplomacy.evaluate` for a player's proposal, `AiDiplomacy.value`
between AI factions); security, peace and trade are the treaty's own factors (`treaties/*.json`):

```
+ security x shared threat x 1.0
+ (peace + trade) x 0.5          when A bandwagons with or accommodates B
+ security x threat x 0.5        when A seeks a protector against a third faction and B's BoP is at least A's
- security x 1.0                 when A balances against B (not as a protector seeker) or follows Opportunist or Hegemonic toward B
```

[`#aSharedThreatRaisesTreatyValueAndOpinion`]: A feels C at 0.7, B at 0.5: shared 0.5. An alliance or defensive pact
(security 8) is worth 4.0 more to both, a non-aggression pact (security 3) 1.5, a trade agreement nothing. With A
seeking a protector against C (threat 0.7) and B stronger: the defensive pact is worth 4.0 + 8 x 0.7 x 0.5 = 6.8.
This is how Balance "seeks alliances against the threat; signs Defensive Pacts" and how a weak faction "seeks a
protector" (D-P25): the AI's own treaty rounds propose what is now worth more; nothing is forced.

**Coalition-treaty relief (D-P40).** When both sides follow Balance toward the same third faction (any Balance, toward
a threat or a runaway leader; `StrategyEffects.commonBalance`), a treaty listed in `effects.coalition.relief` needs one
standing tier less: a defensive pact Cordial instead of Friendly, an alliance Friendly instead of Allied
(`ProposalEvaluator.required`, through `ProposalEvaluator.Context.commonBalance()`, default false). Shipped list
`["defensive_pact", "alliance"]`; an empty list switches the relief off. Prerequisite treaties still apply (a
defensive pact still needs a non-aggression pact), and the daily withdrawal check (two tiers below the treaty's own
standing) is unchanged. A player has no strategy records, so a player's proposals get no relief. This is a reading of
spec 04 section 4 ("more Defensive Pacts and Alliances among others") and game balance, added because the soak with
the runaway rule alone showed balancing but no coalition (15.7). It also applies between factions that balance
against a threatening leader (R-P24). Flagged to Scott as a reading he may reverse (D-P40).

**Opinion drift.** Spec 04 section 4: "A shared threat: former rivals become friendlier: Opinion drift up". Every
pair with a relation carries a "Common enemy" opinion modifier that moves by at most 0.5 a day toward 20 x shared
threat and fades by the same once nothing is shared. Shared 0.5: +0.5 a day up to +10 after 20 days; gone 20 days
after the threat ends. It applies to a player's faction too (its threats are worked out like any other's).

### 13.4 Armament and its upkeep

```
armament a = max over the faction's strategies of threat x (Balance 1.0 | Balance as protector seeker 0.5 | Seclusion 0.5), 0..1
war strength factor  x (1 + 0.10 x a)      (Wars.factor: battles, sieges, and through the host the military pillar)
defence need weight  x (1 + 1.0 x a)       (simulated towns build defences sooner; WorldSim)
upkeep = 0.2 emeralds x a x max(1, settlements held) per day, from the treasury, then the capital's purse
unpaid: Stability target -3 x a until it is paid again
```

[`#balancingArmsUpAndCostsUpkeep`]: Balance toward a threat of 0.7 with two hamlets: armament 0.7, strength 6.0 x
1.07 = 6.42, defence need x 1.7, upkeep 0.2 x 0.7 x 2 = 0.28 emeralds a day (a hamlet's purse earns 1.75 a day). A
faction with no money and armament 1.0: Stability target -3.

Spec 04 says "armament policy (guard targets)". Simulated towns have no guards to count, so the policy acts on their
defence buildings and on war strength; real (materialized) AI colonies get no extra guards from it yet (R-P16).
Because war strength feeds the military pillar, an arming faction's Balance of Power rises by up to 10% of its host
term, which its neighbours perceive: the spec's "arms buildup" between rising neighbours (bounded, labelled).

### 13.5 The costs of bandwagoning

Rule 9: "Bandwagoning costs tribute and Legitimacy." While a faction bandwagons with anyone:

- Legitimacy target -5 (`GovState.stance`, added in `GovStats.target`);
- every 30 days it pays each AI faction it bandwagons with min(20, 5% of its funds) emeralds (`Treasury.spend`, into
  the receiver's treasury; ledger entry "tribute").

[`#bandwagoningCostsTributeAndLegitimacy`]: funds 122: tribute 6.1 emeralds, again 30 days later. A player's faction
receives none yet (R-P15): paying a player needs the tribute treaty of Phase 3c; the Legitimacy cost applies anyway.
Since Phase 3c a player lord receives treaty tribute by caravan (section 14.3); this standing tribute still goes to AI
lords only, and it skips a lord the faction already pays under a treaty.
This is the simple, standing form of "tribute, vassal treaty, favorable trade"; favourable trade is the treaty value
of 13.3.

### 13.6 Territory drive

Spec 03's hook `TerritoryInputs.balanceOfPower` (a multiplier on a faction's expansion drive, 1 until now) answers,
from an immutable map rebuilt each dawn:

```
clamp(1 + 0.15 x best Opportunist or Hegemonic score (at most 1) - 0.15 if it secludes itself from anyone
        - 0.05 if it bandwagons with or accommodates anyone, 0.8, 1.2)
```

[`#strategiesMoveTheTerritoryDrive`]: Opportunist score 0.8: 1.12; Hegemonic score 2.4: 1.15; Seclusion and
Bandwagon together: 0.80.

### 13.7 Predatory intent

Rule 9: "Opportunism risks coalitions against you." A faction that follows Opportunist or Hegemonic looks more
hostile the next dawn (section 11.2): +0.3 intent toward its target, +0.1 per other target (at most 0.2) toward
everyone else. More intent is more threat, and more threat is a better fit for Balance, so its neighbours arm, ally
and may form a coalition (13.9). AI observers know another faction's designs on them; a player's faction learns of
designs on itself only from trade-agreement intelligence up (D-P22), and the count of other victims never includes
the observer. [`#predatoryFactionsLookMoreHostile`].

### 13.8 Daily run, config, save, API, commands, panel

Each dawn after the strategies (`PowerService.effects`): stances, upkeep, tribute, opinion drift
(`StrategyEffects.day`), the drive map, coalitions. Money and opinion move once per day (`WorldState.effectsDay`):
`/colonynations power now` works the stances out again but charges nothing a second time. Config
`power.strategyEffects` (default on; needs `power.strategies`): off, every hook answers "no effect", stances are
cleared, the "Common enemy" modifier fades, coalitions end, and behaviour is Phase 3a's.

Save (schema stays 2): `GovState.stance` (armament, legitimacy, stability) and `tributeDay`, `WorldState.coalitions`,
`coalitionsDay`, `effectsDay`; the opinion modifier lives in the relation.

API: `coalitions()` (record `CoalitionInfo`: id, target, members, formed day), `strategyStance(factionId)`. Commands:
`/colonynations power coalitions`; `/colonynations power strategies <faction>` ends with the faction's stance
(armament, Legitimacy and Stability shifts, territory drive).

### 13.9 Coalitions

Spec 04 section 4: "A runaway leader (BoP far above others): balancing coalition forms against it; more Defensive
Pacts and Alliances among others." Definition (D-P30): the factions that follow Balance toward the same target,
grouped by the alliances and defensive pacts running among them (connected groups); a group of at least 2
(`effects.coalition.minMembers`) is a coalition against that target. Found each dawn (`Coalitions.run`), saved with
an id that is kept while the group shares a member with the day before. Since D-P40 the target may also be a runaway
leader (12.6), and factions that balance against the same target sign the treaties in `effects.coalition.relief`
(defensive pact, alliance) one standing tier sooner (the coalition-treaty relief, 13.3).

`CoalitionFormedEvent(coalitionId, targetId, memberIds)` (spec 04 public API "Coalition formed") fires once per new
coalition, with a ledger entry; not on the module's very first run in a world. Membership changes and endings are
saved and fire no event. A coalition is a description of what the treaties already do: its members are bound to
defend each other by their pacts (government design 18), and each already values pacts with the others more (13.3).
It adds no rule of its own.

Panel: the own faction's Statistics tab lists coalitions against it under "How others respond to you", naming only
members the player has met ("Coalition against you: Northmark, Eastvale, bound by alliances (since day 52)"; with
unmet members "... and 1 more you have not met"). A coalition none of whose members the player has met is not shown.

[`#factionsBalancingTheSameTargetAndBoundByTreatiesFormACoalition`]: a, b, c, d all balance against t; a-b allied,
b-c in a defensive pact, c-d only trading: coalition {a, b, c}; d joins by a pact (same id, changed); the alliance
ends and b stops balancing: {c, d}; the last pact ends: dissolved; a new alliance: a new coalition, announced.
GameTest step 4c checks on the real server that the effects ran with the strategies, that every balancing or secluded
faction is armed, that the territory hook stays within 0.8 to 1.2, and logs how many factions are armed and how many
coalitions exist.

## 14. Tribute and vassal treaties (Phase 3c; spec 04 sections 3 and 4; `diplomacy/Subordination`)

Spec 04 section 3: Bandwagon "aligns with the threat: tribute, vassal treaty, favorable trade"; Hegemonic "uses
superiority to demand vassalage or tribute from weaker neighbors". Section 4: a weak faction next to a strong hostile
one ends in "bandwagoning through tribute or vassal treaty, or seeking a protector". Phase 3b built the standing form
of tribute (13.5) and the ultimatum for tribute (13.2). Phase 3c adds two treaties of submission (`subordinate` in the
treaty data), so that Bandwagon and Hegemonic can end in a treaty and a player's faction can receive tribute (R-P15).

| | Tribute treaty (`tribute_treaty`) | Vassal treaty (`vassal_treaty`) |
|---|---|---|
| Made by | a proposal the other side accepts, at any standing (minimum Hostile) | only a war's peace term or an accepted ultimatum; never proposed (`proposable` false, D-P34) |
| Term | 120 days | permanent, not renewable |
| Includes | nothing | alliance, open borders, trade agreement, non-aggression, defensive pact, tribute treaty |
| Factors | peace 2 (risk 2) | security 4, independence -6 |
| Opinion when signed; opinion and trust when broken | +5; -30, -25 | 0; -60, -50 |
| Tribute | 5% of the payer's funds, at most 20 emeralds, every 30 days | 10%, at most 40, every 30 days |
| Value to lord / payer (14.2) | +10 / -8, +24 more while the payer bandwagons | not weighed (never proposed) |
| Revolt (14.3) | none | an AI vassal at 0.9 x its lord's BoP |
| Per lord | no limit | at most 4 vassals (D-P36) |

Every number is game balance (D-P33), data in `treaties/tribute_treaty.json` and `treaties/vassal_treaty.json`
(generated by `tools/textgen/content.py` `TREATIES`, schema `schemas/treaty.schema.json`). `tools/validate_data.py`
checks that a subordinate treaty has `tributeShare` and `tributeMax` above 0, that no other treaty carries tribute
fields, that only a subordinate treaty may be unproposable, and that the peace term `vassal_treaty` has the subordinate
treaty of that id. Historical cases of tribute and vassalage are in Historical Basis section 17; they illustrate the
treaties and are no source for these sizes.

### 14.1 Lord

`Treaties.sign` sets `Treaty.lord` = `Subordination.stronger`: the side with the higher Balance of Power
(`state.power`) on the day of signing; the war system's strength (`Wars.strength`) when either side has no Power Index
record; a tie goes to the lower id. The lord stays the same for the treaty's life. If a saved lord is missing or is not
a party, `Subordination.day` works it out again. Spec 04 does not say who is lord in a tribute treaty: D-P32.

### 14.2 Value

`Subordination.value` is added to V_goals in `Diplomacy.evaluate` (a player's proposal) and `AiDiplomacy.value`
(between AI factions), after the strategy value of 13.3:

```
lord    + lordValue 10
payer   + payerValue -8   + bandwagonValue 24 while the payer's saved strategy toward the lord is Bandwagon (net +16)
```

It is 0 for every other treaty and while the feature is off (14.7). An embargo and a government's `allowedTreaties`
list do not stop a treaty of submission (D-P35). The vassal treaty is never offered: `ProposalEvaluator` refuses it
with reason `NOT_OFFERED` (`colonynations.reason.not_offered`), and the treaty composer and the talk options leave it
out (and the tribute treaty too while the feature is off).

AI proposals (`AiDiplomacy.tributeFits`, D-P39): an AI faction puts a tribute treaty forward only when the weaker side
bandwagons toward the stronger. Demands backed by force go through ultimatums and war (14.4).

Found with the shipped data: between hostile factions (base opinion -80, trust 10) neither side accepts a tribute
treaty. The payer's terms are +19.0 and the lord's +11.6, but the relation counts -26.0 for each. A hostile Hegemon
therefore gets submission through war (14.4), and a bandwagoner still pays Phase 3b's standing tribute (13.5).

### 14.3 Daily run

`DiplomacyService.onNewDay`, after treaties expire, sets `Subordination.enabled` (14.7) and runs `Subordination.day`
over every running treaty of submission:

1. Switched off, or a side has ended: the treaty is withdrawn without penalty.
2. Revolt (D-P38): an AI vassal whose BoP is at least `revoltRatio` (0.9) x its lord's breaks the treaty, unless it
   keeps its word (`Wars.keepsWord`: an Honor-bound government or an Honorable ruler). `Treaties.breakTreaty` applies
   the break opinion and trust, and the lord gains the casus belli `broken_treaty`. Ledger
   `colonynations.ledger.revolt`.
3. Payment: every `tributeDays` (30) after signing or after the last payment, the payer pays
   min(tributeMax, tributeShare x `Treasury.funds(payer)`) through `Treasury.spend` (treasury currency, then the
   capital's purse). Ledger `tribute_paid`.

Where a payment goes:

| Lord | Receives |
|---|---|
| AI faction | into its treasury (`Treasury.income`) |
| Player's faction with a government | owed as `GovState.tributeDue`, delivered by a PAY caravan together with ransoms (`GovernmentService.deliverRansoms`, message `colonynations.diplomacy.tribute_sent`) |
| Player's faction without a government | into its abstract treasury |

A player's faction that pays is told (`colonynations.diplomacy.tribute_paid`) and pays from its abstract treasury
(R-P20). Phase 3b's standing Bandwagon tribute (`StrategyEffects.day`, 13.5) skips a lord the faction already pays
under a treaty.

**Worked example** [`SubordinationTest#tributeIsPaidEveryThirtyDaysInsteadOfTheStandingTribute`]: the payer's funds
are 1000; 5% is 50, capped at 20. It pays on day 30 (payer 980, lord 20), nothing on day 59, and again on day 60
(lord 40). The payer also bandwagons with the lord but pays no second, standing tribute. A player lord: the 20 are owed
(`tributeDue`) and sent by caravan; without a government, 20 go into its abstract treasury. Under a vassal treaty the
payment is 10%, capped at 40.

### 14.4 War goals and peace terms

`tools/textgen/war.py` makes the war goals `vassalization` (V 90, score needed 75, term `vassal_treaty`) and
`release_vassal` (V 40, score 30) and their peace terms available: `vassal_treaty` (acceptance cost 60, "The loser
swears fealty: a vassal treaty with the winner as lord.") and `release_vassal` (30). Government design 18.2 listed them
as waiting for this module.

- `Wars.goalsFor`: goals of submission may be fought for with any casus belli the attacker holds, or none.
- `Wars.check` answers "vassal": no war between a lord and its vassal while the treaty binds them. A vassal must
  revolt (break the treaty) first.
- `Wars.submissionRefused`: "goal" for either goal while the feature is off. Vassalization: "vassal_player" when an AI
  faction attacks a player's faction (an AI never makes a player's faction its vassal, spec 02 default, D-P37);
  "vassal_goal" when the attacker is itself a vassal, the target already serves it, the attacker already holds
  `maxPerLord` (4) vassals, or an AI attacker is not Hegemonic toward the target (`StrategyEffects.hegemonicToward`).
  Release of a vassal: "vassal_goal" unless the defender holds a vassal other than the attacker; the term frees the
  loser's vassal whose capital lies nearest the winner's (ledger `released`). Lang keys
  `colonynations.war.refused.vassal`, `.vassal_goal`, `.vassal_player`.
- Applying `vassal_treaty` (`Wars.applyTerm` -> `Subordination.submit`) first withdraws every running treaty of
  submission of the vassal, as lord or as payer, without penalty (no chains, D-P36), then signs the vassal treaty with
  the winner as lord (ledger `submitted`).

The Hegemon's ultimatum (13.2, `Wars.review`) now demands the vassal treaty (the goal `vassalization` is worth 90,
tribute 40); with `power.vassals` off it falls back to tribute.
[`StrategyEffectsTest#aHegemonPressesANeutralNeighbourIntoSubmission`]: the far weaker Neutral target yields, becomes
the Hegemon's vassal, and `Wars.check` then answers "vassal" both ways; with the feature off the same review takes
tribute (a fifth of 50 paid).

### 14.5 Pillar and intelligence

Spec 04 section 1.1 lists vassals in the diplomacy pillar. `bop_weights/default.json` treaty weights (2.4):
`vassal_treaty` 1.0 (it includes an alliance and counts like one for both sides), `tribute_treaty` 0.2 (like a trade
agreement). Intelligence (10.1, `treatyIntelligence`): a vassal treaty gives alliance level, a tribute treaty trade
level. A lord and its vassal see each other's exact Balance of Power as allies do (D-P2,
`FactionPanelService.mayKnowPower`). Coalitions count the vassal treaty as a binding treaty (`StrategyDay.BINDING`,
13.9), and leader bias leaves a lord and its vassal alone as it does partners (`Perception.ALLIED`, 10.3). Game
balance, data from `tools/textgen/power.py`.

### 14.6 Honour

Spec 04 GameTest: "Honor-bound factions never break treaties to change strategy". A faction that keeps its word
(`Wars.keepsWord`):

- cannot choose Bandwagon toward a faction while it holds an alliance or defensive pact with someone at war with that
  faction (12.4, Phase 3a);
- never breaks a treaty opportunistically in AI diplomacy (`AiDiplomacy.decide`; before Phase 3c an AI faction with
  the "opportunistic" personality could break a treaty it no longer valued, whatever its traits);
- never revolts against its lord (14.3).

[`SubordinationTest#anHonourBoundFactionNeverBreaksATreatyItNoLongerWants`,
`#aStrongVassalRevoltsUnlessItKeepsItsWord`].

### 14.7 Config, save, API, commands, panel

Config `power.vassals` (default true; needs `power.enabled`). The flag the code reads, `Subordination.enabled` =
`power.enabled` and `power.vassals`, is set each dawn; `NationsService.clear` resets it. Off: no treaty of submission is
offered or signed, both war goals are refused, the Hegemon's ultimatum asks for tribute, and running treaties of
submission end without penalty at the next dawn.

Save (schema stays 2): `Treaty.lord`, `Treaty.paidDay`, `GovState.tributeDue`. No API call or event is added.

Command: `/colonynations power strategies <faction>` adds a line (`colonynations.command.power.submission`): the
faction's lord, its vassals, and its tribute treaties as lord and as payer.

Panel: the treaty list marks who pays under a treaty of submission ("Tribute Treaty (they pay you tribute)" or "(you
pay them tribute)", `colonynations.panel.treaty_lord_you` / `_them`). The treaty composer shows what the tribute treaty
would mean for the player's faction (`colonynations.gui.tribute_receive` / `tribute_pay`: share, cap and days).

### 14.8 Tests

`SubordinationTest` (7): `theDataDescribesBothTreaties`, `theStrongerSideIsLordAndABandwagonerOffersTribute`,
`tributeIsPaidEveryThirtyDaysInsteadOfTheStandingTribute`, `aHegemonMayDemandVassalageAndTheVassalServesItsLord`,
`aStrongVassalRevoltsUnlessItKeepsItsWord`, `anHonourBoundFactionNeverBreaksATreatyItNoLongerWants`,
`switchedOffTreatiesOfSubmissionEndWithoutPenalty`. 476 unit tests pass.

GameTest `PowerStrategyGameTests` (batch `colonynations_power`, X 72000, Z 95000): spec 04's two strategy tests on the
real server, through `PowerService.computeNow` (index, threats, strategies, effects), then the treaties of submission:

1. A weak Clan Chiefdom (1 hamlet, population 3) next to a strong hostile Monarchy (6 towns, population 80, goal
   `territorial_expansion`): the threat is significant or severe, and the weak one chooses Bandwagon, or Balance seeking
   a protector.
2. An Honor-bound copy whose ally is at war with the Hegemon: not Bandwagon (blocked `bandwagon:honour`), and its
   alliance is intact after an AI decision.
3. Tribute: the stronger side is lord, and the payment is made 30 days on.
4. Vassalage: the Hegemon may demand it; the peace term makes a vassal (its tribute treaty is replaced); no war between
   them; at equal strength the plain vassal revolts (the lord gains `broken_treaty`) and the Honor-bound one keeps its
   oath.

GameTest hook `PowerService.testProximity` (static, null in play) pins proximity 0.7 for the test's pairs (the worked
example's value, 12.2), so the result does not depend on terrain sampling; the territory module's proximity has its
own GameTest.

Prototype numbers with the shipped data (a pure run, other factions present): BoP weak 4.39, strong 77.5; threat of
the strong to the weak 0.886, level 2 (power 0.954, proximity 0.7, offense 0.9, intent 0.98: goal
`territorial_expansion`, distrust, hostile opinion); weak toward strong: Bandwagon 1.130, Seclusion 0.266, Accommodate
0.019; the Honor-bound one: Balance seeking a protector 0.948; strong toward weak: Hegemonic 1.4. On the GameTest
server (PR 57's first CI run, with the other tests' factions in the world): BoP weak 1.42, strong 53.38; threat 0.864,
level 2 (power 0.974, proximity 0.700, offense 0.760, intent 0.980); weak toward strong: Bandwagon 1.102, Seclusion
0.259, Accommodate 0.0195; the Honor-bound one: Balance seeking a protector, Bandwagon blocked `honour`, its alliance
intact after an AI decision; tribute on day 30: 12.2 of funds 244.0 (5%); the vassal steps as listed above. Lines
`[colonynations-test] power:` in the log.

## 15. Balance and soak (Phase 4; spec 04 deliverable 6; `FactionSoakTest`)

Spec 04 deliverable 6: "200 in-game days, 10 factions. One faction is given a large economic head start. Report
whether a balancing coalition forms against it, which strategies were chosen, wars, treaties, and tick cost." Phase 4
adds this soak to `FactionSoakTest` (the pure soak of spec 02, the government phases and spec 03). Its first run
changed no mod code and no size (15.6). Sections 15.1 to 15.6 are the record of that run, before the runaway-leader
rule. Scott then decided on 2026-12-07 to add the rule (D-P40, section 12.6); with it and the coalition-treaty relief
(13.3) the version is 0.36.0-power4, and the run after the rule is in 15.7.

### 15.1 What runs each day, and in which order

New overload `FactionSoakTest.run(seed, days, events, forcedWars, territory, power, headStart)`. With `power` on, a
soak day runs:

1. what the earlier soaks run, in their order: goals, a new site, the simulated towns, relation drift, the territory
   engine and its borders (`BorderDay`), treaty expiry and the AI's diplomacy (`AiDiplomacy.day`);
2. the treaties of submission (`Subordination.day`: tribute, revolts), right after the AI's diplomacy;
3. wars, successions, the government day (`GovernmentDay.run`) and the faction network;
4. spec 04's pipeline: the Power Index (`PowerDay.run`), the threats (`ThreatDay.runFull`), the strategies
   (`StrategyDay.run`), their effects (`StrategyEffects.day`), the drive map into `TerritoryInputs.balanceOfPower`,
   and the coalitions (`Coalitions.run`).

This mirrors the server. `PowerService` runs the pipeline in the same order after the government day, on the ticks
after the dawn tick that carries every other module's day (section 5), and `DiplomacyService.onNewDay` runs
`Subordination.day` after treaties expire (14.3). The strategies chosen at the end of one day therefore steer the next
day's diplomacy, wars and borders, as they do in play.

`headStart` is a faction index (-1 for none): that faction gets the head start on day 0 (15.2) and is the "leader"
the report follows. The older overloads pass `power` off and no head start, so the other soaks roll exactly as
before. The pipeline sets static hooks (`StrategyEffects.enabled`, `Subordination.enabled`,
`TerritoryInputs.balanceOfPower`); `run` sets them back to their defaults in a `finally` block, so the other tests
see no change.

### 15.2 Stand-ins (labelled)

The soak has abstract towns only and no server, so some inputs are stand-ins:

| Input | In the soak | On the server |
|---|---|---|
| Head start | 2,000 emeralds into the faction's treasury (`Treasury.income`) and 60 more people in its capital on day 0. Both sizes are a soak choice (game balance, no source), large enough to put the faction far ahead on day 1 (15.4) | none |
| Territory input of the index | chunk counts from the soak's own territory engine, worked to the end each day on generated plains terrain | `TerritoryService`'s counts (section 5) |
| Proximity | `BorderEffects.proximity` with the day's adjacency counts (shared border, contested chunks); capital term: the straight distance between capitals in chunks x `TerrainRules.minCost()`, only within 80 chunks | the same formula; the capital term from the `CapitalPath` cost search (territory design 10.2) |
| Outposts | 0 | 0 until spec 05 |
| Guard quality | none: abstract towns only, q = 1 | read from real colonies' guards (2.2) |
| Spies | none | an intelligence source registered by another mod (10.1) |

The soak's capitals stand at least 3,000 blocks (187 chunks) apart, beyond the 80 chunks of the capital term, so
proximity came only from shared borders and contested land.

### 15.3 The test

`twoHundredDaysBalanceOfPowerWithAHeadStart`: 3 seeds x 200 days x 10 AI factions, territory and government events
on. Each seed runs three times:

1. the merchant republic (faction index 5, capital at x 0, z 3000, expansion tier `low_trade`) ahead, pipeline off;
2. the same with the pipeline;
3. the sultanate (index 4, capital at x 0, z 0, the merchant republic's neighbour, expansion tier `high`) ahead,
   with the pipeline.

Asserted: with the pipeline off nothing is recorded; with it on, it ran; the worst Balance of Power day after day 1
takes under 50 ms for 10 factions (a soak limit, game balance; day 1 carries class loading and JIT warm-up and is
left out); every faction's BoP stays within 0..100 and is not NaN, every day. Everything else is reported, not
asserted, because deliverable 6 asks for a report: lines `[power-soak]` in the test output, one per seed and run,
then the sums over the 3 seeds. Each day the report counts every pair's strategy, the coalitions (against the leader
or against others), the highest threat, power term, proximity and intent any observer saw from the leader, how many
observers felt it as a significant threat at once, its rank and BoP, the treaties of submission held, revolts, and
the pipeline's time.

### 15.4 Results

One local run, 2026-12-07 (Linux sandbox); CI's log has its own run. Times are rounded to two places.

The merchant republic ahead, pipeline on:

| | Seed 1 | Seed 2 | Seed 3 |
|---|---|---|---|
| Its BoP on day 1 (strongest other) | 87.92 (63.73) | 92.96 (42.19) | 88.66 (58.4) |
| Days it ranks first | 33 | 195 | 73 |
| Its rank on day 200 (its BoP, strongest other) | 3 (69.95, 84.59) | 2 (69.45, 69.72) | 4 (61.57, 72.38) |
| Highest threat any faction felt from it | 0.4048 | 0.4542 | 0.4051 |
| Its highest power term, proximity, intent | 0.779, 0.0, 0.1341 | 0.8348, 0.0, 0.2079 | 0.7636, 0.0, 0.168 |
| Observers threatened by it at once (most) | 0 | 1 | 0 |
| Strategy-days toward it | none | Seclusion 31 | none |
| Coalitions formed against it, against others | 0, 3 | 0, 3 | 0, 2 |
| Pipeline time in ms: total, worst day after day 1 | 357.71, 6.05 | 175.27, 1.45 | 143.40, 1.45 |

Over the 3 seeds it ranked first on 301 of 600 days. All 8 coalitions formed against other factions (347
coalition-days). Strategy-days over all pairs: Balance 3,394, Seclusion 1,723, Accommodate 633, Hegemonic 20,
Opportunist 12; no Bandwagon, no Buck-pass. No tribute treaty, no vassal treaty, no revolt.

The same seeds and head start, without and with the pipeline (sums over the 3 seeds):

| | Without | With |
|---|---|---|
| Wars declared | 4 | 2 |
| Battles | 13 | 0 |
| Sieges won | 3 | 3 |
| Peace terms | tribute 2, white peace 1 | tribute 2 |
| Ultimatums accepted | 1 | none |
| Treaties signed | 109 | 115 |
| Hostile pairs on day 200 | 4 | 2 |

The tribute peace term is the war system's (government design 18), not the tribute treaty of section 14.

The sultanate ahead, pipeline on:

| | Seed 1 | Seed 2 | Seed 3 |
|---|---|---|---|
| Its BoP on day 1 (strongest other) | 89.11 (60.53) | 90.34 (54.65) | 88.16 (58.53) |
| Days it ranks first | 88 | 58 | 131 |
| Its rank on day 200 (its BoP, strongest other) | 1 (85.47, 70.59) | 1 (69.81, 69.74) | 1 (74.02, 71.73) |
| Highest threat any faction felt from it | 0.6782 | 0.5277 | 0.4732 |
| Its highest power term, proximity, intent | 0.7941, 0.6, 0.9203 | 0.819, 0.5125, 0.186 | 0.7787, 0.0, 0.4992 |
| Observers threatened by it at once (most) | 9 | 1 | 6 |
| Strategy-days toward it | Balance 680, Seclusion 305, Accommodate 160 | Accommodate 32 | Balance 106, Accommodate 60 |
| Coalitions formed against it, against others | 2, 2 | 0, 1 | 0, 3 |
| Wars declared, treaties signed, hostile pairs on day 200 | 1, 39, 2 | 1, 33, 0 | none, 46, 0 |
| Pipeline time in ms: total, worst day after day 1 | 208.10, 14.69 | 158.82, 1.30 | 136.15, 1.57 |

The 2 coalitions against it (seed 1) had at most 2 members and lasted 20 coalition-days in all. Over the 3 seeds: 118
treaties, 2 hostile pairs on day 200; strategy-days over all pairs Balance 3,487, Seclusion 1,668, Accommodate 772,
Hegemonic 6, Opportunist 12, no Bandwagon, no Buck-pass; no tribute treaty, no vassal treaty, no revolt.

The whole soak day with the pipeline on (every module; the territory engine works each day to the end at once, not in
time slices) took at worst 122.95, 105.31 and 110.03 ms after day 1 in the merchant republic's seeds 1 to 3.

### 15.5 What it means

1. **A leader that is distant and peaceful draws no balancing.** The merchant republic started far ahead (BoP 87.92
   to 92.96 against at most 63.73), and no coalition formed against it in any seed. Threat follows Walt's balance of
   threat (11.1): its power term reached 0.8348 but weighs 0.30; its lands touched nobody (proximity 0.0 in every
   seed, and the capitals lie beyond the capital term); its intent stayed at most 0.2079. So its threat (at most
   0.4542) reached the significant level (0.45) for one observer only, in seed 2, and strategies are chosen only
   toward significant threats (12.1). That observer chose Seclusion (31 days): at proximity 0 Seclusion's fit,
   T x (1 - p), is the whole threat, and Balance's fit is no more than that (12.2). Spec 04 section 4 says of a
   runaway leader: "Balancing coalition forms against it". With this leader it did not (R-P23). Scott decided on
   2026-12-07 to add a runaway-leader rule (D-P40 in [risks-and-questions.md](risks-and-questions.md), section 12.6);
   the run with it is in 15.7.
2. **A leader that is a threatening neighbour draws Balance from many, but coalitions stay rare and short.** In seed
   1 the sultanate's threat reached 0.6782 (severe from 0.65), with proximity up to 0.6 and intent up to 0.9203; 9
   observers felt it as a significant threat at once, and they spent 680 strategy-days balancing against it (and 305
   in Seclusion, 160 accommodating it). Yet only 2 coalitions formed against it, of at most 2 members and 20
   coalition-days in all, and none in seeds 2 and 3. A coalition is balancers bound by alliances or defensive pacts
   among themselves (13.9, D-P30); balancers without such treaties are no coalition, however many they are (R-P24).
   For the run after D-P40 and the coalition-treaty relief, see 15.7.
3. **No faction bandwagoned, so the AI made no tribute or vassal treaty.** In 3 seeds x 200 days of either soak,
   Bandwagon was never chosen, no tribute treaty or vassal treaty was signed and no vassal revolted. Bandwagon needs
   a very weak faction (a perceived share from 0.75) or a low own BoP, facing a significant threat (12.2); in the
   soak another strategy was always chosen. A tribute treaty is put forward only toward a power the weaker side
   bandwagons with (D-P39). The rules of both treaties are tested by `SubordinationTest` and the GameTest instead
   (14.8) (R-P25).
4. **The head start faded for the merchant republic, not for the sultanate.** The merchant republic ranked first on
   301 of 600 days and had lost first place by day 200 in every seed (rank 3, 2 and 4): its BoP fell (87.92 to 69.95
   in seed 1) while the strongest other rose (63.73 to 84.59). The sultanate ranked first on 277 of 600 days and was
   first on day 200 in all three seeds. The soak does not show why; the two differ in government, expansion tier
   (`low_trade` against `high`) and neighbours.
5. **The pipeline makes the world calmer.** With the same seeds and head start it halved the wars declared (4 to 2),
   left no battle (13 to 0), raised the treaties signed (109 to 115) and halved the hostile pairs on day 200 (4 to 2).
   The likely reasons, which the soak does not separate: Seclusion and Accommodate (1,723 and 633 strategy-days)
   lower the war value (13.2), and a shared threat raises treaty value and opinion (13.3). R-P17 feared more wars;
   this soak shows fewer.
6. **Cost.** The pipeline took 676.38 ms over the merchant republic's 600 days and 503.07 ms over the sultanate's.
   Its worst day after day 1 was 14.69 ms (the sultanate, seed 1) and 6.05 ms in the merchant republic's runs (seed
   1); the two worst days fell in seed 1, the first runs of the pipeline in the test. In seeds 2 and 3 the worst day
   took 1.30 to 1.57 ms. Every run stayed under the soak's 50 ms limit.

### 15.6 Tuning: none made in the first run

In the first run no size was changed. Why:

- What the soak found follows the rules as designed, not a size out of range. A distant, peaceful leader is no
  threat under the balance of threat (11.1), and a coalition needs treaty links by definition (13.9). Making a
  runaway leader draw balancing whatever its distance and intent would be a new rule, a design choice for Scott, not
  a tuning. Scott decided on 2026-12-07 to add that rule (D-P40, section 12.6); the change and its before and after
  are in 15.7.
- The one earlier risk the soak could measure did not show: with the pipeline there were fewer wars, not more
  (R-P17). R-P21 and R-P22 (vassal cascades, revolts, tribute against small purses) stay unmeasured, because no
  treaty of submission arose (R-P25).
- The soak's world is abstract (the stand-ins of 15.2: no real colonies, guards or spies, a capital term by straight
  distance), so sizes tuned to it alone could mislead play.

The sizes D-P23, D-P27 and D-P33 left "to be tuned in Phase 4" stay as shipped. The findings are listed as R-P23 to
R-P25 in [risks-and-questions.md](risks-and-questions.md). The question they raised for Scott is answered by D-P40;
R-P24 names the levers if play shows coalitions too rare.

### 15.7 After the runaway-leader rule (D-P40)

Tuning changes, with before and after (the roadmap's exit criterion): the runaway-leader rule (12.6; new data
`strategy.runawayFrom` 1.5 and `strategy.runawayFull` 2.5) and the coalition-treaty relief (13.3; new data
`effects.coalition.relief` `["defensive_pact", "alliance"]`). No existing size changed. Same seeds 1 to 3, 200 days, 10
AI factions; "before" is the run of 15.4 (PR 58 commit 5523e32).
`FactionSoakTest#twoHundredDaysBalanceOfPowerWithAHeadStart` now also asserts that the merchant republic draws Balance.

The merchant republic ahead (distant, peaceful), pipeline on, sums over the 3 seeds:

| | Before | After |
|---|---|---|
| Balance strategy-days toward the leader | 0 | 283 (seeds 13 / 218 / 52) |
| Seclusion strategy-days toward it | 31 | 19 |
| Coalitions against the leader | 0 | 0 |
| Coalitions against others | 8 | 6 |
| Treaties signed | 115 | 113 |
| Wars declared | 2 | 1 |
| Hostile pairs on day 200 | 2 | 2 |
| Days the leader ranks first | 301 | 302 |
| Highest threat from it | 0.4542 | 0.4531 |
| Pipeline time in ms: total, worst day after day 1 | 676.38, 6.05 | 714.69, 5.94 |

The sultanate ahead (a threatening neighbour), pipeline on, sums over the 3 seeds:

| | Before | After |
|---|---|---|
| Balance strategy-days toward the leader | 786 (680 / 0 / 106) | 848 (686 / 23 / 139) |
| Seclusion, Accommodate strategy-days toward it | 305, 252 | 359, 243 |
| Coalitions against the leader | 2 (seed 1) | 2 (seed 1) |
| Coalition-days against the leader | 20 | 77 |
| Most members against the leader | 2 | 3 |
| Coalitions against others | 6 | 5 |
| Treaties signed | 118 | 125 |
| Pipeline time in ms: total, worst day after day 1 | 503.07, 14.69 | 505.25, 2.23 |

Without the pipeline nothing changed with the same seeds: wars declared 4 (13 battles), treaties 109, hostile pairs
4. The worst whole soak day (the merchant republic's runs, every module) took 145.56 ms in seed 1 (122.95 before):
machine noise, not the pipeline, whose worst day was 5.94 ms.

**Why still no coalition against the merchant republic.** A temporary diagnostic (not committed) showed that its
runaway window is short. In seed 2 it had 4 balancers on day 25 (R 0.24 to 0.53), 2 on day 50 and none from day 75,
because its lead over the next strongest fell (BoP 92.96 against 42.19 on day 1; about level by day 200, 15.4). Its
balancers stood Neutral or Cordial to each other and held no non-aggression pact. A defensive pact needs a
non-aggression pact first, and among them a non-aggression pact was worth 1 to 6 while an AI proposes only at a utility
of 8 or more. So the ladder (a non-aggression pact, then a defensive pact) is longer than the window. A leader that
stays far ahead (for example a strong player) keeps drawing Balance, shared-threat value and "Common enemy" opinion
drift until pacts follow; the soak's head start does not last long enough to show that.

**Rejected first variant (not committed).** Balance fit max(T, R) toward pairs that are no threat as well: 559
strategy-days toward the merchant republic, still no coalition. Rejected because the pull jumped to the whole threat
(about 0.36 to 0.44) as soon as the leader crossed 1.5 times, a hard switch rather than a ramp. The rule as built uses
R alone toward a faction that is no threat (12.2, 12.6).
