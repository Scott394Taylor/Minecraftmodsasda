# Emerald Economy (spec 06): risks, readings and open decisions

Design: [design.md](design.md). Ground truth: [ground-truth.md](ground-truth.md). Roadmap: [roadmap.md](roadmap.md).
Spec 00 Rule 11: every open decision uses the stated default and is flagged here; where the spec states none, the
default chosen is said to be ours. Numbers are game balance unless marked as the spec's or cited.

## The spec's open decisions (defaults kept, flagged)

- **D-E1 Physical or abstract emeralds for player factions.** Spec default: "physical, in the capital Treasury". Kept.
  Reading (ours): until spec 08 builds the Treasury building, the capital colony's MineColonies Warehouse racks stand
  in; they are counted only while their chunks are loaded; nothing leaves a player's storage without a player action
  (dues are paid with a button); money to a player arrives as a delivery. Design 2.5.
- **D-E2 Trade Post coins.** Spec default: "if installed, offer a fixed exchange rate to emeralds rather than
  replacing them". Kept: the currency is always `minecraft:emerald`; the old `trade.useTradePostCoins` (default true,
  which let the coin replace emeralds) is ignored and logged as deprecated. Accepting Trade Post coins at a fixed
  rate (`economy.tradePost.coinsPerEmerald`, design 3.2) is not built (design 20.2): Trade Post is not in the pack and
  its coin is unverified.
- **D-E3 Players selling to AI markets.** Spec default: "yes at Friendly standing or better, at the AI market's prices".
  Kept for the Market hut's stalls (design 7.3). Reading (ours): the state-to-state spot trade at the Town Hall that
  exists today keeps its rule (any standing but Hostile), because it is the faction trading, not its market. Scott may
  prefer the Friendly rule everywhere. Built in Phase 4a part 3 (design 20.10): AI towns build no Market hut, so the
  town's market a player meets is the in-person trade of the talk menu; selling there needs Friendly, buying keeps
  its rule.

## Readings and defaults with no spec default (ours, flagged)

- **D-E4 AI emeralds "physical when loaded".** Reading: always the ledger; physical only at a hand-over with a player,
  debited before items are created (design 2.6). Why: `HandOff` keeps AI stockpiles abstract, and MineColonies workers
  dump and couriers move anything in racks (ground truth 1, 3), so a physical AI treasury could be moved, lost or
  counted twice.
- **D-E5 Market hut or module.** Default: a real hut with original blueprints in three styles shipped in the jar;
  fallback a Town Hall worker module if the jar's blueprints do not load (ground truth `UNVERIFIED` 1). Decided in
  Phase 2b from an in-game check.
- **D-E6 "Generous-trait citizens share more".** Colony Relations has no Generous trait (ground truth 9, E). Warm
  (x1.5) and Gentle (x1.25) stand in (design 10.4).
- **D-E7 War 'N Taxes.** Not in the pack. If installed, this module does not tax player colonies (design 19).
- **D-E8 Exchange modes differ from the spec's section 3 table where the sources say so** (Rule 1 outranks the spec):
  Sultanate mixed (not coin market), Pharaonic rations with local barter (barter confirmed), Holy Lordship marketplace
  exchange without coin (played as barter), Monarchy high coin share (labour dues small by 1300), Clan Chiefdom no cattle
  unit of account. Historical Basis section 19.
- **D-E9 Mint eligibility.** The eight governments whose model struck coin (design 6); Jarldom no by default (Norway's
  coins c. 995 were rare, Iceland struck none). A config switch could allow it; not built unless Scott asks.
- **D-E10 Money attrition.** delta = 0.002 a day of household money is lost or hoarded (design 4.1). It is what keeps
  the supply bounded; game balance, not history.
- **D-E11 The purse refill.** Kept, logged, run at dawn in Phase 1a; replaced in Phase 4a by wages, sales and mining
  (`legacyPurseIncome` false). Treasuries and BoP funds will shift then; Phase 5 retunes.
