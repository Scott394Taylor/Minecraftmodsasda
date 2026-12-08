# Spec 06 Emerald Economy: completion report

As of Phase 5 (version 0.99.0-economy5, provisional: the next free minor on `main` when its PR merges). Spec:
`docs/specs/factions/06_Emerald_Economy_Prompt.md`. Design: [design.md](design.md). Risks, readings and decisions:
[risks-and-questions.md](risks-and-questions.md). Roadmap: [roadmap.md](roadmap.md). Ground truth:
[ground-truth.md](ground-truth.md). History: Historical Basis section 19, anchor `basis-economy`
([../government/historical-basis.md](../government/historical-basis.md#basis-economy)).

Every row below gives the requirement, its status (done, done with a departure, partly, not done) and evidence read in
the repository. Paths starting with `CN:` are relative to `mods-src/colonynations/src/main/java/com/aexm/colonynations/`;
`data:` is `mods-src/colonynations/src/main/resources/data/colonynations/colonynations/`; tests are under
`mods-src/colonynations/src/test/java/com/aexm/colonynations/` (pure) and
`mods-src/colonynations/src/gametest/java/com/aexm/colonynations/gametest/` (GameTests). The Emerald Economy is a set of
packages inside Colony Nations (`CN: economy/` plus server classes in `CN: core/`), not its own mod (Factions decision:
the modules are packages of `colonynations`). Spec 06 is complete in code and docs except the rows marked partly below;
what is left is Scott's in-game checks, his answers to the open questions and the tunings Phase 5 found but did not make
(R-E43, R-E44).

## Author's brief

| Requirement | Status | Evidence |
|---|---|---|
| "Emeralds as the main form of currency between factions": every inter-faction price, contract, tribute, ransom and treaty payment settles in emeralds, or by barter where both sides allow it | done | Every emerald a faction or AI town gains or spends is a logged transfer: `CN: economy/treasury/MoneyLedger`, `Category`, `Account`, with `CN: government/Treasury` as the logged facade (design 2, 20.1). The currency is always `minecraft:emerald` while the economy is on (`CN: core/TradeService.currency()`, design 3.2, 20.2). Peace tribute, ransom, treaty tribute, gifts, plunder and quests settle through the ledger (design 3.3, 20.1, 20.2). Barter between factions whose modes both barter: `CN: economy/barter/Barter`, `BarterOffers` (design 20.3). Conservation (total = baseline + created - destroyed + pending) asserted every day of the faction soaks (`faction/FactionSoakTest`) |
| "A key resource for governments and factions to consider" | done | Upkeep, arrears and bankruptcy (`CN: economy/treasury/Bankruptcy`, `GovState.bankrupt`, `BankruptcyEvent`, design 2.7); Balance of Power income from the books (design 2.8); emerald geography: emerald country, richness and mining (`CN: economy/geo/EmeraldCountry`, server `CN: core/EmeraldCountryService`, design 20.11), Mineral Wealth goal weight, conquest of emerald country D + 2, emerald-poor factions trading, raiding and asking tribute (`CN: economy/geo/EmeraldPolitics`, design 20.13), emerald borders raising border pressure (`territory/Adjacency`, `BorderEffects`, design 20.14). Tests `economy/EmeraldCountryTest`, `EmeraldPoliticsTest`, `territory/AdjacencyTest` |
| "Depending on government type, civilians can trade between each other or share resources using currencies or barter items" | done with a departure | Each government's mode in `data: exchange_modes/` (13 files) read by `CN: economy/mode/ExchangeModes`. Simulated towns: purchasing power (`CN: economy/citizen/Purchasing`, design 20.6). Real colonies: citizen trade at Market stalls with purses, wages and family sharing (`CN: economy/citizen/CitizenTrade`, `CN: core/CitizenTradeService`, design 20.7). Redistribution and rations for AI factions (`CN: economy/tax/Storehouse`, design 20.15). Departures: barter modes still pay from citizens' emerald purses (D-E25); sharing reads MineColonies families only, not Colony Relations friends or traits (R-E27); player colonies and real AI colonies have no storehouse or ration issue (R-E40) |

## Deliverables

| # | Requirement | Status | Evidence |
|---|---|---|---|
| 1 | Phase 0 Ground Truth report, including the emerald ore facts and MineColonies citizen inventories | done | [ground-truth.md](ground-truth.md): section 1 citizen inventories, section 2 (MineColonies has no currency, market or wage code), section 4 vanilla 1.21.1 emerald ore (placed feature, size 3, y -16 to 480, the 10 biomes with file and line), section 9 Colony Nations' money map (32 flows), "UNVERIFIED and fallbacks" (16 items, each with a fallback). PR 63 |
| 2 | Design doc with every formula and worked examples: price, money supply, tax, purchasing power, barter valuation, redistribution adequacy | done | [design.md](design.md): price 9.1, money supply 4.1 and 4.2 (steady state H*), price level 4.4, tax 11.1, purchasing power 10.3, barter valuation 8.2, redistribution adequacy 12.2, each with a worked example; as built per phase in 20.1 to 20.15. Reproduced as unit tests: `economy/PricesTest#workedExample`, `PriceLevelTest#workedExampleOfDesign44`, `TaxesTest#polisWorkedExampleAndConservation`, `TaxesTest#mintWorkedExample`, `PurchasingTest#workedExampleOfDesign103`, `#workedExampleOfDesign104`, `BarterTest#goodsForGoodsWithTenPercentFriction`, `StorehouseTest#kindTaxWorkedExample`, `#adequacyWorkedExample`. The 4.2 money-supply example is in the design only: I found no unit test that reproduces it |
| 3 | Buildable NeoForge module with packages `api`, `currency`, `treasury`, `market`, `barter`, `redistribution`, `mint`, `ui`, `net`, `data`, `integration`, `config`, `command` | done with a departure | A package set inside Colony Nations, not its own mod; spec names map to existing packages as design 1.2 planned. Two spec packages do not exist by name (`currency`, `redistribution`) and `integration` has no economy link. See the package table below. Built and tested by CI on every PR (roadmap) |
| 4 | Datapack: exchange modes for all 13 governments, each with a Historical Basis citation or `UNVERIFIED` label | done | `data: exchange_modes/` (13 files, generated by `tools/textgen/economy.py`); every field but `coinShare` has a `basis` entry citing `basis-economy` and section 19's X or S ids (for example `sapa_empire.json`: mode "basis-economy S1 X1 X3 X5"). Validator `economy_checks` in `tools/validate_data.py` refuses an id section 19 does not list; `economy/ExchangeModesTest`. Historical Basis section 19 "Modes by government" table. Sources corrected the spec's section 3 table where they disagreed (D-E8) |
| 5 | Market hut blueprints in at least three styles | done | Jar packs `mods-src/colonynations/src/main/resources/blueprints/colonynations/markets_valeborn/`, `markets_northfolk/`, `markets_sunreach/` (levels 1 to 3 under `economy/market/`), generated by `tools/blueprints/gen_markets.py` (CI step runs it with `--check`). Hut `CN: markethut/` (`BlockHutMarket`, `BuildingMarket`, `JobMerchant`, `EntityAIMerchant`, `MarketBuildings`, `MarketModules`). GameTest `MarketGameTests#marketBlueprintsLoadWithTheHutAndStalls` (9 blueprints) and `TradeGameTests` stage 6c (a hut from each pack registers and hires). Unseen in game by Scott (R-E22) |
| 6 | GameTests (four) | partly | See the next table: three are covered; "No emerald duplication" covers transfers and unloaded chunks but not logout |
| 7 | Soak test: 200 in-game days; report emerald supply, price level, treasury trends per government and tick cost | done | `faction/FactionSoakTest#twoHundredDaysEconomySoak` (10 AI factions, 3 seeds, events, territory and power on, shipped valuation table) with the new pure `CN: economy/market/PriceLevel` (design 4.4) and `economy/PriceLevelTest` (3). Results in "Soak results (deliverable 7)" below. P sits near the price floor (R-E43) and the supply still grows about 2 a day at day 200 (R-E44); the growth check passes under the reading D-E42 |
| 8 | Compatibility notes: Trade Post, War 'N Taxes, vanilla villager trading | done with a departure | Design 19: vanilla villager trading untouched (emeralds earned from villagers are outside the money supply until paid to an AI side); War 'N Taxes not in the pack, and while it is loaded player colonies are not taxed (`CN: war/WarAddons.WAR_N_TAXES` read by `CN: core/EconomyService`, which sets `CN: economy/tax/Taxes.playerTaxes`; `TaxesTest#noPlayerTaxesUnderWarNTaxesOrForAiColonies`; D-E7); Trade Post not in the pack. Departure: design 19 says Trade Post coins "are accepted at a fixed rate (3.2)", but that rate is not built (design 20.2): Trade Post coins never replace the emerald, and no exchange is offered |
| 9 | Phased roadmap with exit criteria (Phases 1 to 5) | done with a departure | [roadmap.md](roadmap.md): Phase 0, then 1 to 5 with exit criteria and state. Departure: phases split into parts to keep PRs reviewable (1a/1b, 2a1/2a2, 2b1/2b2, 3a/3b, 4a in three parts, 4b in five parts; D-E16, D-E19, D-E27). Some exit items moved between phases and are said in the rows (D-E17, D-E26) |
| 10 | Risk register and open questions | done | [risks-and-questions.md](risks-and-questions.md): the spec's open decisions D-E1 to D-E3, readings and decisions D-E4 to D-E42, risks R-E1 to R-E44 (D-E42, R-E43 and R-E44 added in Phase 5), the ground truth's 16 `UNVERIFIED` items with fallbacks and the historical `UNVERIFIED` items of section 19 |

The four GameTests (deliverable 6):

| Spec GameTest | Test that covers it | Evidence |
|---|---|---|
| No emerald duplication across transfers, logout, and chunk unload | `TradeGameTests#tradeLifecycle` stage 8 (`economy(...)`), partly | Design 20.2: on a real player colony the count equals the warehouse racks; a count at an unloaded position returns -1 and loads no chunk; a lost war's tribute becomes a due and nothing leaves the warehouse over 3 days; the Pay button takes exactly the due's emeralds and credits the winner; 7 emeralds paid to the faction arrive exactly once. Not covered: logging out (no real client on the test server, design 20.2) and an unload then reload of the colony's chunks. Conservation of the abstract supply is unit-tested (`economy/LedgerTest`) and asserted every soak day |
| The Sapa Empire never runs an internal market | `TradeGameTests#tradeLifecycle` stage 6c (`markets(...)`) and stage 5b, done with a departure | A Sapa Empire's Markets are closed by `no_internal_market` (`MarketHut.closedReason` gives `colonynations.market.closed.institution`) and a Monarchy's are open; citizen trade reads the same rule (`CN: core/CitizenTradeService`); stage 5b: a Sapa town refuses in-person trade and lists no goods. Departure: design 18.1 planned a Sapa colony whose citizens record no trade over 3 days next to a Polis colony that does; the test checks the closed rule, not 3 days of trade |
| Barter valuation is symmetric | `TradeGameTests#tradeLifecycle` stage 6b (`barter(...)`), and `economy/BarterTest#barterValuationIsSymmetric` | A real swap takes exactly 144 cod from the warehouse and 1 ore unit from the town, moves no emeralds, and the same bundles judged from either side give the same verdict and gap (design 20.3). The unit test checks 2000 random bundle pairs and r_ij x r_ji = 1 |
| Bankruptcy triggers its events | `EconomyGameTests#bankruptcyTriggersItsEvents` | Upkeep 5 against funds 1: arrears 4, bankrupt, Stability target lower, `BankruptcyEvent` and `TreasuryChangedEvent` seen on the NeoForge bus, the API's `treasury` agrees. "Not again within 10 solvent days" is in the pure `economy/LedgerTest#bankruptcyLowersTheStabilityTargetAndClearsWhenSolvent` |

Other economy GameTests beyond the four: `EconomyGameTests#emeraldCountryIsReadWithoutLoadingChunks`,
`MarketGameTests#marketBlueprintsLoadWithTheHutAndStalls`, and `TradeGameTests` stages 5b (selling in person needs
Friendly), 6c (`citizenTrade(...)`: a priced-out citizen, a warm batch under 2 ms) and 8e (`mint(...)`: the Coin Mint).

The spec's 13 packages (deliverable 3):

| Spec package | Status | In Colony Nations |
|---|---|---|
| `api` | done | `CN: api/INationsApi` (`treasury`, `moneySupply`, `transfer`) and `CN: api/event/` `TreasuryChangedEvent`, `BankruptcyEvent`, `PriceSpikeEvent`, `TradeCompletedEvent` |
| `currency` | not done (absent by name) | No `economy/currency` package (design 1.2 planned one). The currency is `minecraft:emerald` through `CN: core/TradeService.currency()` and `CN: government/Treasury.CURRENCY`; no Trade Post rate (D-E2) |
| `treasury` | done | `CN: economy/treasury/` (`Account`, `Bankruptcy`, `Category`, `Due`, `Dues`, `FactionBook`, `MoneyEntry`, `MoneyLedger`, `MoneySupply`) and the facade `CN: government/Treasury`; storage `CN: core/TreasuryStorage`, `WarehouseTreasury`, `TreasuryHutStorage` |
| `market` | done | `CN: economy/market/` (`PriceFormula`, `MarketDay`, `MarketHut`, `PriceLevel`) and the hut in `CN: markethut/` |
| `barter` | done | `CN: economy/barter/` (`Valuation`, `Barter`, `BarterOffers`) |
| `redistribution` | done with a departure (other name) | No `redistribution` package: the storehouse, kind and labour taxes, ration issue and adequacy are `CN: economy/tax/Storehouse` |
| `mint` | done | `CN: economy/mint/CoinMint` (the player's Coin Mint); the simulated AI Mint is `Taxes.mint` in `CN: economy/tax/Taxes` |
| `ui` | done with a departure | No own window classes: the Treasury page `CN: core/EconomyPages` and the Markets page `CN: core/MarketPages` are Government bookmark pages; the Faction panel's sixth tab "economy" is built by `CN: core/FactionPanelService` and shown by `CN: ui/WindowFactions`. The spec's Storehouse window is not built (R-E40) |
| `net` | done with a departure | `CN: network/` has no economy payload; the pages travel in the existing `NationsViewPayload` |
| `data` | done with a departure | `CN: data/ExchangeModeDef`, `ValuationDef`, `PriceRulesDef`. No `TaxRuleDef`: tax rates live in `price_rules/` (D-E27) |
| `integration` | partly | `CN: integration/` holds `RelationsLink` and `FaithLink`, neither for the economy. No `TradePostLink` (D-E2 rate not built) and no `WarNTaxesLink`: War 'N Taxes is detected by `CN: war/WarAddons`. Colony Relations sharing is not read (R-E27) |
| `config` | done | `CN: config/NationsConfig` section `economy` (master switch, ledger, bankruptcy, reform transition, mining, politics, border weight, extra biomes, the legacy purse refill, attrition, storehouse) |
| `command` | done | `CN: command/EconomyCommands` (`/colonynations economy ...`) |

Packages added beyond the spec's list: `CN: economy/` (`EconomyDay`, `EconomyRecord`, `EconomySettings`,
`EconomyQueries`), `economy/citizen`, `economy/geo`, `economy/mode`, `economy/tax`; server classes `CN: core/EconomyService`,
`CitizenTradeService`, `EmeraldCountryService`.

Outside the numbered deliverables, the spec's Public API and data lists. Status: partly.
- Query: `treasury` and `moneySupply` are built; prices, exchange mode and trade volume have no query method in
  `CN: api/INationsApi`.
- Register: no method registers valuations, exchange modes or price modifiers; the datapack folders
  `exchange_modes/`, `valuations/` and `price_rules/` are the way to add entries.
- Transfer: `transfer(from, to, amount, category, note)` checks the balance and logs every move (design 20.1).
- Events: all four built (Treasury changed, Bankruptcy, Price spike, Trade completed).
- Datapack: `exchange_modes/`, `valuations/` and `price_rules/` exist; `tax_rules/` does not (D-E27).

## Soak results (deliverable 7)

`FactionSoakTest#twoHundredDaysEconomySoak`, sandbox 2026-12-08, seeds 1 / 2 / 3. Asserted per seed and passed:
conservation every day, no NaN price level, P within 0.5 to 2.0 every day, supply growth at most the sinks' growth over
days 101 to 200 (D-E42), worst economy dawn under 20 ms. The whole test took 22 to 29 s.

- **Emerald supply M:** day 1 279.55 / 259.52 / 279.56; day 100 1,038.61 / 926.50 / 890.81; day 200 1,232.24 / 1,315.52
  / 1,281.62. Growth over days 101 to 200, g_M = M200 / M100 - 1: 0.186 / 0.420 / 0.439. Sinks' growth g_K (K = emeralds
  destroyed so far): 1.837 / 2.115 / 2.038. The check passes under D-E42 (relative growth of M against relative growth of
  the cumulative sinks). Stricter readings are reported, not asserted: growth of the daily sink flow passes seeds 1 and 2
  and fails seed 3 (sinks +4.5% against M +44%); sources at most sinks a day fails all three.
- **Sources and sinks:** sources a day 7.61 / 7.29 / 10.99 in the first ten days of the second half and 7.21 / 6.01 /
  9.28 in the last ten; sinks a day 3.97 / 1.82 / 2.92, then 4.82 / 2.83 / 3.05. Created in 200 days 1,953.89 /
  1,724.20 / 1,815.19 (minted 713.86 / 734.35 / 717.67, mined 252.03 / 131.85 / 155.52, `town_income` 988 / 858 / 942:
  the starting purse of each newly founded town; the legacy refill is off, D-E34). Destroyed 725.68 / 410.87 / 535.89
  (upkeep 460.50 / 200.28 / 278.01, attrition 197.97 / 141.96 / 164.26, janissaries 66.8 each, arrears 0.41 / 1.83 /
  15.82, companies 0 / 0 / 11.0). So the supply still grows about 2 a day at day 200 (R-E44). One extra 400-day run of
  seed 1 (not committed): M 1,417.90 on day 300 and 1,598.09 on day 400, about 1.8 a day, nearly linear.
- **Price level P** (population-weighted mean of design 4.4): day 1 0.86 / 0.88 / 0.86; day 100 0.58 / 0.57 / 0.57;
  day 200 0.52 / 0.53 / 0.54 (the minimum; the maximum is day 1). P sits near the price floor (R-E43): `price_rules`
  default floor 0.5 and ceiling 2.0, so "P within 0.5 to 2.0" is guaranteed by the clamp. Day 200 price factors: food
  0.59 / 0.62 / 0.62, goods 0.64 / 0.75 / 0.86, luxury 0.50 / 0.50 / 0.53, wood, stone and ore 0.50. People in towns at
  the 0.5 floor: wood, stone, ore 0.98 to 1.0; luxury 0.98 / 0.97 / 0.93; food 0.26 / 0.21 / 0.16; goods 0.31 / 0.32 /
  0.26. Prices follow stock and demand (design 9.1), not M; prices fell, they did not rise, so the spec's aim that
  emeralds stay valuable holds.
- **Tick cost:** `EconomyDay` alone worst 0.13 to 0.43 ms; the whole economy dawn (EconomyDay, ExchangeModes,
  MarketDay, mining, Taxes, Storehouse, EmeraldPolitics) worst 0.92 to 1.82 ms after day 1, varying run to run; day 1 up
  to 24.4 ms (class loading, left out of the assertion). Limit 20 ms.
- **Bankrupt factions on day 200:** 1 / 2 / 1 (territory and power on; the storehouse soak without them had none).

Treasury trends per government on day 200 (seeds 1 / 2 / 3; mean treasury per faction, and 30-day income a day from
`EconomyDay.income`):

| Government | Mean treasury | Income a day |
|---|---|---|
| clan_chiefdom | 0.00 / 0.00 / 0.39 | 0.12 / -0.71 / -0.21 |
| jarldom | 0.00 / 0.00 / 4.13 | 0.08 / 0.00 / 0.14 |
| merchant_republic | 114.39 / 220.96 / 105.07 | 2.33 / 3.99 / 2.37 |
| military_order_state | 84.57 / 243.58 / 191.82 | 2.62 / 4.15 / 3.50 |
| mining_free_town | 127.78 / 149.63 / 169.08 | 3.97 / 3.08 / 1.55 |
| pharaonic_throne | 8.58 / 21.27 / 0.00 | 0.20 / -0.14 / 0.00 |
| sapa_empire | 0.00 / 0.00 / 9.17 | 0.00 / 0.07 / 0.52 |
| shogunate (two factions) | 166.05 / 111.42 / 133.08 | 1.59 / 0.98 / 1.10 |
| sultanate | 140.21 / 135.05 / 107.15 | 3.56 / 3.05 / 2.31 |

No tuning was made in Phase 5: every asserted exit criterion passes with the shipped numbers. The candidate tunings are
listed under R-E43 and R-E44.

## Open decisions

| Spec open decision (default) | Status | Evidence of the shipped default |
|---|---|---|
| Physical or abstract emeralds for player factions. Default: physical, in the capital Treasury | done (default kept, D-E1) | A player's faction keeps no abstract emeralds; payments to it arrive as emerald items (PAY caravan), what it owes is a `Due` paid by a button (`CN: economy/treasury/Due`, `Dues`, `CN: core/EconomyPages`; design 20.2). Counted every 100 ticks only where the chunks are loaded (`CN: core/WarehouseTreasury`); since Capitals the capital's Treasury hut holds them (`CN: core/TreasuryHutStorage`, set by `CN: core/CapitalHutKeeper`), else the Warehouse. `economy/PlayerTreasuryTest`, `TradeGameTests` stage 8 |
| Trade Post coins. Default: if installed, a fixed exchange rate to emeralds rather than replacing them | partly (D-E2) | The emerald is never replaced: with the economy on, `trade.useTradePostCoins` and `trade.currencyItem` are ignored and logged (`CN: core/TradeService`). The fixed rate is not built: no `coinsPerEmerald` key exists in `CN: config/NationsConfig` (design 17 planned `tradePost.coinsPerEmerald`), because Trade Post is not in the pack and its coin is unverified (design 20.2) |
| Can players sell to AI markets directly? Default: yes at Friendly standing or better, at the AI market's prices | done with a departure (D-E3) | In-person selling at an AI town needs Friendly or better (`CN: core/TradeService.personRefusal`, `Market.Refusal.NOT_FRIENDLY`, design 20.10); GameTest `TradeGameTests` stage 5b. Reading (ours, flagged): state-to-state trade on the Town Hall's Nations page keeps its old rule (any standing but Hostile); AI towns build no Market hut, so there are no AI stalls to sell at. Scott may prefer the Friendly rule everywhere |
| D-E4 (ours, flagged): AI emeralds "physical when loaded" | done (reading kept) | AI money is always the ledger; physical only at a hand-over with a player, debited before items are created (design 2.6). The spec's "physical when loaded" is not built |
| D-E34 (ours, flagged): the legacy purse refill | done (default off) | `EconomySettings.legacyPurseIncome` false; `economy.money.legacyPurseIncome = true` restores it (design 20.12). A new town still opens with half its purse cap, booked `town_income` |

## Open items for Scott

Questions and in-game checks (risks-and-questions.md, each entry; defaults kept until he answers):
1. R-E25 A Market commits the player to wages: should jobless adults be spared the "priced out" happiness factor?
2. R-E30 The Coin Mint pays less than a market (0.22 emeralds a raw iron, cap 2 a day): is the Mint worth pressing?
3. R-E32 Selling in person now needs Friendly: is Friendly the right bar?
4. R-E34 Richness reads the surface biome only: does the start log line list the emerald biomes his pack has?
5. R-E35 An AI town can run out of money: after a few days of selling to one AI town, does it still buy, and how long
   does it take to recover?
6. R-E37 The emerald-poor rules change little (few poor faction-days in the 4b soak): once players drain AI purses, are
   more factions poor?
7. R-E39 Emerald borders take a while to count after a start: does `/colonynations territory adjacency <faction>` show
   the "emerald country" line, and does the "Shared border" modifier grow faster there?
8. R-E43 P falls to near the price floor: should one of the candidate tunings (a lower floor, cover counting the storage
   cap, AI towns trading surplus away) be made?
9. R-E44 Treasury money has no attrition, so the supply grows about 2 a day: should one of the candidate tunings
   (treasury upkeep or attrition, ore out of the kind tax, a lower mint cap) be made?

Also unseen in game: the Market blueprints in the three styles, built and upgraded (R-E22).

## Risks still open

From the register (risks-and-questions.md), the important ones still open:
- R-E5 Inflation from player inflow: the Phase 5 soak has no player inflow; I cannot confirm a run with 2 or 10 a day.
- R-E9 Colony Freight may report Colony Nations' rack extractions as stock discrepancies (in-game check).
- R-E16 Unpaid player dues have no consequence beyond the debt shown.
- R-E18 Money paid to a faction id missing from the world state is lost (no live flow does it).
- R-E22 Market blueprints unseen in game.
- R-E26 Stalls are the Market's racks; the Merchant requests no stock.
- R-E27 Colony Relations friends and traits are not read for sharing.
- R-E29 One unexplained failure in an early pure-suite run, not seen again.
- R-E31 Taxing a player colony moves money out of its circulation (unseen in game).
- R-E36 A poor Sultanate town pays less jizya than its formula.
- R-E40 Player colonies and real AI colonies have no storehouse; no Storehouse page.
- R-E41 Only the two ration governments issue; other storehouse governments' kind taxes pile up at the capital.
- R-E42 Kind taxes feed the Mint (supply 2 to 4% higher on day 200 with the storehouse on).
- R-E43 P near the price floor: towns' stocks of wood, stone, ore and luxury far above demand; no tuning made.
- R-E44 Faction treasuries have no attrition; the supply grows about 2 a day at day 200 and 400; design 4.2's H* bound
  covers household money only; no tuning made.

## Version and PRs

| Phase | PR | Merge | Version |
|---|---|---|---|
| 0 (docs) | 63 | 8495600c | none |
| 1a | 65 | 52861f32 | 0.41.0-economy1a |
| 1b | 90 | 3a8f15e8 | 0.73.0-economy1b |
| 2a | 94 | 81ca1969 | 0.78.0-economy2a |
| 2b and 3a | 101 | 5b7e2194 | 0.85.0-economy2b |
| 3b | 106 | bf528e32 | 0.88.0-economy3b |
| 4a part 1 | 109 | 0be1207d | 0.90.0-economy4a1 |
| 4a parts 2 and 3, 4b parts 1 and 2 | 112 | 622bf5de | 0.93.0-economy4b2 |
| 4b parts 3 and 4 | 115 | 8161478d | 0.95.0-economy4b4 |
| 4b part 5 | 117 | 738fcc16 | 0.98.0-economy4b5 |
| 5 | this PR | open | 0.99.0-economy5 (provisional) |
