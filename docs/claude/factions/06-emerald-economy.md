# Emerald Economy (spec 06): as-built notes

Moved here word for word from `.claude/rules/factions.md` on 2026-12-10 so they are no longer attached to every
session that opens a Colony Nations file. Read this file before you change this module. Add new notes for this
module at the end of this file, oldest first, one bullet per phase or decision.

- Emerald Economy (spec 06) Phase 0 (docs only, version unchanged; this thread "Build Emerald Economy faction module"):
  `mods-src/colonynations/docs/economy/` (ground-truth: MineColonies has no currency, wage, market or upkeep code;
  vanilla 1.21.1 emerald ore in 10 biomes, y -16 to 480; Colony Nations' 32 money flows; design with the six formulas
  and worked examples; roadmap 0, 1a, 1b, 2a, 2b, 3, 4a, 4b, 5; risks R-E1..R-E15, readings D-E1..D-E14) and Historical
  Basis section 19 `basis-economy` (X1-X79). Spec defaults kept and flagged: D-E1 player emeralds physical (capital
  Warehouse stand-in until spec 08), D-E2 Trade Post coins at a fixed rate, D-E3 players sell to AI Market stalls at
  Friendly+. Sources corrected the spec's section 3 table (D-E8): Sultanate mixed, Pharaonic rations plus barter,
  Holy Lordship marketplaces without coin. Next: Phase 1a (ledger, logged `Treasury` facade, bankruptcy).
- Emerald Economy (spec 06) Phase 1a (0.41.0-economy1a, design 20.1): every emerald a faction or AI town gains or
  spends is a logged transfer (`economy/treasury/MoneyLedger`, categories, 30-day books per faction, capped log,
  `WorldState.economy`); `government/Treasury` is the logged facade (`income(state, n, amount, day, Category)` replaced
  the old two-argument `income`; `funds`/`spend` signatures kept, `pay` and `upkeep` added). Unpaid upkeep becomes
  arrears and bankruptcy (`GovState.bankrupt`, Stability target -5, `BankruptcyEvent`); Balance of Power income reads
  the books (D-P9 retired). Conservation (total = baseline + created - destroyed + pending purse refills) is asserted
  every day of the faction soaks. `/colonynations economy treasury|supply|log|give|take`, config section `economy`,
  API `treasury`, `moneySupply`, `transfer`. Next: Phase 1b (player treasury, dues, Treasury window).
- Emerald Economy (spec 06) Phase 1b (0.73.0-economy1b, design 20.2): a player's faction keeps no abstract emeralds.
  Money paid to it is delivered as emerald items (PAY caravan) to the capital; what it owes is a `Due` the player pays
  from the Government bookmark's Treasury page (inventory, then the capital Warehouse). Its emeralds are counted every
  100 ticks only where the chunks are loaded (`core/TreasuryStorage`, default `WarehouseTreasury`; spec 08's Treasury
  hut can replace it with `EconomyService.setTreasuryStorage`). `Treasury.wealth` (count for players) feeds the
  tribute shares; `Treasury.funds` unchanged. Currency is always the emerald while `economy.enabled`. Faction panel
  Economy tab and Trade Post coins moved to Phase 2a.
- Emerald Economy (spec 06) Phase 2a (0.78.0-economy2a, design 20.3): `exchange_modes/` for the 13 governments (each
  field cites Historical Basis section 19 or says UNVERIFIED; `tools/validate_data.py` economy_checks), the shared
  valuation table `valuations/` (D-E15: a resource unit = 16 of its reference item, so joint projects cost the same),
  `price_rules/`, `economy/barter` (fair barter within 10%, 2% for Jarldom's weighed emeralds), the 30-day reform
  transition of the coin share with a Stability cost, barter at the Town Hall market when both factions' modes barter,
  the Faction panel's sixth tab "Economy", plunder delivered to a player's faction. `no_internal_market` moves to 2b and
  `ration_economy` to 4b (D-E17). Next: Phase 2b (Market hut, prices).
- Emerald Economy (spec 06) Phase 2b part 1 (0.85.0-economy2b, design 20.4): `economy/market/PriceFormula` and
  `MarketDay` price every resource in every town each dawn (design 9.1; `controlled` rules for governments with price
  rules), keep a 30-day history in `EconomyRecord.priceHistory` and post `PriceSpikeEvent`; `trade/Prices` reads
  `Settlement.priceFactor`, and `Market.refresh` re-prices after a trade. Economy off = the old need/surplus formula.
  D-E18 (demand floor 0.1, open orders 0), D-E19 (2b in two parts, one PR), R-E20, R-E21.
- Emerald Economy (spec 06) Phase 2b part 2 (0.85.0-economy2b, design 20.5): Market hut `colonynations:blockhutmarket`
  (building `cn_market`, max level 3, job `merchant`, package `markethut/`, registered like the temple), stalls 2/4/6
  racks, three jar packs "Colony Nations Markets: Valeborn/Northfolk/Sunreach" from `tools/blueprints/gen_markets.py`
  (CI `--check`), the Markets page on the Government bookmark (prices against last week, spikes), closed rule
  `MarketHut.closedReason` (economy off, Sapa `no_internal_market`, modes without an internal market). D-E20..D-E22,
  R-E22, R-E23. GameTests `MarketGameTests`, TradeGameTests stage 6c. Next: Phase 3, citizen trade.
- Emerald Economy (spec 06) Phase 3a (0.85.0-economy2b, same PR as 2b, design 20.6): `economy/citizen/Purchasing`; each
  dawn `MarketDay` sets a simulated town's purchasing power (food, goods and luxury output per person over the needs
  basket at its dawn prices, D-E23) and morale term 10 x h, which `WorldSim` adds; sharing formula ready for 3b.
  `FactionSoakTest` runs the economy dawn (exchange modes, prices) as the server does. R-E24. Next: 3b, citizen trade.