- **D-E12 Shogunate and Sapa citizens never trade abroad.** Sapa: a game rule (no source describes state-to-state trade
  as such; the sources document no markets in the core). Shogunate: from the 1635 ban on subjects going abroad and trade
  through Nagasaki (Historical Basis section 19). Players are refused at their stalls; state trade is unchanged.
- **D-E13 The player Mint.** A Town Hall module of the capital, named "Coin Mint" because `minecolonies:mint` is a crop
  (ground truth 8), stand-in until spec 08's Mint building.
- **D-E14 Faction panel Economy tab.** A sixth tab button (the five are used; ground truth 9). The Statistics tab's
  "not measured yet" treasury line goes.

## Risks

| Id | Risk | Mitigation | Phase |
|---|---|---|---|
| R-E1 | Duplication at a hand-over (items created and ledger not debited, or twice) | Debit first, create second, one server step; GameTest 18.1 (1) over transfers, logout and unload | 1a, 1b |
| R-E2 | Taking a player's items without an action | Dues by button only; signed contracts and project upkeep stay as before (the player signed them); GameTest | 1b |
| R-E3 | Chunk loads from counting or paying (Rule 5); `WarehouseStore.of` loads chunks today (ground truth 9 surprise) | Counts only when `hasChunkAt`; payments by players happen where the player is, so the chunks are loaded; daily contract deliveries skip unloaded warehouses (wait a day) from 1b | 1b |
| R-E4 | Balance shift when the purse refill goes (Outposts' founding fees, BoP funds, ransoms, tribute shares all read `funds`) | Phase 4a compares `legacyPurseIncome` on and off in the soak; Phase 5 retunes; Outposts told before 4a | 4a, 5 |
| R-E5 | Inflation from player inflow (villager trading creates emeralds the AI world never made) | Attrition; prices respond to supply; soak with a player-inflow parameter of 0, 2 and 10 a day | 5 |
| R-E6 | Emerald biome detection depends on unverified NeoForge accessors and on Terralith's data | Fallback tag `colonynations:emerald_biomes` + config list; the start log lists the set | 4b |
| R-E7 | Market blueprints from an addon jar may not load | Town Hall module fallback (D-E5) | 2b |
| R-E8 | Per-citizen happiness modifier dropped on load (MineColonies whitelist) | Re-applied every minute, as today's diplomacy modifier | 3 |
| R-E9 | Colony Freight may report Colony Nations' rack extractions as stock discrepancies | Note in compatibility; check in game with both mods | 1b |
| R-E10 | Citizen trade cost on big colonies | 8 citizens and 2 ms a tick; batch interval configurable; measured in the GameTest | 3 |
| R-E11 | Two goods valuations (Market units vs Projects prices) disagree until Phase 2a | Report both in 1a; one table from 2a | 2a |
| R-E12 | The economy morale term moves simulated towns' growth and Stability, so wars and successions shift | Soak before and after each phase; tolerance in the exit criteria | 1a to 5 |
| R-E13 | Historical claims still `UNVERIFIED` (section 19 list) | No mechanic rests on them; each stays labeled until checked | all |
| R-E14 | A player removing the addon loses abstract balances (dues owed to them, citizen purses) | Phase 1b pays dues as deliveries promptly; citizen purses are small; README uninstall note | 1b, 3 |
| R-E15 | Concurrent work in the same mod (Outposts, Religion, Capitals threads) | Own package; additive edits to shared files; versions taken at merge; signatures of `Treasury` kept | all |

## `UNVERIFIED` items carried from the ground truth

The 16 items in [ground-truth.md](ground-truth.md) "UNVERIFIED and fallbacks", each with its fallback. The ones a
phase depends on: 1 and 2 (Phase 2b blueprints), 3 (Phase 3 citizen purses: kept in our save anyway), 6 (Phase 3
leisure: batches poll the daytime instead), 9 to 11 (Phase 4b emerald biomes), 14 (compatibility), 15 (R-E9), 16
(Phase 1a tribute).

## Historical `UNVERIFIED` items

Listed in Historical Basis section 19, "UNVERIFIED left". None of them carries a mechanic.

## Added in Phase 1b

- **R-E16 Unpaid dues have no consequence yet.** A player's faction that never pays a due (a lost war's tribute, a
  treaty's tribute, hut upkeep) loses nothing beyond the debt shown on the Treasury page. A reading for Phase 2a:
  after 30 days the creditor gains a grievance (casus belli "broken_treaty") and opinion -10. Not built until checked
  against the spec's war and diplomacy rules.


## Added in Phase 2a

- **D-E15 Resource unit value from a reference item.** Design 8.1 said a unit is worth 16 x the median value of the
  resource's goods. Built instead: 16 x the value of one reference item per resource (the goods joint projects always
  used), because the medians would have made every joint project cost 2 to 5.4 times as many items. Reversible by
  changing `resources` in `valuations/default.json` (generated from `tools/textgen/economy.py`).
