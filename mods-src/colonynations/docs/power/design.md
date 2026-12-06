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
vassals (no vassal treaty yet; Phase 3), a shared religion bloc (spec 07), emerald income proper (spec 06). Other mods
add inputs through the API (2.5).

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
marriage alliance 0.5, non-aggression 0.3, trade agreement 0.2, research exchange 0.15, open borders 0.1. Between two
factions only the strongest treaty in force counts. Pass 1 computes every faction's military and economics pillars
without allies; a faction's hard power is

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

Each dawn, after the government day: the server reads guard quality from every real colony and territory counts,
`PowerDay.run` gathers the inputs, computes the index, writes each faction's `PowerRecord` (`WorldState.power`, by
faction id: score, rank, pillars, raw and normalized inputs, and up to 30 days of BoP and funds), drops records of
factions that ended, and returns rank changes, which the server posts as `PowerRankChangedEvent`. An error keeps the
day before's records and is logged (at most 5 times).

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
- Config section `power`: `enabled` (true), `alliesSeeExact` (true), `threat` (true, Phase 2).
- Phase 2: `/colonynations power threats <faction>` (the threats it perceived at dawn, with the four terms, its
  intelligence and the BoP it believes) and `/colonynations power perceive <observer> <target>` (one estimate next to
  the true value).
- Datapack `bop_weights/default.json` (generated by `tools/textgen/power.py`, schema `schemas/bop_weights.schema.json`,
  checked by `tools/validate_data.py`: a `default` file must exist, treaty weights must name known treaties and keep
  Alliance > Defensive Pact > Non-Aggression > Trade): pillar weights, latent share, treaty weights, guard rating,
  war record, naval multiplier, trend days and threshold.

## 9. Later phases (spec 04 roadmap)

- **Phase 2, perception and threat**: built, sections 10 and 11.
- **Phase 3, strategies**: Balance, Bandwagon, Buck-pass, Opportunist, Hegemonic, Seclusion, Accommodate, weighted by
  the 13 governments (Historical Basis section 16, cited per government), government traits (Honor-bound,
  Militaristic) and leader traits, with hysteresis; effects on the war formula, treaty evaluation, opinion drift,
  armament, and the territory drive hook (`TerritoryInputs.balanceOfPower`); `strategy_weights/`; events strategy
  changed and coalition formed.
- **Phase 4, balance and soak**: 200 days, 10 factions, one with a large economic head start; whether a balancing
  coalition forms, strategies chosen, wars, treaties, tick cost; the spec's GameTests for error bands, the weak
  faction that bandwagons or seeks a protector, and Honor-bound factions that never break treaties.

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
Expansion, broken trust"). Each faction's chosen strategy toward the player comes with Phase 3.