- Emerald Economy (spec 06) Phase 3b (0.88.0-economy3b, design 20.7): ledger accounts HOUSEHOLD (`h:<sid>|<citizen>`) and
  PAYROLL (`p:<sid>`) in `MoneySupply.total`; `EconomyRecord.households/payroll/citizens/paydays`;
  `core/CitizenTradeService.tick` (after `EconomyService.tick`) runs `CitizenTrade.due` batches (8 adults, L slots a
  minute, per-settlement phase), stalls = `BuildingMarket.getContainers` racks in loaded chunks, seller = payroll
  (player town) or purse (AI town); `colonynations_economy` happiness once a minute; tags `colonynations:clothing`,
  `colonynations:luxury` from `tools/textgen/economy.py`. GameTest TradeGameTests stage 6c `citizenTrade`.
- Emerald Economy (spec 06) Phase 4a part 1 (0.90.0-economy4a1, design 20.8): pure `economy/tax/Taxes.dawn` runs in
  `EconomyService.onNewDay` after `MarketDay` (and in `FactionSoakTest`); AI factions only, capital neither taxed nor
  paid; categories TAX, WAGES, MINTED; `price_rules` fields taxCoin, wagePerWorker, unpaidWagesStability,
  mintPerOreUnit, mintCap, mintBufferDays; institutions `mint` and `mine_wages` are mechanics (audit 68/2);
  `-Dcolonynations.taxesOff=true` turns the step off. Kind and labour taxes wait for 4b (D-E27).