- **D-E16 Phase 2a in two parts.** Part 1 (data, rules, transition) and part 2 (in-game barter, Economy tab,
  deliveries); both were ready together and ship in one PR.
- **D-E17 The two institutions move to the phases that build what they act on.** `no_internal_market` (Sapa) stops
  Market hut stalls, so it lands with the Market hut in Phase 2b, together with the GameTest "The Sapa Empire never
  runs an internal market"; `ration_economy` (Pharaonic) makes wages the storehouse's ration issue, so it lands with
  the storehouses in Phase 4b. Their exchange modes (redistribution, rations) are in the data from 2a part 1.
- **R-E17 A datapack government without an exchange mode runs the coin mode.** The validator refuses this for the
  shipped data; another datapack's government is not checked. Logged as a game default, no historical claim.
- **R-E18 Money paid to a faction id that is not in the world state is lost.** `MoneyLedger.transfer` to a faction
  account whose nation is missing books the transfer but no balance holds it (found by the government GameTest, whose
  test faction was not registered). No live flow pays a missing faction; a check that refuses such a transfer is a
  candidate for Phase 5's soak.
- **R-E19 Barter ignores standing prices.** Swaps are valued by the shared table only (design 8.2), while sales carry
  the standing and agreement multipliers. A player at Cordial gets the same swap as one at Neutral. Left as designed.

## Added in Phase 2b part 1

- **D-E18 Two readings of the price formula (design 9.1).** Demand D has the same 0.1 floor as supply S, so a town
  that neither uses nor holds a good prices it at its value (factor 1), and one that holds a good it does not use
  prices it at the floor; without the floor every unused good (ore everywhere) would sit at the floor whatever the
  stock. "Open orders" count as nothing for now: a simulated town's buildings cost build points, not goods. Game
  balance, reversible in `economy/market/PriceFormula`.
- **D-E19 Phase 2b in two parts.** Part 1 is the price engine (pure, testable now); part 2 is the Market hut, its
  blueprints, the Merchant and the Market window, with `no_internal_market`.
- **R-E20 Prices use the day before's stock.** The economy dawn runs before the day's town simulation, so a town is
  priced from the previous day's output and stock. A trade during the day re-prices that resource at once.
- **R-E21 A spike needs a week of history.** No spike is reported in a town's first 7 priced days. Under the
  controlled rules food's factor is capped at 1.25, so controlled food spikes only when its 7-day mean factor was at
  most 1.25 / 1.5 = 0.83 (the famine in `PricesTest`, from 0.96, is not a spike there). Logged, as designed.

## Added in Phase 2b part 2

- **D-E20 Closed, not refused.** Design 13 says the Market is refused in redistribution and rations modes. Built:
  the hut can always be placed and is closed, with the reason on the Markets page, in redistribution, in rations
  without local barter, under `no_internal_market` (the Sapa Empire) and with the economy off (`MarketHut.closedReason`).
  Refusing the build would strand a hut after a reform; closing it is reversible. The Town Hall module fallback of
  design 13 is not needed: the jar's packs load (Religion ground-truth Q4.4, `MarketGameTests`).
