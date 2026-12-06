# 02 Workstream A: nations, settlements, world placement, economy

All numbers are constants in `sim/EconomyRules.java` or datapack fields; the worked examples are asserted by the named unit tests, so they cannot drift from the code.

## A1. Nations

A nation has a culture, a government, two personalities, a capital and settlements (`nation/Nation.java`). AI nations are founded with their first settlement; player colonies become player nations (`nation/PlayerNations.java`, one per colony unless `groupPlayerColonies`).

**Culture choice** for a site (`Founding.chooseCulture`): for each culture, `weight = culture.weight × Σ biomeTags[t]` over the site's biome tags; a culture with any `avoidBiomeTags` tag present is excluded; a culture with no matching tag gets `weight × 0.1`. One culture is drawn by weight with the site's seeded RNG.

**Joining or founding**: with chance `joinChance` (0.35) the settlement joins the nearest nation of the same culture whose capital is within `2 × regionSize` and that has fewer than `maxSettlementsPerNation` (4) settlements; otherwise a new nation is founded. Government is drawn from the culture's weights; two different personalities, the second never one the first dislikes.

**Initial relations** exist only between AI nations whose capitals are within `round(2.33 × regionSize)` (3500 blocks at default), so relations grow with the number of nations, not its square.

## A2. Settlements and tiers

| Tier | Min population | Min buildings | Min Town Hall | Max building level |
|---|---|---|---|---|
| Hamlet | 0 | 0 | 1 | 3 |
| Village | 10 | 6 | 2 | 4 |
| Town | 25 | 12 | 3 | 5 |
| City | 50 | 20 | 4 | 5 |

A settlement rises a tier when it meets all minimums of the next tier, and falls only when below 70% of its current tier's population or building minimum (hysteresis, `Economy.tierFor`).

Starting templates (datapack `settlement_templates`): hamlet pop 3 (Town Hall 1, 2 residences, farmer, builder, lumberjack); village pop 8; town pop 18. A new settlement starts with 7 days of food. Tier roll: town `townChance` 0.10, village `villageChance` 0.30, else hamlet.

## A3. World placement

- World split into regions of `regionSize` (1500) blocks. Per region `rng = forKey(seed, rx, rz)`; with chance `density` (1.0) a site at a random point at least `margin = min(150, regionSize/10)` from the edges.
- No site within `minSpawnDistance` (1000) of world spawn. Of two neighbouring sites closer than `minSettlementDistance` (600) the one with the lower roll wins (deterministic, no ordering effects).
- No site within `minColonyDistance` (500) of any MineColonies colony.
- Existing worlds, `existingWorldMode`:
  - `UNEXPLORED_ONLY` (default, Scott 2026-12-05): inhabited time of 5 chunks (centre and ±48 blocks diagonally) is read from disk; if the sum exceeds `exploredTicks` (1200 = one minute) the region is rejected for good.
  - `ANYWHERE`, or `NEW_WORLDS_ONLY` (nothing is planned if the mod was first run after the world's first day).
- Founding checks on loaded chunks (Materializer): ground height standard deviation ≤ `maxRoughness` 3.5 over an 8-block grid of radius 40, water ≤ `maxWater` 15%, no vanilla structure start/reference within 64 blocks. Ground height looks through trees (logs, leaves, cacti, bamboo, huge mushrooms); only structure pieces at ground level count (mineshafts and other underground structures do not). The planned spot and then every loaded spot on a 24-block grid up to 144 blocks away are tried, nearest first; a site where none fits is tried again a day later.

Worked example (`worldgen/SitePlannerTest`, `sim/SoakTest`): a 9×9-region world with seed 12345 yields 79 settlements in 66 nations.

## A4. Daily economy (`sim/Economy.simulateDay`)

Per resource r in {food, wood, stone, ore, goods, luxury}:

- production `P_r = Σ_buildings produces[r] × level × cultureBonus[r] × moraleFactor`, with `moraleFactor = 0.5 + morale/200`
- consumption: food 1.0, goods 0.2, luxury 0.05 per citizen; wood and stone 0.05 per building level (upkeep)
- `stock_r = clamp(stock_r + P_r − C_r, 0, storageCap)`, `storageCap = 50 + 10 × Σlevels + 60 × warehouse level`
- `need_r = clamp((7·C_r − stock_r) / (7·C_r), 0, 1)` (7-day buffer); `surplus_r = max(0, stock_r − 14·C_r)`

Morale moves 10% of the way to a target each day: `target = 60 + 20(1 − need_food) − 40·starving + (pop ≤ housing ? +10 : −15) + (need_luxury < 0.5 ? +5 : 0)`, clamped 0-100.

Population: famine longer than 3 days loses `max(1, round(2% pop))` per day; morale under 15 for more than 10 days loses 3% (emigration); otherwise, with housing free and 3 days of food, `growth += max(0.25, pop) × 0.01 × morale/100 + 0.05` and each whole point adds a citizen. Below 2 citizens a settlement becomes a ruin.

**Worked example** (`sim/EconomyTest`, Valeborn hamlet, day 1): food stock 21.22, wood 22.34, morale 60 → 63, luxury need 1.0.

## A5. What to build (`sim/BuildPlanner`)

Needs, each 0..1: FOOD `max(need_food, 1 − P_food/C_food)`; HOUSING `(pop + 2 − housing)/3`; DEFENSE `1 − defense/(0.5·pop)`; PRODUCTION mean need of wood, stone, goods; PRESTIGE 0.6 if the Town Hall level blocks the next tier, else 0.15.

`score(building) = Σ_n weight_n(personalities) × need_n × (1 + 0.2 × contribution_n) / (buildPoints × targetLevel / 5)`. The highest score is built; build progress per day is `1 + builder level`; cost `buildPoints × targetLevel`. Levels are capped by the profile, the tier and (for everything but the Town Hall) the Town Hall level; building count is capped at next tier's minimum + 6 (36 for cities).

**Worked example** (`EconomyTest`): needs food 0, housing 2/3, defense 1/3, prestige 0.6; the planner picks a residence (score 1.0) over a Town Hall upgrade (≈0.64).

## A6. Soak (100 days, `sim/SoakTest`)

79 settlements after 100 days: 70 villages, 9 towns, 0 ruins, total population 1281; about 3 ms per world day, 27-43 µs mean per settlement-day; save 204 KB of JSON.