- Emerald Economy (spec 06) Phase 4a part 2 (0.93.0-economy4b2, PR #112, design 20.9): `Taxes.playerColonies` taxes each citizen's
  wage of yesterday (`CitizenTrade.State.wage`, `incomeDay`) from the household to the faction (a payout delivered as
  emeralds), rate `Taxes.playerRate` = taxCoin x tax policy x (1 + the capital Treasury's `tax`) x coin share; `Taxes.playerTaxes`
  false while War 'N Taxes is loaded (D-E7). Pure `economy/mint/CoinMint` (per item = mintPerOreUnit x item value / ore
  unit value; tag `colonynations:mint_ore` = raw iron and raw copper valued as their ingots; whole items while they fit
  the day's cap); `EconomyService.mint` (Treasury page button `gov:treasury_mint`; lang `colonynations.economy.mint.*`);
  `Taxes.mintCap` = (rules.mintCap + capital `mintCap`) x 2 with the `mint` institution. Capitals OK'd the reworded
  `colonynations.capital.huts.tax` line. GameTest TradeGameTests stage 8e.
- Emerald Economy Phase 4a part 3 (0.93.0-economy4b2, design 20.10): `TradeService.personRefusal` (in-person selling
  needs Friendly+, `Market.Refusal.NOT_FRIENDLY`; `foreignCitizenTrade` false refuses all in-person trade), `Market.Terms.trade`
  (`unitSell` x (1 + trade), the town's purse pays), `MarketDay.damp` (capital `priceDrift`). Capitals OK'd the reworded
  `colonynations.capital.huts.trade` line. GameTest TradeGameTests stage 5b.
- Emerald Economy Phase 4b part 1 (0.93.0-economy4b2, design 20.11): pure `economy/geo/EmeraldCountry` (set, richness,
  mining at dawn before taxes, booked `mined`), server `core/EmeraldCountryService` (scan once per start: tag + ore
  features via `Biome#getGenerationSettings().features()` incl. nested + config; samples 9 chunks a tick at y 256 via
  the biome source; `EconomyRecord.emeraldSet` fingerprint resamples), `Settlement.emeraldRichness` (-1 = unsampled),
  `price_rules.emeraldsPerMineLevel` 0.10, config `economy.geography.mining`/`extraBiomes`, biome tag generated by
  `tools/textgen/economy.py` (Terralith entries `required: false`). GameTest `EconomyGameTests.emeraldCountryIsReadWithoutLoadingChunks`.
- Emerald Economy Phase 4b part 2 (0.93.0-economy4b2, design 20.12): `EconomySettings.legacyPurseIncome` default false
  (`Market.purse` refills only when `purseRefill()`), `MoneyLedger.attrition` (0.002/day of AI town purses + households,
  booked destroyed `attrition`), `Taxes.townLine` (each town purse pays its line to the faction; economy off =
  `Treasury.income`), used by `Sultanate.day` (jizya) and `Institutions` (metics). `SultanateTest` runs with the economy
  off. `FactionSoakTest.twoHundredDaysWithAndWithoutThePurseRefill` prints `[refill-soak]`.
- Emerald Economy Phase 4b part 3 (0.95.0-economy4b4, PR #115, after Capitals PR #113 (0.94.0, merge 446b23b), design 20.13): pure `economy/geo/EmeraldPolitics`
  (Mineral Wealth x(1 + 0.5 R_near), R_near on a 4-chunk grid within 24 chunks stored in `EconomyRecord.near`;
  `contestedBonus` +2 to `Wars.Plan.emerald` for `Cession.cedes` goals when the target holds richness > 0 and the
  attacker none; emerald-poor = 30-day income < upkeep (`EconomyRecord.poor`): `propose_trade` x1.25, `raid` x1.15,
  conquest V x1.15, `AiDiplomacy.tributeFits` asks tribute as the stronger side). Hooks `Goals.goalHook`/`actionHook`
  (default 1; `Goals.resetHooks()`), set by `EmeraldCountryService.hook`; config `economy.geography.politics`.
  `Wars.Plan` has a new component `emerald` before `score`. `FactionSoakTest.twoHundredDaysWithAndWithoutEmeraldPolitics`.
- Emerald Economy Phase 4b part 4 (same version, design 20.14): `territory/Adjacency.Counts` has a 4th component
  `emerald` (emerald-country chunk sides of shared border edges; the 3-arg constructor stays; `Counts.plus`), counted
  only while `Adjacency.emerald(test)` is set (unknown chunks queued, `drainUnknownEmerald`); `BorderEffects.pressure`
  = min(1, base + `emeraldWeight` x emerald / (2 border)), `emeraldWeight` 0 unless the economy sets it (config
  `economy.geography.borderWeight` 0.25). `EmeraldCountryService.borders` samples 9 queued chunks a tick.
  `TerritoryGameTests` adjacency check compares the three territory counts only.
- Emerald Economy Phase 4b part 5 (0.98.0-economy4b5, design 20.15): pure `economy/tax/Storehouse.dawn` after `Taxes.dawn` (server
  `EconomyService.onNewDay`, `FactionSoakTest`): AI factions' non-capital ABSTRACT/REAL holdings (not outposts while
  `Outposts.settings.enabled()`) move min(stock, min(0.9, kind + labour) x output, room) per resource to the capital
  stock; kind = taxKind x pi x (1 - c) where the mode's `tax` has "kind", labour = labourShare x pi where it has
  "labour"; modes `rations`/`redistribution` with `storehouse` issue shortfalls (need x issueDays - stock, shared by
  need) and set `Settlement.economyMorale` = moraleWeight x h(adequacy, adequacyFloor). Goods only, no money.
  `price_rules` taxKind, labourShare, issueDays, adequacyFloor, adequacyFood/Goods/Luxury; config `economy.storehouse`;
  `Storehouse.active` (soak switch); `ration_economy` mechanic (audit 69/7/0/1). `StorehouseTest` (6), soak
  `twoHundredDaysWithAndWithoutTheStorehouse` prints `[storehouse-soak]`.
- Emerald Economy Phase 5 (0.99.0-economy5, design 20.16): pure `economy/market/PriceLevel` (weight, of, ratio, mean;
  measurement only), `PriceLevelTest` (3). `FactionSoakTest.economyTrace` prints `[economy-day]` rows; every run's
  `econ` map now has P (min, max, day 1/100/200, NaN days), "EconomyDay worst ms", "economy dawn worst ms", sources and
  sinks a day (early second half, last ten days), "created/destroyed day 100", "source <cat>", "sink <cat>"; with the
  trace, "treasury <gov>", "income a day <gov>", "price factor <res>", "at the floor <res>".
  `twoHundredDaysEconomySoak` (territory + power on, shipped valuation table) prints `[economy-soak]` and asserts D-E42.
  Spec 06 completion report: `docs/economy/completion-report.md`. R-E43 (P at the floor), R-E44 (treasuries no attrition).