- **D-E21 The Market window is a Government page.** As the Treasury page in 1b: "Markets and prices" on the
  Government bookmark lists each town's best Market (level, stalls) and today's prices against the week before, spikes
  marked. MineColonies' own hut window shows the worker module (hire and fire).
- **D-E22 The Merchant tends, the economy prices.** The Merchant (Intelligence, Adaptability; teacher model) walks to
  the Market and tends it once a minute. Prices are the dawn step for the whole town (9.1). The request list that stocks
  the stalls and the last 50 transactions come with citizen trade (Phase 3), which is what reads the stalls.
- **R-E22 The Market blueprints are unseen in game.** Generated layouts (open hall, back wall, racks), checked only by
  `gen_markets.py` rules and the load GameTest. In-game check for Scott: build a Market from each pack and upgrade it.
- **R-E23 Capitals' `priceDrift` is not read.** The Treasury hut's price drift (`GovState.capital`) has no term in the
  price formula yet; Phase 3 or 4a decides where it applies, with the Capitals thread.

## Added in Phase 3a

- **D-E23 A simulated town's household.** Design 10.1 says the income is the day's output value; read literally (all
  six resources) almost every AI town sat at PP 1.4 to 2.3 and got +5 to +10 morale in the faction soak, a blanket
  bonus. Built: income = the value of the day's food, goods and luxury output per person at the town's dawn prices;
  wood, stone and ore are the town's building stock. Basket = 1.0 food, 0.2 goods, 0.05 luxury per person
  (`sim/EconomyRules`) at the same prices. A town with no day of output yet is neutral (h 0), not destitute. Soak
  (`FactionSoakTest#twoHundredDaysWithAndWithoutTerritory`, 2 seeds): median PP 0.79 to 0.97 on days 20 to 100 and 1.10
  to 1.22 on day 200, spread 0.52 to 1.87, morale term -9.9 to +9.4. Until Phase 4b, rations and redistribution towns
  also use PP (design says adequacy, 12.2); until 4a no taxes are taken from the income. Game balance, reversible in
  `economy/citizen/Purchasing`.
- **R-E24 PP is shown nowhere yet.** `Settlement.purchasing` and `economyMorale` are saved but no page or command line
  shows them; the Markets page gets them with Phase 3b.

## Added in Phase 3b

- **D-E24 Citizen needs, intervals and wages.** Design 10.2 names the needs (food variety, clothing, tools, luxury) but
  not how often; built: food 1 day, clothing 10, tools 10, luxury 5; clothing = `colonynations:clothing` (wool, leather
  armour, leather), luxury = `colonynations:luxury` (cake, cookie, pumpkin pie, honey bottle, candles, painting, flower
  pot, book); tools = any digging tool or shears. Wage = 1.0 x C a day for an adult with a job (PP 1 when fully paid).
  Game balance, in `CitizenTrade.Need` and `CitizenTradeService.WAGE_LEVEL`.
- **D-E25 Barter modes still pay from purses.** Design 10.2 says that in barter modes a citizen's spending power is a
  share of the colony's output; built: every mode pays from the citizen's emerald purse, and `TradeCompletedEvent`
  carries `barter` = coin share below one half. Reversible when 4a brings taxes and wages in kind.
- **D-E26 Constants, not config yet; players selling at AI stalls deferred.** The batch minute, 8 citizens a batch,
  the wage level and the deposit step are constants (design 17 lists `economy.citizenTrade.batchSeconds`); they move to
  config with Phase 5 tuning. Players selling to an AI town's stalls at Friendly or better (D-E3) needs a player-facing
  stall window and moves to Phase 4a.
- **R-E25 A Market commits the player to wages.** Once a player colony has an open Market, a worker with no wages and
  every adult without a job has PP 0, so its happiness factor is 0.5 (weight 2), on top of MineColonies' own
  unemployment modifier. The Markets page shows the payroll and the number priced out. In-game check for Scott: build a
  Market, see happiness fall, pay wages, see it recover; say if jobless adults should be spared.
