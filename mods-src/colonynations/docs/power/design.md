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
  first day). The spec's other events (threat threshold crossed, strategy changed, coalition formed) come with Phases
  2 and 3.

## 7. Faction panel (spec 04 section 5; `FactionPanelService.power`)

The Statistics tab gains a Balance of Power block:

    Balance of Power 62.4 of 100, rank 2 of 9, rising (+7.1 over 30 days)
    Military [######----] 64.0 (could field 50.0, fields now 78.0)
    Diplomacy [#####-----] 48.5 (...)
    Economics [#######---] 71.2 (...)
    Each pillar compares this faction with every other faction: 100 is the strongest in the world.

- Exact numbers only for the player's own faction and, while an Alliance treaty is in force, for that ally (spec 04
  open decision, default yes; config `power.alliesSeeExact`). For every other faction the tab says the numbers are
  only known for your own faction and your allies, and nothing about its power is in the packet (GameTest step 4c of
  `FactionPanelGameTests`). Estimates with error bands for other factions need intelligence levels: Phase 2.
- Bars are ten cells of `#` and `-` (the default font draws both the same width). The trend line is green when
  rising and amber when falling.
- The own-faction threat list and the world ranking screen need perception: Phase 2. Operators have the ranking by
  command now (section 8).

## 8. Commands, config, data

- `/colonynations power` (operators): the world ranking with each pillar and trend. `/colonynations power faction
  <id>`: pillars, latent and mobilized, and every raw and normalized input. `/colonynations power now`: works it out
  now and says how long it took.
- Config section `power`: `enabled` (true), `alliesSeeExact` (true).
- Datapack `bop_weights/default.json` (generated by `tools/textgen/power.py`, schema `schemas/bop_weights.schema.json`,
  checked by `tools/validate_data.py`: a `default` file must exist, treaty weights must name known treaties and keep
  Alliance > Defensive Pact > Non-Aggression > Trade): pillar weights, latent share, treaty weights, guard rating,
  war record, naval multiplier, trend days and threshold.

## 9. Later phases (spec 04 roadmap)

- **Phase 2, perception and threat**: estimates with error bands by intelligence (no contact 40%, envoys 20%, trade
  agreement 15%, alliance or spy 5%) and leader bias (Paranoid overestimates, Ambitious underestimates); the threat
  score Threat(A from B) = c1 PowerRatio + c2 Proximity + c3 Offense + c4 Intent, with proximity from the territory
  module's adjacency API; the own-faction threat list and the world ranking screen; `threat_coefficients/`,
  `trait_modifiers/`; events threat threshold crossed.
- **Phase 3, strategies**: Balance, Bandwagon, Buck-pass, Opportunist, Hegemonic, Seclusion, Accommodate, weighted by
  the 13 governments (Historical Basis section 16, cited per government), government traits (Honor-bound,
  Militaristic) and leader traits, with hysteresis; effects on the war formula, treaty evaluation, opinion drift,
  armament, and the territory drive hook (`TerritoryInputs.balanceOfPower`); `strategy_weights/`; events strategy
  changed and coalition formed.
- **Phase 4, balance and soak**: 200 days, 10 factions, one with a large economic head start; whether a balancing
  coalition forms, strategies chosen, wars, treaties, tick cost; the spec's GameTests for error bands, the weak
  faction that bandwagons or seeks a protector, and Honor-bound factions that never break treaties.