- **R-E26 Stalls are the Market's racks.** Citizens buy only what the player puts in the Market's racks; the Merchant
  does not request stock yet, and racks in unloaded chunks are skipped. Unseen in game beyond stage 6c.
- **R-E27 Colony Relations friends and traits are not read.** Sharing (10.4) uses MineColonies families only
  (partners, `isRelatedTo`). Friends and Warm or Gentle traits need an IMC function from Colony Relations (it has
  `IRelationshipManager.tier` and `traits`), a change to that addon; so the roadmap's "a sharing Warm friend lifts it"
  GameTest is not built.
- **R-E24** (PP shown nowhere) is closed for real colonies: the Markets page shows the average PP and the number priced
  out. Simulated towns' PP is still shown nowhere.

## Added in Phase 4a part 1

- **D-E27 Taxes in part 1: coin only, the refill kept, no new morale term.** Design 11.1 also has taxes in kind and
  labour (they need the storehouses, Phase 4b), turns the jizya and the metics' tax into purse-paid tax lines (left as
  they are: Government code, both still created at dawn), and adds a morale term -40 x tau_eff. Built: coin taxes only;
  no extra morale term, because the Heavy and Light Taxes policies already carry morale -6 and their own effects, and a
  base 10% tax would put a blanket -4 on every town. Rates sit in `price_rules/` (both rule sets the same) instead of a
  `tax_rules/` folder: the form of each government's tax (coin or kind) is already its cited exchange mode's coin share,
  and every rate is game balance. Design 4.3 says the purse refill ends in 4a; it stays on until mining exists (4b),
  because without it every faction that cannot mint would have no income at all.
- **R-E28 With the refill on, taxes create money.** A town's purse refills up to its cap; a tax drains it below the cap,
  so the refill runs again. `FactionSoakTest` (3 seeds, 200 days, events on), taxes on vs off: money supply on day 200
  8,233 / 6,403 / 5,856 vs 4,996 / 4,014 / 4,112; faction treasuries 3,576 / 2,606 / 1,956 vs 312 / 198 / 195; minted
  620 / 705 / 660; wages paid 920 / 821 / 495 of 920 / 821 / 495 due; no faction bankrupt at the end. Wars, treaties,
  successions and events are the same in every soak variant (government, captives, factions, power). The supply grows
  about linearly; Phase 4b (mining replaces the refill, attrition 4.1) and the Phase 5 soak must bound it.
- **R-E29 One unexplained failure in the pure suite.** On 2026-12-07 one full local run of the Phase 4a part 1 tree
  reported 766 passed, 1 failed; the output was cut before the failure's name. No source changed before the next full
  run, which passed 767 of 767. Not identified, so not known to be a timing test or a real defect. If it recurs, run
  with the full log kept (`TAIL=3000`) and read the `Failures` block.


## Added in Phase 4a part 2

- **D-E28 Player colonies are taxed on wages, through the Market.** Design 11.1 says taxes move citizen purses to the
  player's treasury "only while a Market exists". Built: the tax base is each citizen's wages of the day before, at the
  same rate formula as AI towns (with the Treasury hut's bonus), so only Market colonies pay, and gifts are not taxed
  twice. A player colony's wages come from the player's own payroll deposit, so the tax hands back part of what the
  player paid. In effect the player pays lower wages, and the citizens see lower purchasing power and happiness. The
  money returns as emerald items in the treasury, where dues and fees can use it.
- **D-E29 The Coin Mint is a Treasury page button using the player's inventory.** Design 6 planned a Town Hall worker
  module. Built: a button, because the faction's capital stands in for the Mint as it does for AI capitals, and a module
  inventory would need new MineColonies UI. The rate generalises design 6's `r / 16` per reference ore item to the same
  share of value for any ore in the tag. Raw ores are valued as their ingots, and raw gold is left out (no value). The
  minted emeralds are booked and delivered at dawn, not handed over at once, so the player's treasury stays the
  capital's storage (2.5).
- **R-E30 The Coin Mint pays less than a market.** At 0.22 emeralds a raw iron (valued 1.0) and a cap of 2 a day
  (Treasury and Mint and the `mint` institution raise it), selling ore at an AI market pays more where one will buy.
  The Mint is the path when none will: war, embargo, or a closed mode. The rates are `price_rules` balance, tuned in the
  Phase 5 soak. In-game check for Scott: is the Mint worth pressing?
- **R-E31 Taxing a player colony moves money out of its circulation.** Wages flow from the payroll to purses, and
  purchases flow back to the payroll. The tax takes a share out to the treasury as items, so the payroll needs more
  deposits to keep wages flowing. This is the intended cost, but it is unseen in game.

## Added in Phase 4a part 3

- **D-E30 The Exchange's bonus is paid by the buying town.** Capitals' Exchange gives "trade income + 4% x L x s". Built:
  what the player faction is paid for a sale to an AI market (in person and state to state) is x (1 + trade). The town's
  purse pays the extra, so no money is created, and buying is unchanged. `priceDrift` damps the faction's own towns'
  dawn factors toward the value. Both are 0 for AI factions, which build no capital huts.
- **R-E32 In-person selling now needs Friendly.** Before this phase a player could sell in person at Unfriendly or
  Neutral. With the economy on, that now needs Friendly or better (the spec's default), and in-person trade with a Sapa
  Empire or Shogunate town is refused (design 7.3). Selling through the Town Hall's Nations page is unchanged. In-game
  check for Scott: is Friendly the right bar for selling in person?

## Added in Phase 4b part 1

- **D-E31 Emerald country is the tag plus the ore scan plus the config list.** Design 5.1 asked for a runtime scan with
  the tag as a fallback. Built: all three are joined, so a biome the scan misses (Terralith's emerald peaks, which has an
  emerald geode rather than an ore feature) still counts through the tag. The Terralith entries are optional and their
  ids `UNVERIFIED` for 2.6.2.
- **D-E32 Richness is the surface biome in a 9 x 9 chunk square.** Design 5.2 used the town's territory when there is
  one. Built: every town uses the 4-chunk square around its centre (the design's case without territory), and the biome
  is read at y 256, so it is the surface biome a player sees on the map. Sampled once and kept; sampled again when the
  biome set changes. A game choice.
- **D-E33 Mining is for AI towns, the rate lives in price_rules.** Design 5.2 named a config key
  `economy.geography.emeraldsPerMineLevel`. Built: the rate is the `price_rules` field `emeraldsPerMineLevel` (0.10), like
  the other money rates, and the config has an on/off switch `economy.geography.mining`. Materialized AI towns mine too
  (their real miners' ore goes to no one). Player colonies never get simulated emeralds.
- **R-E33 Mining adds money while the purse refill still runs.** Until 4b part 2 turns the refill off, a town in emerald
  country with mines gains both. With the default rate a town with R = 1 and 10 mine levels mines 1 emerald a day, less
  than the refill of a town of 20 people (6 a day), so the effect is small. The soak in part 2 measures it.
- **R-E34 Underground biomes are not counted.** Emerald ore is placed by the biome at the ore's own position, so a
  mountain chunk whose underground is a cave biome has less ore than its surface suggests. Richness reads the surface
  only. The GameTest world is flat, so richness on a real server is only checked for range and for not loading chunks;
  in-game check for Scott: the log line at start lists the emerald biomes his pack has.

## Added in Phase 4b part 2

- **D-E34 The purse refill is off by default.** Design 4.3 planned it; the soak (design 20.12, 3 seeds, 200 days) showed
  no faction bankrupt with the refill off and the money supply on day 200 between 3.5 and 4.7 times lower than with it
  on, where it was still speeding up. `economy.money.legacyPurseIncome = true` restores it. The supply still grows
  slowly with it off; Phase 5's soak checks whether it levels.
- **D-E35 With the economy off, jizya and the metics' tax keep the old rule.** Design 11.1 makes them tax lines paid by
  town purses. Built that way when the economy is on; when it is off (`economy.enabled = false`) the treasury is credited
  the same amounts as before 06, so turning the module off changes nothing for the Sultanate and the Polis.
- **R-E35 An AI town can run out of money to buy with.** Without the refill, a town that players keep selling to spends
  its purse and stops buying until trade, wages, mining or the Mint bring money back. In-game check for Scott: after a
  few days of selling to one AI town, does it still buy, and how long does it take to recover? The refill can be turned
  back on in the config.
- **R-E36 A poor Sultanate town pays less jizya than its formula.** A purse pays only what it holds, so the jizya the
  Government page shows (`jizyaToday`) can be below the formula's sum. Not a bug, but the Sultanate's income now depends
  on its towns' money.

## Added in Phase 4b part 3

- **D-E36 R_near is sampled on a 4-chunk grid within 24 chunks of a faction's towns.** Design 5.3 said "within its
  expansion reach". Built: 24 chunks (Territory design 3.1: a capital at Stability 60 reaches about 29), one point in
  16 chunks, only the capital's dimension, held land from the territory map or, without it, the towns' own squares.
  Game choices.
- **D-E37 "Casus belli weight +2 for conquest" is read as D + 2.** Government design 18.4 has no weight per casus belli,
  so the 2 is added to the plan's D for goals that take a settlement. The attacker must hold no emerald country at all.
- **D-E38 Emerald-poor is income below upkeep over the books' 30 days.** Design 5.3 said "income below upkeep for 30
  days". Built as the 30-day sums, upkeep being building, council and armament upkeep, coin wages, janissary pay and
  hired companies. "Trade goal x1.25" is the `propose_trade` action weight, "raid and conquest goals x1.15" the `raid`
  weight and the value of war goals that take a settlement, and "asks for tribute treaties more often" lets a poor
  faction put tribute forward as the stronger side without the bandwagon condition (D-P39).
- **R-E37 The emerald-poor rules change little so far.** In the soak few factions were ever poor (8 to 36 of 2,000
  faction-days a seed) and nothing else changed. Once players drain AI purses (R-E35) more factions may be poor; Phase
  5's soak measures it.
- **R-E38 The border pressure term is not built yet.** Design 5.3's contested ground for Territory (03) waits for part 4;
  the war side (04) is built. Closed by part 4 (design 20.14).

## Added in Phase 4b part 4

- **D-E39 The emerald share of a border is counted per border edge, both sides, and pressure stays at most 1.** Design
  5.3 said "0.25 x emerald share of the shared border chunks" added to border pressure. Built: the share of the chunk
  sides of the shared edges that are emerald country (a long emerald stretch weighs more than a corner), added with
  weight 0.25 (config `economy.geography.borderWeight`) and capped at 1 so Territory's opinion cap of 20 holds. Only
  the opinion drift reads pressure; disputes, proximity, caravan risk and border projects are unchanged. Game choices.
- **R-E39 Emerald borders take a while to count after a start.** Nothing is saved: after each server start the border
  chunks are sampled again at 9 a tick (after the towns' richness), and until a chunk is sampled it counts as not
  emerald. At 20 ticks a second that is up to 180 chunks a second, so a few thousand border chunks are counted within
  about a minute once the towns' richness is done. In-game check for Scott: with `/colonynations territory adjacency
  <faction>`, do neighbours across emerald mountains show an "emerald country" line under them, and does their
  "Shared border" modifier grow faster than elsewhere?

## Added in Phase 4b part 5

- **D-E40 The labour tax is a share of the town's output delivered to the storehouse.** Design 11.1 wrote T_labour =
  lambda x pi x workers as "labour days for state projects". Simulated towns have no state projects to work on, so the
  built reading (labeled): the state's share of the town's working time, 0.20 x pi, is the same share of what that time
  produced, moved to the capital's storehouse (Historical Basis section 19, Sapa X5: "people owed only labor time to
  the state, nothing in kind"; what they worked on state land filled the storehouses). Kind and labour shares together
  are capped at 0.9 of output, and nothing beyond the town's stock is taken. The morale cost of taxes (-40 x tau_eff)
  stays out as in D-E27. Game choices.
- **D-E41 Simulated towns ration by people, not by rank, and the issue fills the shortfall.** Design 12.1 weighed people
  by rank (specialists 1.25, officials 1.5). Simulated towns have no ranks, so N = their people. Design 12.1's issue
  `I_k = min(S_k, n_k x N_eff x issueDays)` would hand out a full ration even to a town that grew enough food; built:
  the storehouse issues only what a town is short of against a day's need (`issueDays` 1), shared by need when short,
  and adequacy is measured from what the town holds after the issue. Real colonies (their Warehouse as the storehouse,
  ranks from jobs and council seats) are not built (R-E40).
- **R-E40 Player colonies and real AI colonies have no storehouse yet.** A real AI colony pays kind and labour taxes
  from its simulated stock like any town (as coin taxes in 4a), but its citizens neither receive rations nor have their
  happiness read from adequacy, and a player's Sapa or Pharaonic faction gets nothing of this. The Storehouse page
  (spec 06 section 5) is not built either. Later part.
- **R-E41 Only the two ration governments issue.** The Shogunate, Ecclesiastical Principality, Military Order State and
  Merchant Republic have `storehouse` true in their exchange modes but are mixed or coin economies, so their kind taxes
  pile up at the capital (up to its storage) without an issue. A famine reserve issue (with Capitals' `famineReserve`)
  would use it; not built.
- **R-E42 Kind taxes feed the Mint.** Ore taken in kind reaches the capital, where the simulated Mint (20.8) strikes it,
  so with the storehouse on the soak's money supply on day 200 is 2 to 4% higher (design 20.15). The supply stays
  bounded in the soak; Phase 5's soak measures it against the sinks. If it grows too fast, ore could be left out of the
  kind tax.

## Added in Phase 5

- **D-E42 How the growth check is read.** Design 18.2 asks that "over days 101 to 200 the supply's growth rate is at most
  the sinks' growth rate" (spec 2.2: "keep supply growth below sink growth in steady state"). Reading (ours), asserted:
  g_M = M(200) / M(100) - 1 is at most g_K = K(200) / K(100) - 1, K being all emeralds destroyed so far. Two stricter
  readings are reported, not asserted: the growth of the daily sink flow (first against last ten days of the second
  half; passes seeds 1 and 2, fails seed 3: sinks +4.5% against M +44%), and sources at most sinks a day (fails all
  three seeds: the supply still grows, R-E44). Scott can choose a stricter reading; it would need one of R-E44's tunings.
- **R-E43 The price level sinks to the price floor.** In the soak P falls from about 0.87 on day 1 to 0.52 to 0.54 on
  day 200 (0.506 on day 400). Wood, stone and ore are at the 0.5 floor in nearly every town, luxury in 93 to 98% of
  them; food and goods stay above it in most. Prices follow each town's stock against its demand (design 9.1), not the
  money supply, and AI towns hold far more building stock than their upkeep uses. So "P within 0.5 to 2.0" holds by the
  clamp (`price_rules` floor 0.5, ceiling 2.0). Effect in play: AI towns sell most goods at half their value and pay
  half for them. Candidate tunings, none made: count storage room in the demand, a lower floor, or AI towns trading
  surplus away. Check in game.
- **R-E44 Money in faction treasuries escapes attrition.** Attrition (design 4.1) takes 0.2% a day of purses and
  households only, so design 4.2's steady state bounds household money, not treasuries. In the soak the supply still
  grows about 2 to 4 emeralds a day on day 200 (sources 6.0 to 9.3 a day against sinks 2.8 to 4.8) and about 1.8 a day
  up to day 400, mostly from the Mint and mining once new towns stop being founded. Candidate tunings, none made: a
  treasury upkeep or attrition, ore left out of the kind tax (R-E42), a lower mint cap. Since prices do not follow M
  (R-E43), the growth shows as larger treasuries, not as inflation.
