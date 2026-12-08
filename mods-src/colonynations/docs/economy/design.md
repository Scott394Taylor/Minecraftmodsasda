# Emerald Economy (spec 06): design

Spec: `docs/specs/factions/06_Emerald_Economy_Prompt.md`, under `00_Shared_Project_Rules.md` (00 wins; Rule 1 outranks
everything). Ground truth: [ground-truth.md](ground-truth.md). Roadmap: [roadmap.md](roadmap.md). Risks, readings and
decisions: [risks-and-questions.md](risks-and-questions.md). History: Historical Basis section 19 `basis-economy`
([../government/historical-basis.md](../government/historical-basis.md#basis-economy)).

Written 2026-12-07 against `main` at 77e67d2 (Colony Nations 0.39.0-outposts1b), MineColonies 1.1.1420 (tag
`v1.21.1-1.1.1420`), vanilla 1.21.1 data. Every number below is **game balance** unless it is marked as the spec's or
cited to the Historical Basis. Every formula has a worked example (Rule 10). Anything this design relies on that is not
verified is `UNVERIFIED` with a fallback, and listed in the risk register.

## 1. What the Emerald Economy is

Emeralds become the one currency between factions and a resource governments must plan around. Inside a faction, how
people get goods follows the government's documented historical model: coin markets, barter, rations, state
redistribution, or a mix (spec brief and section 3).

### 1.1 The spec's sections and where this design answers them

| Spec | Topic | Here |
|---|---|---|
| Phase 0 | Ground truth (5 items) | [ground-truth.md](ground-truth.md) |
| 1 | Emeralds between factions, barter, Sapa state-to-state, people never priced | 3, 8 |
| 2.1 | Treasury, physical vs abstract, hand-off rules | 2 |
| 2.2 | Sources and sinks, balance, money-supply formula | 4 |
| 2.3 | Geography | 5 |
| 2.4 | Mint | 6 |
| 3, 3.1 | Exchange mode by government, mode rules, reform | 7 |
| 4 | Market hut, citizen trade, sharing, price, purchasing power, taxes, performance | 9 to 13 |
| 5 | Treasury, Market, Faction panel economy tab, Storehouse windows | 14 |
| Data, persistence, networking | Folders, save, no duplication | 15 |
| Public API | Queries, registration, transfer, four events | 16 |
| Deliverables 6, 7 | GameTests, 200-day soak | 18 |
| Deliverable 8 | Compatibility | 19 |
| Deliverable 9, 10 | Roadmap, risks | [roadmap.md](roadmap.md), [risks-and-questions.md](risks-and-questions.md) |

### 1.2 Packages (spec deliverable 3)

The spec names 13 packages. Colony Nations already has `api`, `ui`, `network`, `data`, `integration`, `config` and
`command`, so those spec names map to the existing packages, as spec 02 did (its design section 14.5). The new pure
packages live under `economy/` and never import MineColonies or NeoForge, so they run in plain JUnit.

| Spec package | Package in Colony Nations | Holds |
|---|---|---|
| `currency` | `economy/currency` | `Currency` (the emerald item id, the Trade Post rate), `Money` rounding |
| `treasury` | `economy/treasury` | `Account`, `Ledger`, `Transfer`, `Category`, `Bankruptcy` |
| `market` | `economy/market` | `PriceRules`, `PriceBook` (per settlement), `MarketDay` |
| `barter` | `economy/barter` | `Valuations`, `Barter` |
| `redistribution` | `economy/redistribution` | `Storehouse`, `Adequacy` |
| `mint` | `economy/mint` | `Mint` |
| (shared) | `economy` | `ExchangeModes`, `EconomyRecord` (the save), `EconomyDay` (the daily run), `MoneySupply` |
| `api` | `api` | new methods on `INationsApi`, events in `api/event` |
| `ui` | `ui` | `WindowTreasury`, `WindowMarket`, the Faction panel's Economy tab, the Storehouse page |
| `net` | `network` | payloads for the windows |
| `data` | `data` | `ExchangeModeDef`, `ValuationDef`, `PriceRuleDef`, `TaxRuleDef` |
| `integration` | `integration` | `TradePostLink`, `WarNTaxesLink`, `RelationsLink` (sharing, IMC) |
| `config` | `config` | section `economy` in `NationsConfig` |
| `command` | `command` | `EconomyCommands` (`/colonynations economy ...`) |

Server side: `core/EconomyService` runs the daily step and owns everything that touches MineColonies (warehouse counts,
citizen happiness, the Market hut).

### 1.3 Existing code it builds on

Ground truth section 9 maps every money flow that exists today (32 rows). The ones this design changes:
`government/Treasury` (kept as a facade, section 2.4), `trade/Market` purses (section 4.3), `core/TradeService.currency()`
(section 3.2), gifts and tribute quests (section 3.3), the peace term `tribute` (`Wars.applyTerm`, section 3.3),
intercepted caravans (section 3.3), `core/WarehouseStore` chunk loads (section 2.6), the BoP income stand-in D-P9
(section 2.8), the four institutions that wait for this module (`ration_economy`, `no_internal_market`, `mint`,
`mine_wages`; sections 6, 7, 11, 12) and the tax policies (section 11).

## 2. Accounts, the ledger and the treasury (spec 2.1, "Data", "Public API")

### 2.1 Accounts

Every emerald the module knows about sits in exactly one account. An account is a key and a balance in emeralds
(a `double`, rounded to 0.01 after every transfer).

| Kind | Key | Where the balance lives | Form |
|---|---|---|---|
| `FACTION` | faction id | `Nation.treasury["currency"]` (unchanged field) | abstract for AI; for players see 2.5 |
| `TOWN` | settlement id | `Settlement.purse` (unchanged field): the town's households and market | abstract |
| `CITIZENS` | colony id | `EconomyRecord.citizenPurses` (real colonies with a Market, section 10) | abstract |
| `DUE` | faction id + creditor | `EconomyRecord.dues` (absorbs `GovState.ransomDue`, `tributeDue`) | abstract, owed to a player |
| `WORLD` | category | not stored; the ledger's other side for money created or destroyed | none |

`WORLD` is how sources and sinks are written: mining credits a faction from `WORLD:mined`; armament upkeep debits it
to `WORLD:upkeep`. That makes every faucet and drain visible in one place (spec "logged in the ledger").

### 2.2 Transfers

One method moves money: `Ledger.transfer(from, to, amount, category, day, note)`.

1. `amount` must be finite and above 0; anything else is refused (`INVALID`).
2. If `from` is not `WORLD`, its balance must cover `amount`, else the transfer is refused (`INSUFFICIENT`) and nothing
   moves. There is no partial transfer: callers that used to take "what is there" (`Treasury.spend`) first ask
   `available` and transfer that.
3. Both balances change in the same call; the entry is appended to the faction's 30-day income/expense table and to
   the capped transfer log (last 200 entries per faction, last 2,000 overall).
4. A `TreasuryChangedEvent` is queued (posted once per faction per tick, with the net change, so a busy day does not
   post hundreds).

Conservation, checked by a unit test after every simulated day:

    sum of all account balances(t) = sum of all account balances(0) + created(0..t) - destroyed(0..t)

where `created` sums transfers from `WORLD` and `destroyed` sums transfers to `WORLD`.

**Worked example.** Faction A (treasury 50) sends faction B (treasury 10) a gift of 24, then pays 2 armament upkeep,
then mines 0.6. Balances: A 50 - 24 - 2 + 0.6 = 24.6, B 10 + 24 = 34. Sum before 60; created 0.6; destroyed 2; sum
after 60 + 0.6 - 2 = 58.6 = 24.6 + 34. A third transfer of 30 from A is refused (24.6 < 30) and nothing moves.

### 2.3 Categories

Categories name what a transfer was for. They drive the Treasury window's breakdown and the soak report. Each is either
a **source** (from `WORLD`), a **sink** (to `WORLD`) or a **move** (account to account).

| Category | Type | Today's code (ground truth 9) |
|---|---|---|
| `mined` | source | new (section 5) |
| `minted` | source | new (section 6) |
| `player_in` | source | player pays an AI faction or town (trade, events, gifts, dues paid) |
| `town_income` | source | the purse refill (`Market.purse`), until Phase 4a replaces it (section 4.3) |
| `tax` | move | town or citizens to faction (section 11); jizya and the metics' tax become taxes (they are faucets today) |
| `wages` | move | faction to town or citizens (section 11) |
| `trade` | move | settlement of a deal between AI sides |
| `tribute`, `reparations`, `ransom`, `gift`, `project`, `charter`, `mercenaries`, `bribe` | move | the inter-faction payments of spec section 1 |
| `upkeep` | sink | armament, council and core buildings (spec 2.2 sinks) |
| `construction` | sink, half | half of a build's emerald cost is used up as material (section 4.2) |
| `companies` | sink | hired companies (Merchant Republic) |
| `player_out` | sink | money paid to a player leaves the abstract world as items |
| `attrition` | sink | household money lost or hoarded (section 4.2) |
| `admin` | source or sink | `/colonynations economy give|take` |

### 2.4 `Treasury` stays a facade

`government/Treasury` keeps its three public signatures, because Outposts and five other callers use them
(the Outposts thread asked for `funds(state, n, day)` and `spend(state, n, cost, day)` to stay):

- `funds(state, n, day)`: unchanged meaning (treasury plus, for AI factions, the capital's purse), but it becomes a
  **pure read**. Today it tops up the purse as it reads (ground truth 9.5), so a read changes the save; from Phase 1a
  the purse refill runs once at dawn in `EconomyDay` instead.
- `income(n, amount)`: a transfer from `WORLD:<category>`; the old two-argument form logs category `other`, and each
  existing caller moves to an overload with its category (`ransom`, `tax` for jizya, and so on).
- `spend(state, payer, amount, day)`: takes `min(amount, available)` from the treasury first, then the capital's
  purse, as today, each as a logged transfer; returns what was paid. Callers that owe money which must not vanish
  (tribute, ransom) pass a payee so the money moves instead of being destroyed.

### 2.5 Player factions: physical emeralds (open decision, spec default kept; D-E1)

Spec: "Player factions: emeralds are physical items in the capital's Treasury building (08), which can be stolen or
captured." Default kept. Spec 08 builds the Treasury building later, so until then:

- **Stand-in (labeled):** the player faction's treasury is the emeralds in the capital colony's MineColonies
  Warehouse (its racks). Nothing new holds them; they can be taken by anyone who can open the racks, which is the
  spec's "can be stolen". When spec 08 adds the Treasury building, the count moves there.
- **Counting never loads a chunk** (Rule 5). `EconomyService` counts the racks only while the warehouse's chunks are
  already loaded (`level.hasChunkAt` before reading; the warehouse API needs loaded chunks, ground truth 3). The last
  count and its day are saved and shown as "counted on day N".
- **Nothing leaves a player's storage without a player action** (Rule 6 spirit, and Scott's charter). Every payment a
  player faction owes becomes a `DUE` entry the player pays with a button in the Treasury window, from their inventory
  first and then the counted racks, exactly as `TradeService.pay` does today. The two existing automatic removals
  (signed contract deliveries, weekly project upkeep) stay as they are: the player signed them.
- **Money to a player** (sales, ransom, tribute, dues) arrives as items: a PAY delivery to the capital's warehouse, as
  `GovernmentService.deliverRansoms` does today. The abstract side records it as `player_out`.
- The hidden abstract `Nation.treasury` a player faction has today (filled only by peace `tribute`, ground truth 9.4)
  is paid out once, at the first dawn of Phase 1b, as a PAY delivery, and stays 0 afterwards.

### 2.6 AI factions: abstract ledger, physical only at a hand-over (reading; D-E4)

Spec: "AI factions: emeralds are an abstract ledger when not loaded, and physical when loaded. Write the hand-off rules."
`settlement/HandOff` keeps AI stockpiles abstract on purpose (MineColonies workers dump and couriers move anything put
into racks, ground truth 1 and 3), so writing an AI treasury into racks when a town loads would let it be moved, lost or
counted twice. The hand-off rules:

1. An AI faction's emeralds are always the ledger. Loading or unloading a chunk never moves money.
2. They become physical only at a **hand-over** with a player: a trade, a payment, a ransom, a sale at a Market stall.
   The ledger is debited and the same number of emerald items is created in the player's inventory or delivered to the
   player's warehouse, in one server step (`player_out`). The reverse (items taken from the player, ledger credited,
   `player_in`) is the same in the other direction.
3. A hand-over that fails half-way (inventory full, colony gone) delivers the rest as a PAY caravan or a drop at the
   Town Hall, as today; it never re-credits the ledger and never creates more items than were debited.
4. Spec 08's AI Treasury building may later show the balance (a display), never hold it.

This is a reading of "physical when loaded" and is flagged (D-E4).

### 2.7 Bankruptcy (spec "Bankruptcy (treasury below zero with upkeep due)")

An upkeep line that cannot be paid in full is not dropped: the unpaid part becomes **arrears**
(`EconomyRecord.arrears[faction]`). A faction is bankrupt while

    funds - arrears < 0   and   upkeep was due today

The day it becomes bankrupt `BankruptcyEvent(faction, shortfall, arrears)` is posted once; it is posted again only after
the faction has been solvent for 10 days. While bankrupt: arrears are paid first from any income; Stability target -5;
Janissary and company pay are arrears (their existing unpaid effects apply). Arrears older than 60 days are written off
(`WORLD:written_off`), Legitimacy -5.

**Worked example.** Faction C has funds 3.0 and owes upkeep 4.4 (armament 0.2 x a = 2 x 11 holdings = 4.4). It pays
3.0, arrears 1.4; funds - arrears = 0 - 1.4 < 0 with upkeep due: bankrupt, event shortfall 1.4. Next dawn mining gives
0.6: it pays 0.6 of the arrears (now 0.8) before anything else.

### 2.8 Balance of Power reads the ledger (retires D-P9)

Spec 04's Economics pillar uses "funds" and "income". D-P9 used the change in `Treasury.funds` as income, which counted
the purse refill and every one-off payment. From Phase 1a:

    INCOME(f) = (sum of f's sources and incoming moves over the last 30 days
               - its outgoing moves to other factions over the last 30 days) / 30

Upkeep is not subtracted (it is spending, not lower income). **Worked example:** over 30 days a faction mined 18, taxed
60, received 20 tribute and paid 12 ransom: INCOME = (18 + 60 + 20 - 12) / 30 = 2.87 a day.

## 3. Emeralds between factions (spec section 1)

### 3.1 What settles in emeralds

Spot prices, trade contracts, tribute, reparations, ransom, jizya (internal, Sultanate), gifts, joint-project shares,
hired companies and outpost charters (spec list). Each goes through a transfer with its category (2.3). Goods-only
flows that exist today (joint project funding, `reparations` as 20% of stock) stay goods; their **value** is reported in
emeralds through the valuation table (section 8).

### 3.2 The currency item

The currency is `minecraft:emerald`. The existing config `trade.useTradePostCoins` (default true) lets Trade Post's coin
**replace** emeralds; spec 06 says "offer a fixed exchange rate to emeralds rather than replacing them". From Phase 1b:

- `TradeService.currency()` always returns the emerald (the old key is read, ignored, and logged once as deprecated).
- If Trade Post (`mctradepost`, coin `mctradepost:mctp_coin`, ground truth 5) is installed, payments accept its coin at
  `economy.tradePost.coinsPerEmerald` (default 1.0, a fixed rate: the spec's open-decision default, D-E2). Coins are
  never paid out. Trade Post is not in Scott's pack (ground truth 5).

### 3.3 Fixes to today's flows

| Flow (ground truth 9) | Today | From Phase 1a |
|---|---|---|
| Gifts (#11) | items taken, credited to nobody | credited to the recipient's treasury (`player_in` then `gift`) |
| Tribute quests (#13) | items taken, credited to nobody | credited to the demanding town's purse |
| Event "give" above the purse cap (#14) | excess destroyed | the purse has no cap for received money (the cap only limits the refill) |
| Event "receive" shortfall (#15) | paid in full from nothing | paid from the purse, then the faction treasury; any rest is `town_income` (logged, so the soak sees it) |
| Peace term `tribute` (#21) | 20% moved directly, skips the purse, a player winner's share is hidden | a transfer of 20% of `funds`; to a player winner it becomes a delivery (2.5) |
| Intercepted caravans (#9) | cargo destroyed, interceptor +3 war score | cargo goes to the interceptor (AI: its capital stock or treasury; player: a delivery), +3 war score kept |
| Ransom to a player with no government (#16) | destroyed | a `DUE` entry for the player faction, delivered like any due |
| Supply quest rewards (#12) | paid from nothing | paid from the town's purse; if short, `town_income` (logged) |

### 3.4 Barter between factions

Two factions may barter goods for goods when **both** exchange modes allow barter (section 7). The deal is valued with
the shared valuation table (section 8.2); no emeralds change hands unless both modes also use coin. Sapa Empire towns
trade only state to state: its citizens never trade with foreigners (section 7.3).

### 3.5 People are never priced

No account, valuation, listing, stall or trade good may name a person. `tools/validate_data.py`'s
`content_rule_checks` already refuses person words in item ids and trade goods; it is extended to `valuations/` and
`price_rules/`. Ransom is a diplomatic payment through the Government module (spec 01), never a listing.

## 4. Money supply and the price level (spec 2.2)

### 4.1 The money supply

    M(t) = sum of faction treasuries + sum of town purses + sum of citizen purses + sum of dues
           + sum of counted player treasuries

Player emeralds that are not counted (in chests, in inventories) are outside M: they are like money abroad. A player
who pays an AI side brings money in (`player_in`); a player who is paid takes it out (`player_out`).

Day by day:

    M(t+1) = M(t) + mined + minted + player_in - player_out - upkeep - companies - construction/2
             - attrition - written_off

with

    attrition = delta x (sum of town purses + citizen purses)      delta = economy.money.attrition = 0.002 a day

`delta` stands for coin that is lost, buried, worn or hoarded. It is game balance; it is what keeps the supply bounded.
(Hoards are a real historical phenomenon, see the Jarldom row of Historical Basis section 19, but the rate is not
history.) Moves (tax, wages, tribute, trade) do not change M.

### 4.2 Steady state: supply growth below sink growth

With a constant inflow S (mined + minted + player_in - player_out) and constant fixed sinks K (upkeep + companies +
construction/2), household money H tends to

    H* = (S - K) / delta

When H is above H*, the sinks (K + delta x H) are larger than the sources (S), so the supply shrinks; below H* it grows.
The soak (section 18.2) checks that over the last 100 of 200 days the supply's growth rate is at most the sinks' growth
rate, as the spec asks.

**Worked example.** Ten AI factions; six towns in emerald country mine 3.6 a day; three mints strike 6.0; players bring
in 1.5 and take out 0.5; upkeep and companies are 4.0; household money H = 1,500. Day change:
3.6 + 6.0 + 1.5 - 0.5 - 4.0 - 0.002 x 1,500 = +3.6. Steady state H* = (3.6 + 6.0 + 1.5 - 0.5 - 4.0) / 0.002 = 3,300.
At H = 3,300 sources 11.1 equal sinks 4.0 + 0.5 + 6.6 = 11.1 (player_out counted with the sinks); above it the supply
falls.

### 4.3 The purse refill (today's only steady faucet)

Today every AI town's purse refills itself (`1 + 0.25 x population` a day up to `32 + 4 x population`, ground truth 9,
flow #1). Phase 1a keeps the numbers but logs the refill as `town_income` and runs it once at dawn (not on read).
Phase 4b part 2 replaces it (design 20.12, D-E34): a town's money then comes from wages, sales to other towns and
players, and mining; the refill config `economy.money.legacyPurseIncome` stays (default false) so the soak can compare the
two.

### 4.4 The price level

    P(t) = sum_k w_k x p_k(t) / sum_k w_k x v_k

over the six resources k, with weights `w_k` = daily consumption per citizen (`EconomyRules`: food 1.0, goods 0.2,
luxury 0.05) plus building upkeep (wood 0.05, stone 0.05 per level), and `v_k` the reference value (section 8.1). P = 1
means prices at their reference values. The soak reports the population-weighted mean of P over all towns, daily.

**Worked example.** A town with food at 0.77 (v 0.8), goods 4.4 (v 4.0), luxury 8.0 (v 8.0), wood and stone at their
values, weights 1.0, 0.2, 0.05, and wood/stone 0.05 each at 20 levels (1.0 each): numerator
1.0 x 0.77 + 0.2 x 4.4 + 0.05 x 8.0 + 1.0 x 0.5 + 1.0 x 0.3 = 2.85; denominator 0.8 + 0.8 + 0.4 + 0.5 + 0.3 = 2.80;
P = 1.018.

## 5. Geography: where emeralds come from (spec 2.3)

### 5.1 Emerald country

Vanilla 1.21.1 places `minecraft:ore_emerald` (100 tries a chunk, veins of 3, trapezoid from y -16 to 480) in exactly
ten biomes: cherry grove, snowy slopes, meadow, stony peaks, grove, frozen peaks, windswept gravelly hills, jagged
peaks, windswept forest and windswept hills (ground truth 4). No vanilla biome tag matches that set, and Scott's pack
has Terralith, which adds emerald ore to more biomes (ground truth 4, partly `UNVERIFIED`). So the set is **read at
runtime, never hard-coded**:

- At server start, `EconomyService` walks the biome registry and marks a biome "emerald" if its generation settings'
  feature list contains a placed feature whose configured feature is an ore feature targeting a block in the tag
  `c:ores/emerald`. The exact NeoForge/vanilla accessors are `UNVERIFIED` (ground truth, UNVERIFIED list);
  **fallback:** a data tag `colonynations:emerald_biomes` (shipped with the ten vanilla biomes plus any listed by a
  compat datapack) and a config list `economy.geography.extraBiomes`.
- Territory (spec 03) already samples each chunk's biome for terrain costs (`territory/TerrainRules`), so the emerald
  flag is one more bit per sampled chunk. No chunk is loaded for it.

### 5.2 Richness and mining

For a settlement s, richness R_s = the share of sampled chunks in its territory (or, without territory, within 4 chunks
of its centre) whose biome is emerald. Simulated towns mine emeralds:

    mined_s = e x R_s x sum of mine levels in s          e = economy.geography.emeraldsPerMineLevel = 0.10 a day

Real colonies get no simulated mining: their miners mine real ore and the player decides what to do with it.

**Worked example.** A Jarldom town in windswept hills: 18 of 24 sampled chunks emerald (R = 0.75), a level 3 and a
level 1 mine: mined = 0.10 x 0.75 x 4 = 0.30 emeralds a day into the town purse (`mined`), from which section 11 taxes
it.

### 5.3 Conflict and cooperation

- **Mineral Wealth** (spec 02 goal `mineral_wealth`): an AI faction's goal weight is multiplied by
  `1 + 0.5 x R_near`, where R_near is the richness of unowned or foreign chunks within its expansion reach (spec 03
  section 2.5). Example: R_near = 0.4 gives x1.2.
- **Contested ground** (spec 03, 04): border pressure (Territory design 10, `BorderEffects`) adds
  `0.25 x emerald share of the shared border chunks`; a faction whose rival holds emerald country it lacks gets
  casus belli weight +2 for `conquest` (Government design 18).
- **Emerald-poor factions** (income below upkeep for 30 days): trade goal x1.25, raid and conquest goals x1.15, and the
  AI asks for tribute treaties more often (spec 04 Phase 3c `AiDiplomacy.tributeFits`).

## 6. The Mint (spec 2.4)

Spec: "The Mint converts mined ore into emerald coinage at a configurable rate. This gives ore-rich factions a second
path to emeralds. **Labeled departure:** Minecraft has no silver. Emeralds stand in for the silver coinage of the
historical model."

Who may mint: the governments whose model struck coin in its period (Historical Basis section 19, Mint table): Polis,
Mining Free Town, Merchant Republic, Monarchy, Shogunate, Ecclesiastical Principality, Military Order State, Sultanate.
Not Sapa Empire, Pharaonic Throne (no coinage before the Late Period), Jarldom (Norway's first coins c. 995 were rare,
Iceland struck none), Clan Chiefdom, Holy Lordship. The flag is `mint` in `exchange_modes/<gov>.json`; Mining Free
Town's institution `mint` (status `waits`, module 06) becomes a mechanic that doubles its mint cap.

Simulated towns (AI):

    minted_s = min(r x O_s, cap)      O_s = max(0, ore stock - 7 days of ore use)
    r = economy.mint.emeraldsPerOreUnit = 0.25      cap = economy.mint.capPerDay = 2 (x2 with the `mint` institution)

One ore unit (16 ore items) is used up per 0.25 emerald minted; only the faction's capital mints (spec 08 owns the Mint
building; until then the capital stands in, labeled). Minted emeralds go to the faction treasury (`minted`).

**Worked example.** A Mining Free Town capital holds 30 ore units and uses 1.0 a day (7-day buffer 7): O = 23,
r x O = 5.75, cap = 2 x 2 = 4: it mints 4 emeralds and uses 16 ore units.

Player factions: the Mint stand-in is a Town Hall worker module of the capital (precedent: the council seats,
Government design section 4), available only to the governments above. The minter takes raw ore items the player puts
in the module's slot (`c:raw_materials` tag, `UNVERIFIED` name; fallback: raw iron, raw gold, raw copper) and returns
emeralds at `r / 16` per item, at most `cap` a day. It is a choice with a cost (ore) and a benefit (emeralds) (Rule 9).

## 7. Exchange modes (spec section 3)

### 7.1 The table

From Historical Basis section 19 (`basis-economy`), which documents each row. "Coin share" is the share of a settlement's
economy that runs in coin by tier (hamlet / village / town / city); it is game balance shaped by the sources' town vs
countryside split.

| Government | Mode | Coin share | Mint | Wages in | Tax form | Storehouse | Price rules | Citizens trade abroad |
|---|---|---|---|---|---|---|---|---|
| sapa_empire | redistribution | 0 | no | none | labour | yes | no | no (game rule: state to state) |
| pharaonic_throne | rations (+ local barter) | 0 | no | rations | kind + labour | yes | no | no |
| polis | coin | 1 | yes | coin | coin | no | yes | yes |
| mining_free_town | coin | 1 | yes | coin | ore royalty (kind) | no | no | yes |
| merchant_republic | coin | 1 | yes | coin | coin | yes | yes | yes |
| monarchy | mixed | 0.5 / 0.6 / 0.85 / 0.9 | yes | coin + kind | coin + kind | no | yes | yes |
| jarldom | barter (weighed silver) | 0 | no | none | kind + silver by weight | no | no | yes |
| clan_chiefdom | barter | 0 | no | none (20.3) | kind | no | no | yes |
| holy_lordship | barter (marketplaces, no coin) | 0 | no | none | kind + labour | no | no | yes |
| shogunate | mixed | 0.2 / 0.3 / 0.7 / 0.8 | yes | rice (kind) | kind (rice) | yes | yes | no (state trade only) |
| ecclesiastical_principality | mixed | 0.3 / 0.4 / 0.7 / 0.8 | yes | coin + kind | kind + coin | yes | yes | yes |
| military_order_state | mixed | 0.4 / 0.5 / 0.7 / 0.8 | yes | coin | coin + kind | yes | yes | yes |
| sultanate | mixed | 0.3 / 0.4 / 0.75 / 0.85 | yes | coin | kind (rural) + coin (urban) | no | yes | yes |

Corrections against the spec's section 3 table (all from section 19): Sultanate "coin market" becomes **mixed**
(rural taxes mostly in kind through the timar); Pharaonic "rations, barter `UNVERIFIED`" becomes rations with local
barter **confirmed** (5th-dynasty Saqqara market scenes); Holy Lordship "barter" becomes **marketplace exchange without
coin** (played as barter); Monarchy's estate labour dues were small by 1300, so its coin share is high; Clan Chiefdom's
cattle "unit of value" is from early law tracts outside the period and is **not** a game unit (the early Irish unit
`cumal` names a person and is never used, Rule 1). Where a column is "no" because nothing was found, section 19 says
"none found", not "documented absence", and the mechanic simply is not built (no claim either way).

### 7.2 Mode rules (spec 3.1)

| Mode | Citizens' income | How they get goods | Taxes | Happiness from |
|---|---|---|---|---|
| coin | wages in emeralds | buy at the Market at local prices | share of wages and sales, in emeralds | purchasing power (10.3) |
| barter | none; a share of their own output | swap surplus at the Market or with friends and family, valued by the shared table | in kind (goods to the storehouse/stock) | purchasing power in barter value |
| rations, redistribution | none | issued by the storehouse by need and rank | labour turns (redistribution) or kind (rations) | storehouse adequacy (12.2) |
| mixed | coin share c of wages in emeralds, (1 - c) in kind | coin and barter channels side by side | coin share c in emeralds, (1 - c) in kind | purchasing power over both channels |

Rations with local barter (Pharaonic): the state issue covers needs; any surplus a household has above its issue can
be bartered locally (never abroad).

### 7.3 Who may trade with whom

- A town's **state** (the faction) may trade with any faction allowed today (any standing but Hostile, no embargo).
- A town's **citizens** (Market stalls, section 9) may sell to and buy from foreigners only if `foreignCitizenTrade` is
  true for their government. Sapa Empire and Shogunate: false. Players at a foreign Market stall of such a town are
  refused with a line that names the reason (state trade only).
- **Players selling to AI markets** (spec open decision, default "yes at Friendly standing or better, at the AI
  market's prices"): kept for the Market hut's stalls. The state-to-state spot trade at the Town Hall that exists today
  keeps its current rule (any standing but Hostile). This split is our reading (D-E3).

### 7.4 Reform changes the mode (spec "Reform")

A government reform (spec 01, `Reforms`) to a government with another mode starts a **mode transition** of 30 days
(`economy.reformTransitionDays`). During it, the effective coin share moves linearly from the old to the new value,
storehouses keep issuing at half rate if the new mode has none, and the faction's Stability target is -5
(`economy.reformStability`), on top of the reform's own -10. **Worked example:** Monarchy (village coin share 0.6)
reforms to Polis (1.0): on day 12 of 30 the village's share is 0.6 + (1.0 - 0.6) x 12/30 = 0.76.

## 8. Values and barter (spec 1 "shared valuation table", 3.1, deliverable 2 "Barter valuation")

### 8.1 Reference values

`valuations/` maps an item (or an item tag) to its emerald-equivalent value per item. Defaults come from the 30
`trade_goods` `basePrice` values (ground truth 9), so the Town Hall trade tab and the economy agree. A resource unit
(16 items) has the reference value

    v_k = 16 x median value of the trade goods of resource k

and projects, reparations and the soak value goods with the same table. This retires the second valuation scheme in
`Projects` (ground truth 9, surprise 8) in Phase 2a.

### 8.2 Barter valuation

The value of a bundle B is

    V(B) = sum over items i in B of q_i x v_i

A barter of bundle X (from side 1) for bundle Y (from side 2) is fair when

    |V(X) - V(Y)| <= f x max(V(X), V(Y))

with friction `f` = 0.10 for goods (`price_rules/default.json` `barterFriction`) and 0.02 when one bundle is emeralds
weighed as goods (Jarldom: "weighed silver", labeled departure). The test is symmetric by construction: swapping
X and Y, or the two sides, gives the same answer (spec GameTest "Barter valuation is symmetric"). The exchange rate
between two items is `r_ij = v_i / v_j`, so `r_ij x r_ji = 1`.

**Worked example** (values illustrative, from the table in Phase 2a): 20 cod (0.06 each) = 1.20 offered for 1 iron
ingot (1.00): |1.20 - 1.00| = 0.20 > 0.10 x 1.20 = 0.12, not fair; 18 cod = 1.08: 0.08 <= 0.108, fair. Jarldom: 17 cod
(1.02) for 1 emerald: 0.02 <= 0.02 x 1.02 = 0.0204, fair; 18 cod (1.08) for 1 emerald is not (0.08 > 0.0216).

## 9. Prices (spec 4 "Price formula")

### 9.1 The formula

For resource k in settlement s, each dawn:

    p_k = v_k x clamp((D_k / S_k) ^ epsilon, floor, ceiling)
    D_k = daily need (consumption + building upkeep + open orders)
    S_k = max(0.1, daily output_k + stock_k / coverDays)

with `epsilon` = 0.6 (the `trade_goods` elasticity), `floor` 0.5 and `ceiling` 2.0 (today's `Prices` clamp),
`coverDays` 7 (`EconomyRules.BUFFER_DAYS`), all in `price_rules/default.json`. Governments with documented price rules
(Polis, Merchant Republic, Monarchy, Shogunate, Ecclesiastical Principality, Military Order State, Sultanate: section 19)
use `ceiling` 1.25 for food (`price_rules/controlled.json`): a simplification of official price lists such as the
Ottoman narh and the English assize of bread and ale, labeled.

**Worked example.** A town of 30 needs 30 food a day, produces 24 and holds 56: S = 24 + 56/7 = 32, D/S = 0.9375,
0.9375^0.6 = 0.962, p = 0.8 x 0.962 = 0.77. A famine week (output 10, stock 7): S = 11, D/S = 2.73,
2.73^0.6 = 1.83, p = 1.46; in a Sultanate town the narh ceiling caps it at 0.8 x 1.25 = 1.00.

### 9.2 Price history and spikes

Each settlement keeps 30 days of prices (`historyDays`). A **price spike** is `p_k(today) >= spikeRatio x mean of the
last 7 days` with `spikeRatio` 1.5; `PriceSpikeEvent(settlement, resource, old mean, new price)` is posted once per
spike (again only after the price fell back below the mean). In the example above, 1.46 against a 7-day mean of 0.79
is a spike (ratio 1.85).

### 9.3 Today's spot prices

`trade/Prices` (relation multipliers, spread 0.8, surplus share) stays for state-to-state trade. Its market factor
becomes `p_k / v_k` from 9.1 instead of its own need/surplus formula, so one price drives both (Phase 2b).

## 10. Citizen trade and sharing (spec section 4)

### 10.1 Simulated towns (aggregate, spec "Unloaded settlements are simulated in aggregate")

Each dawn `EconomyDay` runs per simulated town, after `WorldSim`'s production and consumption:

1. Prices (9.1).
2. Income: coin share c of the day's output value goes to the purse as sales income and wages (coin modes); the rest
   stays as goods (barter, kind).
3. Taxes and wages (11), mining (5.2), minting (6), storehouse issue (12).
4. Purchasing power or adequacy (10.3, 12.2) sets the town's economy morale term, which `WorldSim` adds to morale like
   the policy terms.

### 10.2 Real colonies (the Market hut, spec "Citizen-level trade")

Real colonies (player colonies, and AI towns while materialized) trade through the Market hut (section 13) in coin,
barter and mixed modes:

- **Batches during leisure.** MineColonies has no leisure event (ground truth 7). `EconomyService` polls each loaded
  colony with a Market every `economy.citizenTrade.batchSeconds` (60) during the day (`isDay`) and resolves one batch:
  up to 8 citizens a tick, 2 ms budget, rest carried to the next tick.
- **What citizens buy.** Needs per citizen per day, in valuation units: food variety (only as an extra: MineColonies'
  own food diversity already counts, ground truth 6), clothing (leather and wool items), tools, luxury (items tagged
  `colonynations:luxury`). They buy only what the Market's stalls hold; a sold item leaves the stall (the citizen uses
  it up). The stalls are the hut's own racks; the player (or the Merchant's request list) stocks them, so a player
  never loses warehouse items they did not put out.
- **Money.** Citizens' emeralds are kept in Colony Nations' save (`citizenPurses`, one balance per citizen), not in
  MineColonies inventories, because a working citizen's inventory is dumped into the hut (ground truth 1).
  Wages come from the colony's payroll: for a player colony, emeralds the player deposits in the Market window
  (`player_in` into `CITIZENS`); for an AI colony, its faction treasury.
- **Barter.** In barter modes a citizen's spending power is the value of a share of the colony's output
  (`barterShare` 0.10 of the day's estimated output value, split by worker) and the stall swap uses 8.2.

### 10.3 Purchasing power and happiness (spec "Purchasing power and happiness")

For a citizen (real colony) or a town's average household (simulated):

    PP = I / C       I = income per day (wages + sales + shares received - taxes)
                     C = sum_k n_k x p_k   (the needs basket at local prices)
    h  = clamp(beta x ln(PP), -1, +1)      beta = 1.5

Real colonies: a happiness modifier with factor `1 + 0.5 x h` (0.5 to 1.5), weight 2, id `colonynations_economy`,
re-applied every minute like today's diplomacy modifier (MineColonies drops unknown ids on load, ground truth 6).
Simulated towns: morale term `10 x h`.

**Worked example.** Income 0.30 a day; basket 1.0 food at 0.12, 0.2 goods at 0.5, 0.05 luxury at 1.6: C = 0.12 + 0.10
+ 0.08 = 0.30, PP = 1.0, h = 0 (neutral). Prices rise 30%: C = 0.39, PP = 0.769, ln PP = -0.262, h = -0.394, factor
0.80 (priced out: less happy); simulated morale -3.9.

### 10.4 Sharing (spec "Sharing")

After a batch, a citizen with PP below 1 receives from each family member (MineColonies `ICitizenData#isRelatedTo`) and
each Close Friend or Confidant (Colony Relations `Tier.CLOSE_FRIEND`, `CONFIDANT`, through IMC, ground truth 9 E)
whose PP is above 1.2:

    gift = s x min(giver's surplus, receiver's shortfall)     s = 0.5, x1.5 if the giver is Warm, x1.25 if Gentle

surplus = (PP_giver - 1.2) x C_giver, shortfall = (1 - PP_receiver) x C_receiver. Gifts move between citizen purses
(no new money). Colony Relations has no Generous trait (ground truth 9 E); Warm and Gentle stand in for it (D-E6).
Without Colony Relations installed only family shares.

**Worked example.** Receiver PP 0.8, C 0.30: shortfall 0.06. Warm giver PP 1.6, C 0.30: surplus 0.12;
gift = 0.5 x 1.5 x min(0.12, 0.06) = 0.045; receiver income 0.24 + 0.045 = 0.285, PP 0.95.

## 11. Taxes and wages (spec 4 "Taxes", 2.2)

### 11.1 Taxes

Per settlement s of faction f, each dawn, with policy multiplier `pi` (no tax policy 1.0, `light_taxes` 0.5,
`heavy_taxes` 1.5) and rates from `tax_rules/<gov>.json`:

    T_coin = tau_c x pi x c_s x Y_s                       (emeralds, purse -> treasury)
    T_kind,k = tau_k x pi x (1 - c_s) x output_k          (goods, town stock -> faction storehouse)
    T_labour = lambda x pi x workers_s                    (redistribution: labour days for state projects)

`Y_s` = the day's output value (sum of output_k x p_k). Defaults: tau_c 0.10, tau_k 0.10, lambda 0.2 (game balance).
Jizya (Sultanate) and the metics' tax (Polis) stop being faucets: they become extra lines of `T_coin` paid by the town's
purse (`tax`), with their existing formulas.

Higher taxes lower happiness:

    tau_eff = (T_coin + sum_k T_kind,k x p_k) / Y_s      morale term = -40 x tau_eff     (real colonies: h -= 2 x tau_eff)

**Worked example.** A Polis town, Y = 40, c = 1, tau_c 0.10, heavy taxes: T_coin = 0.10 x 1.5 x 1 x 40 = 6.0 a day,
tau_eff 0.15, morale -6.0. A Monarchy village (c = 0.6), Y = 30, no tax policy, food output 20: T_coin = 0.10 x 0.6 x 30
= 1.8 emeralds; T_kind,food = 0.10 x 0.4 x 20 = 0.8 food units.

Player colonies: taxes move citizen purses to the player's treasury as a delivery (2.5), only while a Market exists and
only for the player's own colonies. If War 'N Taxes is installed, player colonies are not taxed by this module (D-E7).

### 11.2 Wages (`mine_wages`, coin modes)

    W_s = w x workers_s x c_s       w = economy.wages.perWorker = 0.05 a day (coin modes)

paid treasury -> purse (`wages`), so money circulates back to households. Unpaid wages are arrears (2.7); with
`mine_wages` (Mining Free Town) unpaid wages also cost Stability 2 a day (Historical Basis Mining Free Town S5:
wages "must be paid on time"). **Worked example:** a Mining Free Town town with 24 workers pays 0.05 x 24 x 1 = 1.2 a
day.

## 12. Redistribution and rations (spec 3.1, 4, 5)

### 12.1 The storehouse

Redistribution (Sapa) and rations (Pharaonic) towns put the kind and labour taxes into the faction storehouse:
simulated towns' stocks are pooled at the capital (the existing capital stock), real colonies use their MineColonies
Warehouse as the storehouse (qollqa, granary; labeled reading). Every `issueDays` (1) the storehouse issues

    I_k = min(S_k, n_k x N_eff x issueDays)      N_eff = sum over ranks r of N_r x rho_r

by need and rank: commoners rho 1.0, specialists (any worker with a building of level 3+) 1.25, officials (council
seats, guards) 1.5. The institutions `no_internal_market` (Sapa) and `ration_economy` (Pharaonic) become mechanics:
no Market hut stalls run in Sapa colonies (the GameTest "The Sapa Empire never runs an internal market"), and Pharaonic
wages are the ration issue.

### 12.2 Adequacy

    A = sum_k w_k x min(1, I_k / (n_k x N_eff)) / sum_k w_k       (w: food 3, goods 1, luxury 0.5)
    h = clamp((A - A0) / (1 - A0), -1, +1)                          A0 = 0.8

h feeds happiness and morale exactly like 10.3.

**Worked example.** 20 commoners, 6 specialists, 2 officials: N_eff = 20 + 7.5 + 3 = 30.5. Food need 30.5, stock 25:
0.820; goods need 6.1, stock 8: 1.0; luxury need 1.525, stock 0.5: 0.328. A = (3 x 0.820 + 1 x 1.0 + 0.5 x 0.328) / 4.5
= 0.805; h = (0.805 - 0.8) / 0.2 = 0.026: just adequate.

## 13. The Market hut and the Merchant (spec 4 "Market building", deliverable 5)

- A new hut `colonynations:market` with job `colonynations:merchant`, registered through the public building and job
  registries (no Mixin), as Colony Freight registered its Depot (ground truth 8). Neither id exists in MineColonies.
- Built in coin, barter and mixed modes; refused (with a reason) in redistribution and rations modes (12.1).
- Levels 1 to 3: stall count 2 / 4 / 6, citizens served per batch 8 / 16 / 24.
- The Merchant sets prices (9.1), keeps the stalls stocked from a request list (MineColonies `createRequest(Stack)`,
  ground truth 3) and records transactions (last 50 in the Market window).
- **Blueprints in at least three styles** (deliverable 5): MineColonies upgrades reuse the style pack recorded at
  placement, so each style needs its own set (ground truth 8). The jar ships a style pack with original Market
  blueprints for three styles; whether Structurize loads blueprints from an addon jar is `UNVERIFIED` (Colony Freight's
  are untested). **Fallback:** the Market runs as a worker module on the Town Hall (the council-seat precedent) with the
  same stalls in the module's inventory; decided in Phase 2b from an in-game check.
- `minecolonies:mint` is a crop id, so the player Mint is named "Coin Mint" in game (`colonynations:coin_mint` module).

## 14. Windows (spec section 5)

- **Treasury window** (capital; Government bookmark page until spec 08's building): balance (player: counted, with the
  day), income and expense by category (2.3) for today and 30 days, a 30-day balance chart, the tax policy (spec 01's
  `light_taxes` / `heavy_taxes`, with the 11.1 effect line), Mint output, dues owed and owing with Pay buttons.
- **Market window** (the hut): stalls, prices and 7-day trend per resource, recent trades, the exchange mode and the
  payroll deposit.
- **Faction panel Economy tab** (spec 02 panel): the panel's five tab buttons are all used (ground truth 9), so a sixth
  button `tab5` is added to `factions.xml` and `WindowFactions.TAB_BUTTONS`. Rows: treasury (exact for the own faction
  and Alliance partners, else a band from spec 04's perception estimate), income per day, trade with you (30 days),
  exchange mode. It replaces the "Treasury: not measured yet" line on the Statistics tab.
- **Storehouse page** (redistribution and rations; Town Hall page): stock, the issue schedule, adequacy per resource.

## 15. Data, save, networking

- **Datapack** (`data/<ns>/colonynations/`, generated by `tools/textgen/economy.py`, checked by `tools/validate_data.py`
  `economy_checks`): `exchange_modes/<gov>.json` (mode, coinShare by tier, mint, wages, taxForm, storehouse,
  priceControl, citizenTrade, foreignCitizenTrade, barterFriction, `basis` = `basis-economy` row or `UNVERIFIED`,
  `note`), `valuations/default.json`, `price_rules/default.json` and `controlled.json`, `tax_rules/<gov>.json`. The
  validator checks: all 13 governments present; every non-default claim cites `basis-economy`; no person word;
  `mint: true` only for the eight governments of section 6.
- **Save:** one additive record `WorldState.economy` (`EconomyRecord`, version 1): 30-day category table per faction,
  capped transfer logs, arrears, dues, citizen purses, price histories, storehouse issue state, mode transitions,
  counted player treasuries. No schema change: `WorldState` stays at schema 2 (older builds ignore the field).
  `GovState.ransomDue` and `tributeDue` are read once into `dues` and then kept at 0 (not removed, so a downgrade
  still loads).
- **Removing the addon** leaves every physical emerald where it is (warehouse racks, inventories): no item is ever held
  only by this module's save. Abstract balances vanish with the save field, as they do today.
- **No duplication:** every hand-over (2.6) debits before it creates items, in one server step; logout mid-trade
  cancels the batch before any change; a chunk unload never moves money (2.6.1). GameTests in 18.1.
- **Network:** server-built rows only (as the Faction panel does today). Foreign treasuries are sent as bands, never
  exact values, except to Alliance partners (`power.alliesSeeExact`).

## 16. Public API and events

On `INationsApi`:

- Query: `treasury(factionId)` (balance, arrears, 30-day income/expense by category), `price(settlementId, resource)`,
  `priceLevel(settlementId)`, `exchangeMode(factionId)`, `tradeVolume(factionA, factionB, days)`, `moneySupply()`.
- Register: `registerValuation(item, value)`, `registerExchangeMode(government, def)`, `registerPriceModifier(id,
  (settlement, resource, price) -> price)`.
- Transfer: `transfer(from, to, amount, category, note)` returns `OK`, `INSUFFICIENT` or `INVALID` and logs every move.
  Only server thread; player accounts cannot be debited through it (a player pays by action, 2.5).
- Events (`api/event`, NeoForge bus, server thread): `TreasuryChangedEvent` (faction, old, new, net by category),
  `BankruptcyEvent` (faction, shortfall, arrears), `PriceSpikeEvent` (settlement, resource, mean, price),
  `TradeCompletedEvent` (seller side, buyer side, goods, value, emeralds, barter flag).

## 17. Config (section `economy`, Rule 8)

`enabled` (master switch; off = today's behaviour, the facade without logging), `money.attrition` 0.002,
`money.legacyPurseIncome`, `geography.emeraldsPerMineLevel` 0.10, `geography.extraBiomes`, `mint.enabled`,
`mint.emeraldsPerOreUnit` 0.25, `mint.capPerDay` 2, `wages.perWorker` 0.05, `taxes.enabled`, `citizenTrade.enabled`,
`citizenTrade.batchSeconds` 60, `market.enabled`, `storehouses.enabled`, `reformTransitionDays` 30,
`reformStability` 5, `tradePost.coinsPerEmerald` 1.0, `players.sellToAiMarketsMinStanding` FRIENDLY,
`bankruptcy.writeOffDays` 60. Data-driven values (rates, friction, ceilings) live in the datapack.

## 18. Tests (spec deliverables 6 and 7)

### 18.1 GameTests

1. **No emerald duplication across transfers, logout and chunk unload** (Phase 1b): a player buys and sells at an AI
   town, pays a due, logs out mid-batch (the QuietPlayer is removed), and the test colony's chunks are unloaded and
   reloaded; items in the world + counted treasuries + ledger balances - created + destroyed is constant at each step.
2. **The Sapa Empire never runs an internal market** (Phase 2a): a Sapa colony refuses a Market hut and its citizens
   record no trade over 3 days; a Polis colony next to it does.
3. **Barter valuation is symmetric** (Phase 2a): every pair of 20 sampled bundles gives the same fairness both ways
   and `r_ij x r_ji = 1` within 1e-9 (also a unit test).
4. **Bankruptcy triggers its events** (Phase 1a): an AI faction with funds 3 and upkeep 4.4 posts `BankruptcyEvent`
   once, not again the next day, and again only after 10 solvent days.

### 18.2 Soak (Phase 5)

`FactionSoakTest` gains `economy`: 200 days, 10 AI factions, 3 seeds, territory and power on. Reported per day: M and
its parts, P, each faction's treasury and income by government, sources and sinks by category, tick cost of
`EconomyDay`. Asserted: conservation every day; over days 101 to 200 the supply's growth rate is at most the sinks'
growth rate; P stays within 0.5 to 2.0; no NaN; worst `EconomyDay` under 20 ms on the soak machine.

### 18.3 Performance (Rule 5)

`EconomyDay` runs inside the existing time-sliced town simulation (`NationsService.simulateSlice`), one town per slice,
so the dawn tick does no extra pass. Citizen batches: 2 ms a tick, at most 8 citizens. Warehouse counts: only loaded
chunks, at most one colony a tick. Measured with the NeoForge profiler in the GameTest and reported in each phase.

## 19. Compatibility (spec deliverable 8)

- **Vanilla villager trading:** untouched. Emeralds a player earns from villagers are outside M until the player pays
  them to an AI side (`player_in`); that is a source the soak counts as a parameter.
- **Trade Post for MineColonies:** not in the pack. Its coins never replace emeralds (the currency is always the
  emerald, 20.2). Accepting them at a fixed rate (3.2) is not built (20.2, D-E2).
- **War 'N Taxes:** not in the pack. If present (mod id `minecolonytax`, `UNVERIFIED` for the current version), this
  module does not tax player colonies and shows "taxes by War 'N Taxes" in the Treasury window (D-E7).
- **Colony Freight:** emeralds are items, so its couriers move them like any other; Colony Nations' direct rack reads
  are counts, and its payments extract through `WarehouseStore` as today (they may show as Colony Freight stock
  discrepancies, `UNVERIFIED`, risk R-E9).
- **Colony Relations:** sharing reads tiers and traits through a new IMC function (10.4).

## 20. As built

### 20.1 Phase 1a (0.41.0-economy1a)

Code: `economy/treasury/` (`Account`, `Category`, `MoneyLedger`, `MoneyEntry`, `FactionBook`, `Bankruptcy`,
`MoneySupply`), `economy/EconomyRecord` (`WorldState.economy`, version 1, schema stays 2), `economy/EconomyDay`,
`economy/EconomySettings`, `economy/EconomyQueries`, `core/EconomyService`, `command/EconomyCommands`,
`api/event/TreasuryChangedEvent`, `api/event/BankruptcyEvent`, config section `economy`, text in `tools/textgen/economy.py`.

Where it differs from sections 2 to 3 above, and why:

- **The ledger class is `MoneyLedger`**, not `Ledger`: `diplomacy/Ledger` and `LedgerEntry` (the news log) already
  exist.
- **Accounts are `FACTION`, `TOWN` and `WORLD` only.** `CITIZENS` comes with Phase 3 and `DUE` with Phase 1b; until then
  ransom and tribute owed to a player stay in `GovState.ransomDue` / `tributeDue` and the payer's side is logged as a
  sink.
- **Categories.** Money to or from a player is logged under the flow's own category (`trade`, `event`, `gift`,
  `quest`, `ransom`, `tribute`) with the world on the other side, not as `player_in` / `player_out`. The enum also has
  `mined`, `minted`, `town_income`, `tax`, `wages`, `reparations`, `upkeep`, `companies`, `janissaries`, `arrears`,
  `written_off`, `plunder`, `admin`, `other` and the rest of 2.3.
- **The purse refill stays lazy** (`Market.purse`), because the purse is read in many places. Each refill adds to
  `Settlement.purseAccrued`; the dawn step refills every AI town for the day and books what was refilled since the last
  dawn as `town_income`. The conservation identity counts the refill not yet booked:
  `total = baseline + created - destroyed + pending`. `Treasury.funds` therefore still refills a purse as it reads it.
- **Partial payments.** `Treasury.pay` / `spend` / `upkeep` pay what they can, treasury first and then the capital's
  purse, each part as one logged transfer; `MoneyLedger.transfer` itself never moves part of an amount.
- **Bankruptcy** works as 2.7. The flag lives in `GovState.bankrupt` (Stability target -`economy.bankruptStability` in
  `GovStats.target`); a Sultanate's `janissaryArrears` count toward what it owes, its pay marks upkeep as due. Writing
  off moves no money (arrears are not a balance); the total is kept in `EconomyRecord.writtenOff`.
- **Income for Balance of Power** (2.8) is read from the books over 30 days, or over the days since the ledger started
  when that is fewer; on the ledger's first day the old D-P9 change in funds is used. `economy.ledgerIncome` off keeps
  D-P9.
- **The fixes of 3.3**, done: player gifts reach the recipient's treasury (`gift`); emerald tribute quests reach the
  town's purse and supply rewards are paid from it (`quest`, any shortfall logged as `town_income` passing straight
  through); an event's "give" is no longer cut at the purse cap; an event's "receive" is paid from the purse, then the
  faction's treasury, any rest logged as passing through; the peace term `tribute` (and an ultimatum's) moves 20% of the
  loser's funds, treasury first, as `reparations`; an intercepted caravan's emeralds reach an AI interceptor's treasury
  (`plunder`) and its goods its capital's stores. Not yet: goods-tribute quests still credit nobody, a player
  interceptor still gets nothing, ransom to a player without a government is still lost (all three need Phase 1b's
  deliveries and dues).
- **Other flows logged:** player trade (`Market.sold` / `paid` overloads that take the world state), armament upkeep
  (`upkeep`, with arrears), bandwagon and treaty tribute (`tribute`, a move between factions), ransom (`ransom`),
  compensation (`compensation`), hired companies (`companies`, with arrears), metics' tax and jizya (`tax`, still from
  the world until Phase 4a), Janissary pay and donative (`janissaries`), outposts (`other` until the Outposts thread
  passes `outpost`), the admin purse command (`admin`), a removed player colony's purse (`written_off`).
- **Events.** `TreasuryChangedEvent(factionId, change, funds)` once per faction per tick with the net change;
  `BankruptcyEvent(factionId, shortfall, arrears)`. The per-category breakdown of 16 is in the API's `treasury`.
- **API:** `treasury(factionId)`, `moneySupply()`, `transfer(from, to, amount, category, note)` with account keys
  `f:<faction>`, `t:<settlement>`, `w`; a player's faction or colony is never debited through it.
- **Log:** one overall log capped at `economy.logSize` (2,000); the per-faction log of 2.2 comes with the Treasury window
  in Phase 1b.

Tests: `LedgerTest` (the worked examples of 2.2, 2.7 and 2.8, purse refills and trades keep the identity for 40 days,
write-off after 60 days, the save round trip and an old save), the conservation identity asserted every day of all five
`FactionSoakTest` runs (100 and 200 days, wars, captives, Balance of Power), and the GameTest
`bankruptcytriggersitsevents` (batch `colonynations_economy`). Existing tests that pinned the old peace `tribute` (a fifth
of the treasury only) now expect a fifth of the funds.

### 20.2 Phase 1b (0.73.0-economy1b)

Code: `economy/treasury/Due`, `Dues`, `EconomyRecord` (dues, payouts, counts), `core/TreasuryStorage`,
`core/WarehouseTreasury`, `core/EconomyPages` (the Government bookmark's Treasury page), additions to
`core/EconomyService`, `government/Treasury` and `economy/treasury/MoneyLedger`.

- **A player's faction keeps no abstract emeralds.** Any transfer to a player faction's account leaves the abstract
  world (logged under its category, with the world as receiver; the player's own books show it as income) and waits in
  `EconomyRecord.payouts`. Each dawn the whole emeralds leave as one PAY caravan to the capital colony, the same
  delivery as ransom and contract payments. The old hidden treasury (peace tribute, admin) is paid out the same way at
  the first dawn. This replaces `GovState.ransomDue` and `tributeDue` for new payments (old values still deliver).
- **What a player's faction owes is a due.** `Treasury.pay` from a player faction to another account and
  `Treasury.upkeep` of a player faction pay nothing now: the amount is added to a `Due` (one per creditor and
  category). The player pays it from the Treasury page: whole emeralds, from the inventory first and then from the
  treasury storage, which may load its chunks because it is a player action. The creditor is credited from the world
  (the items are used up). A player's upkeep never becomes arrears or bankruptcy. `Treasury.spend` (to the world) from
  a player faction still pays only from its abstract treasury, so callers that spend for AI factions are unchanged.
  Unpaid dues have no further effect yet (open: R-E16 below).
- **Counting.** `EconomyService` counts each player faction's emeralds every 100 ticks through a `TreasuryStorage`
  (default `WarehouseTreasury`: the capital colony's Warehouse hut and racks). A count first checks every position is
  in a loaded chunk (`Level#isLoaded`) and otherwise keeps the last count, so it never loads a chunk.
  `EconomyService.setTreasuryStorage` lets spec 08's Treasury hut take over.
- **`Treasury.wealth(state, n, day)`** is what share-of-funds demands use: `funds` for an AI faction; for a player's
  faction the last count plus any abstract leftover. The peace term `tribute` and a treaty's tribute use it, so a
  player's faction now owes a fifth of the emeralds it really keeps. `Treasury.funds` is unchanged (what can be paid now,
  0 for a player's faction), so Balance of Power's funds input and other modules' affordability checks do not change.
- **Currency.** With `economy.enabled` the currency is always `minecraft:emerald`; `trade.useTradePostCoins` and
  `trade.currencyItem` are ignored (logged once). Accepting Trade Post coins at a fixed rate (D-E2) is **not built**:
  Trade Post is not in the pack and its coin's behaviour is unverified, so it waits until it is needed.
- **Fixed from 1a's list:** ransom to a player's faction without a government and tribute to a player lord are now
  delivered. Still open: goods-tribute quests credit nobody, a player interceptor gets nothing from a caravan (both
  need goods deliveries, Phase 2a).
- **Faction panel Economy tab: not built in 1b.** The panel's five tab buttons are fixed in `factions.xml`; a sixth needs
  a client layout change best made together with what the tab shows for other factions (exchange mode, prices), so it
  moves to Phase 2a. The Treasury page covers the player's own faction.

Tests: `PlayerTreasuryTest` (deliveries, dues, partial payment, the old treasury paid out once, the save); updated
`CaptivesTest`, `SubordinationTest` and `PlayerWarsTest` for the new player payments; GameTest stage 8 of
`TradeGameTests` (a real player colony: the count equals the warehouse racks, a count at an unloaded position returns
-1 and loads nothing, a lost war's tribute becomes a due and nothing leaves the warehouse over 3 days, the Pay button
takes exactly the due's emeralds and credits the winner, 7 emeralds paid to the faction arrive exactly once). Not
covered by a test: logging out (no real client on the test server).

### 20.3 Phase 2a (0.78.0-economy2a)

Phase 2a was planned in two parts (D-E16) and ships as one PR: part 1 is the data, the pure rules and the reform
transition; part 2 puts barter into the Town Hall market and adds the Faction panel's Economy tab, the plunder and goods
tribute deliveries, and the GameTest "Barter valuation is symmetric". `no_internal_market` moves to Phase 2b (the Market
hut it stops) and `ration_economy` to Phase 4b (the storehouses it issues from), D-E17.

Code: `data/ExchangeModeDef`, `ValuationDef`, `PriceRulesDef`; `economy/mode/ExchangeModes`; `economy/barter/Valuation`,
`Barter`; `EconomyRecord.modes`; `GovState.modeTransition`; additions to `GovStats.target` (stability), `Projects`
(reference price), `NationsDataLoader` (sets the valuation table) and `core/EconomyService` (the dawn step).

- **`exchange_modes/`** (13 files, one per government, generated by `tools/textgen/economy.py`) holds the table in 7.1.
  Every field but `coinShare` names its sources in `basis`: `basis-economy` plus section 19's ids for that government's
  rows (X sources, or the government's own S sources), or `UNVERIFIED` where section 19 found none.
  `tools/validate_data.py` (`economy_checks`) refuses an id that is not in section 19's source list or that the
  government's rows do not cite, a coin mode with a coin share below 1, a barter, rations or redistribution mode with
  any coin share, mixed shares that do not rise by tier inside (0, 1), and a mint without coin. A datapack government
  with no file runs the coin mode (`ExchangeModes.DEFAULT`, a game default, no claim).
  One correction to the table in 7.1: Clan Chiefdom's wages are **none** (section 19: "None. Labeled simplification:
  soldiers exacted their provisions and wages (often in kind)", X58), not "kind".
- **`valuations/default.json`**: the emerald (1) and the 30 trade goods at their base prices, plus the reference item of
  each resource. `Valuation` merges the files in id order; an item without an entry falls back to its trade good.
  **D-E15:** a resource unit is worth 16 of its *reference item* (wheat, oak log, cobblestone, coal, white wool,
  pumpkin pie: the goods joint projects always used), not 16 x the median of its goods as 8.1 first said. The medians
  would have raised ore 5.4 times, stone 2.75 times and food 2 times, so every joint project would suddenly cost far
  more items. `Projects.referencePrice` now reads the table, so a datapack that changes it changes projects too; with
  the shipped data the numbers are exactly the old ones (`BarterTest`, `ProjectsTest`).
- **`price_rules/`** (`default`, `controlled`): the barter frictions (0.10, weighed 0.02) and the price formula's
  numbers for Phase 2b (game balance, 9.1).
- **Barter** (`Barter.judge`): the test in 8.2 on two bundles of item id -> count. The weighed friction applies only
  when one bundle is only emeralds and a side weighs them (Jarldom). With the shipped values (cod 0.10, iron ingot
  1.00): 12 cod for an iron ingot is not fair (gap 0.20 > 0.12), 11 and 9 are, 8 is not; `fairCount` finds 9 as the
  fewest. Weighed: 10 cod for 1 emerald is fair, 11 is not (0.10 > 0.022). `Barter.allowed` is true only when both
  modes barter (barter or mixed).
- **Reform transition** (7.4): `ExchangeModes.dawn` runs each dawn after `EconomyDay.dawn`. When a faction's government
  differs from the one seen at the last dawn and any tier's coin share changes, a transition starts from the shares in
  force that day (a transition already running starts from where it got to) and lasts `economy.reformTransitionDays`
  (30). `ExchangeModes.coinShare` blends linearly: Monarchy to Polis, village, day 12 of 30: 0.6 + 0.4 x 12/30 = 0.76.
  While it runs `GovState.modeTransition` is set and the Stability target is lower by `economy.reformStability` (5),
  on top of the government module's own reform shock. With the economy off no transition starts. The half-rate
  storehouse issue during a transition waits for the storehouses (Phase 4b).
- **The coin share** is shown (Treasury page, Economy tab) and feeds Phase 3 (citizen income) and 4a (taxes and
  wages); no flow reads it yet.

Part 2:

- **Barter at the Town Hall market** (`economy/barter/BarterOffers`, `TradeService.barter`, `TradeViews.barterSection`).
  When the player's faction and the town's both barter (barter or mixed mode: Jarldom, Clan Chiefdom, Holy Lordship,
  Monarchy, Shogunate, Ecclesiastical Principality, Military Order State, Sultanate) the market page gets a Barter
  section: for each good the town spares (it keeps a week of its own use, as for a sale), the swap for the good the
  player keeps most of beyond what the swap takes, at the fewest fair count (8.2). A good is never swapped for a good of
  the same resource. The town needs room for what it receives. The player's goods leave the warehouse at once and go to
  the town by a SELL caravan; the town's leave its stock at once and arrive by a BUY caravan; no emeralds move. The same
  closures as a sale apply (embargo, Hostile). The trade still counts toward the relation's trade volume (by the value of
  what the player gets). A player's faction without a government runs the coin mode, so it never barters. AI-to-AI
  trade between factions stays abstract (no AI-to-AI goods trade exists yet to turn into barter).
- **Faction panel Economy tab** (D-E14, from 1b): a sixth tab (the tab buttons are now 25 wide at text scale 0.42).
  It shows the faction's exchange mode with the capital's coin share, a change of mode under way, the mode's table
  (mint, wages, taxes, storehouses, prices, trade abroad; a line section 19 could not confirm says "not confirmed in
  the sources"), the faction's emeralds (own faction: the last count; an AI faction: about, to the nearest 10, once the
  player has dealt with it, exactly once trusted; a foreign player faction: unknown), 30 days in and out (own faction or
  trusted), what the player's faction owes, and whether the two factions can barter. The Statistics tab's treasury line
  shows the same emeralds instead of "not measured yet".
- **Plunder for a player's faction** (3.3, intercepted caravans): emeralds become a payout (delivered at dawn), goods go
  to its capital colony by a PAY caravan with a message. AI interceptors keep 1a's rule.
- **Goods tribute** (3.3, tribute quests): a tribute quest asking for a trade good (only with the economy off or a legacy
  currency item) now adds the goods to the town's stock.

Tests: `BarterOffersTest` (the iron-for-cod swap: 144 cod for 16 iron ingots, never ore for ore, not more than the
player has; the town gives from stock and takes no emeralds); TradeGameTests stage 6b (a real colony: the market offers
barter, a swap takes exactly 144 cod from the warehouse and 1 ore unit from the town, no emeralds move, the iron arrives
by caravan, the valuation gives the same verdict from either side); FactionPanelGameTests already opens every tab of
`FOREIGN_TABS` and `OWN_TABS`, so the Economy tab is built in game. `ExchangeModesTest` (every government's mode and its cited fields, the 7.4 worked example, the save, the
Stability cost, no transition between equal shares, a reform during a transition, economy off), `BarterTest` (the
table agrees with trade goods and projects, the examples above, symmetry over 2000 random bundle pairs and
r_ij x r_ji = 1 for every pair, which modes barter).

### 20.4 Phase 2b part 1 (0.85.0-economy2b)

Phase 2b is built in two parts (D-E19): this part is the price engine of section 9; part 2 is the Market hut.

Code: `economy/market/PriceFormula`, `MarketDay`; `api/event/PriceSpikeEvent`; `Settlement.lastOutput`, `priceFactor`,
`priceRules`; `EconomyRecord.priceHistory`, `spiking`, `lastPriceDay`; additions to `sim/Economy` (records the day's
output), `trade/Prices` (reads the factor), `trade/Market.refresh` (re-prices), `NationsDataLoader` (loads the rules)
and `core/EconomyService` (the dawn step, the event).

- **The formula** (9.1): `p_k = v_k x clamp((D_k / S_k)^epsilon, floor, ceiling)` with `D_k = max(0.1, daily use)`
  (citizens eat food, goods and luxury; buildings wear wood and stone: the same use the economy tick takes) and
  `S_k = max(0.1, the day's output + stock / coverDays)`. `v_k` is the resource unit's value (D-E15). Two readings,
  D-E18: D's floor of 0.1, and open orders counted as nothing. A faction whose exchange mode has `priceRules` (Polis,
  Merchant Republic, Monarchy, Shogunate, Ecclesiastical Principality, Military Order State, Sultanate) prices by
  `price_rules/controlled` (food capped at 1.25); the rest by `default`. Worked example, as in 9.1 and `PricesTest`:
  30 people, food output 24, stock 56: S = 32, factor 0.962, price 0.77; a famine week (10, 7): 1.46, a controlled
  town 1.00.
- **Each dawn** (`MarketDay.dawn`, after the exchange-mode step) every town's factor per resource goes into
  `Settlement.priceFactor` and the price into a 30-day history in `EconomyRecord.priceHistory`. The dawn runs before
  the day's town simulation, so it prices from the day before (R-E20). Towns that are gone lose their history.
- **One price** (9.3): `trade/Prices.marketMultiplier` returns the dawn's factor when there is one, so the market page,
  sales, purchases and contracts all use it; relation, agreement and third-party multipliers and the 0.8 spread are
  unchanged. A trade during the day (`Market.refresh`, which every sale, purchase, gift and project delivery already
  calls) re-prices that resource at once, as the old need/surplus formula moved at once.
- **Spikes** (9.2): today's price at or above `spikeRatio` (1.5) x the mean of the previous 7 days posts
  `PriceSpikeEvent(settlement, resource, previous mean, price)` once; the pair is re-armed when the price falls below
  that mean. No spike before 7 days of history (R-E21).
- **Economy off**: the factors and the history are cleared and `Prices` keeps its pre-06 need/surplus formula.
- Capitals' Treasury hut `priceDrift` effect (in `GovState.capital`) is not read yet; part 2 decides where it applies.

Tests: `PricesTest` (the worked example and the famine week, the controlled ceiling, a good the town does not use,
a dawn's history and the once-only spike with its re-arm, 30-day trim, gone towns, the save, a trade re-pricing at once,
economy off). TradeGameTests checks, after a real dawn, that the town is priced and the market reads the price.

### 20.5 Phase 2b part 2 (0.85.0-economy2b)

Both parts of 2b ship in one PR. This part is the Market hut of section 13.

Code: `economy/market/MarketHut` (pure: levels, stalls, the closed rule, pack names, paths); `markethut/`
(`MarketBuildings`, `BlockHutMarket`, `BuildingMarket`, `MarketModules`, `JobMerchant`, `EntityAIMerchant`, registered
from `ColonyNations` like the clergy's temple); `core/MarketPages` (Government page "markets"); hut assets (blockstate,
models with MineColonies' tavern hut as parent, recipe, loot table, axe tag); `tools/blueprints/gen_markets.py`.

- **The hut** `colonynations:blockhutmarket`, building `colonynations:cn_market` (max level 3), job
  `colonynations:merchant`, worker module key `colonynations_merchant_work` (primary Intelligence, secondary
  Adaptability, one Merchant at every level). Recipe: planks round a gold scepter (`structurize:sceptergold`) and an
  emerald, as the temple's with an emerald for the book. Stalls 2 / 4 / 6 and citizens served 8 / 16 / 24 by level
  (`MarketHut`; served is read from Phase 3).
- **Blueprints**: three jar packs "Colony Nations Markets: Valeborn / Northfolk / Sunreach" (materials of the temple
  themes oak, spruce, sandstone), `economy/market/cn_market1..3.blueprint`, an open hall on posts with a back wall, low
  side walls, a gable roof and 2 x level racks along the back wall; hut at (1, 1, 1) facing north; each level contains
  the one below. Generated by `gen_markets.py` (writer imported from `gen_temples.py`); CI step "Check generated Market
  blueprints match the generator". Layout and materials are game choices (R-E22).
- **Closed rule** (D-E20): `MarketHut.closedReason` = economy off, `no_internal_market` (Sapa), or an exchange mode
  without an internal market (redistribution; rations without local barter), else open. Nothing trades at stalls
  before Phase 3, so in 2b the rule is shown, not enforced. The Sapa institution `no_internal_market` is now
  `mechanic` in the government data (it was `waits 06`, so `Institutions.has` ignored it and the first CI run of PR #101
  saw the Sapa Market closed by its mode instead; institution audit updated).
- **Markets page** (D-E21): Government bookmark row "Markets and prices (n towns)"; the page states open or the
  closed reason, then per town of the faction the best Market hut (`MarketPages.marketLevel`, from the colony's
  buildings; none for simulated towns) and each resource's price today against the previous 7 days' mean, a spike
  marked; "value" when there is less than a week of history.
- **The Merchant** (D-E22) tends the Market once a minute (work experience, a little food), as the clergy keep the
  temple.

Tests: `MarketGameTests#marketBlueprintsLoadWithTheHutAndStalls` (batch `colonynations_market`: 9 blueprints load, hut
and block entity data at the primary offset, 2 x level racks); TradeGameTests stage 6c (a hut from each pack placed as
the build tool places one registers as `BuildingMarket` with that pack, has one Merchant slot at level 1 and hires a
new citizen as `JobMerchant`; the Markets page sees it and builds its rows; a Sapa Empire's Markets are closed by
`no_internal_market` and a Monarchy's are open; huts and citizens removed after).

### 20.6 Phase 3a (0.85.0-economy2b)

Phase 3 is split (roadmap 3a, 3b): 3a is purchasing power for simulated towns, in the same PR as 2b; 3b is citizen
trade in real colonies.

Code: `economy/citizen/Purchasing` (pure: `h`, `happinessFactor`, `moraleTerm`, `price`, `basket`, `income`, `town`,
`gift`); `MarketDay.dawn` sets `Settlement.purchasing` (PP, 3 places) and `Settlement.economyMorale` (10 x h, 2
places) after pricing each town, and clears both with the economy off; `WorldSim` adds `economyMorale` to a simulated
town's morale while the economy is on. `price_rules/` (both rule sets) gain `purchasingBeta` 1.5, `moraleWeight` 10,
`shareRate` 0.5, `shareAbove` 1.2 (game balance, from 10.3 and 10.4; `PriceRulesDef.repair` clamps them).

- **The household** (D-E23): income = (sum over food, goods, luxury of output x price) / population, basket =
  1.0 x p_food + 0.2 x p_goods + 0.05 x p_luxury, PP = income / basket. A dearer good raises both sides for a town that
  makes it and only the basket for one that buys it.
- **Sharing** (10.4) is the pure `Purchasing.gift`; it is used by citizen trade in 3b (family and Colony Relations
  friends).
- `FactionSoakTest` now runs `ExchangeModes.dawn` and `MarketDay.dawn` after `EconomyDay.dawn`, as
  `EconomyService.onNewDay` does, so every faction soak prices towns and applies the morale term.

Tests: `PurchasingTest` (10.3 worked example: PP 1 -> h 0; prices +30% -> h -0.394, factor 0.80, morale -3.94; clamps;
10.4 worked example 0.045 and its edges; a town's household at dawn prices; the dawn sets and the economy off clears
the term); pure suite 759 of 759 (sandbox 2026-12-07).

### 20.7 Phase 3b (0.88.0-economy3b, citizen trade in real colonies)

Code: pure `economy/citizen/CitizenTrade` (needs, item prices, the needs basket C, wages, batches, sharing, the
happiness factor, purses of citizens who left, the batch schedule); ledger accounts `HOUSEHOLD` (one purse per
citizen, key `h:<settlement>|<citizen>`) and `PAYROLL` (one per settlement, key `p:<settlement>`), both counted in
`MoneySupply.total`; `EconomyRecord.households`, `payroll`, `citizens` (each citizen's last purchase day per need,
today's income, yesterday's PP) and `paydays`; game side `core/CitizenTradeService` (called each tick by
`NationsService` after `EconomyService`); `api/event/TradeCompletedEvent`; Markets page rows and the "Pay 10" button;
item tags `colonynations:clothing` and `colonynations:luxury` (generated by `tools/textgen/economy.py`);
`/colonynations economy citizens`.

- **Needs** (D-E24): food variety every day (only for a citizen whose PP is at least 1, because MineColonies feeds
  citizens itself), clothing every 10 days, tools every 10 days, luxury every 5 days. An item meets a need by tag
  (luxury, then clothing), then by class (a digging tool or shears = tools), then by the food component. C = the sum of
  each need's reference price x the town's dawn factor for its resource / its interval.
- **Wages** (design 10.2): once a day, at the colony's first batch, each adult with a job gets 1.0 x C (D-E24: a fully
  paid worker has PP 1 at today's prices) from the settlement's payroll while it lasts. A player fills the payroll with
  the Markets page's "Pay 10" button (10 emerald items from the inventory, `player_in`, Category WAGES). An AI town's
  purse funds its payroll first. Yesterday's income / C becomes the citizen's PP at the first wage or batch of a day.
- **Batches** (design 10.2 and 18.3): a Market of level L (1 to 3) runs L batches a minute during the day, each of at
  most 8 adults in turn (8 L a minute = `MarketHut.served(L)`), at a phase of its own so colonies do not trade on the
  same tick (`CitizenTrade.due`). Each shopper buys, for each due need, the cheapest stall item it can pay; the item
  leaves the rack. Stalls are the Market's own racks, read only where their chunk is loaded. A player colony's stall
  money goes to its payroll (the player stocked the stall), an AI town's to its purse. One `TradeCompletedEvent` per
  purchase.
- **Sharing** (10.4): after each batch, partners and relatives (`isRelatedTo`, `getPartner`) give by
  `Purchasing.gift` with trait 1; a gift counts as the receiver's income today. Colony Relations friends and traits
  are not read (R-E27).
- **Happiness** (10.3): once a minute every citizen of a colony with an open Market carries the modifier
  `colonynations_economy` (weight 2, factor 1 + 0.5 h of its PP, neutral 1 before its first full day); elsewhere it
  is 1. Closed Markets (economy off, Sapa, modes without an internal market) trade nothing.
- **Money**: every move is a ledger transfer; a citizen who leaves the colony leaves its purse to the payroll; purses
  and payrolls of settlements that no longer exist leave the economy at dawn (ATTRITION).
- **Cost**: each batch is timed; `/colonynations economy citizens` shows batches, the last and worst batch and the
  worst tick in microseconds against the 2 ms budget; TradeGameTests stage 6c asserts a warm batch under 2 ms (scaled
  by `RunnerSpeed`).

Tests: `CitizenTradeTest` (wages to PP, batch prices and intervals, food only from PP 1, an AI stall pays its purse,
gifts by 10.4, a departed citizen's purse, save round trip, the L-batches-a-minute schedule); TradeGameTests stage 6c
on a real colony (a stall rack, a worker with wages buys one clothing item, an idle citizen is priced out to factor
0.5, money conserved, a warm batch timed). Not built from the 3b row: players selling at AI stalls (D-E26), the Colony
Relations IMC (R-E27).

### 20.8 Phase 4a part 1 (0.90.0-economy4a1, coin taxes, coin wages, the simulated Mint)

Phase 4a is split: part 1 (this) is the AI side, pure, at each dawn after the prices; part 2 is the player side (the
Coin Mint module, players selling at AI stalls, taxes on player colonies through their Market).

Code: pure `economy/tax/Taxes` (`policy`, `outputValue`, `coinTax`, `coinWages`, `wages`, `mint`, `dawn`), called by
`EconomyService.onNewDay` after `MarketDay.dawn` and by `FactionSoakTest` in the same place. `price_rules/` gain
`taxCoin` 0.10, `wagePerWorker` 0.05, `unpaidWagesStability` 2, `mintPerOreUnit` 0.25, `mintCap` 2, `mintBufferDays`
7 (game balance; schema and `PriceRulesDef.repair` bound them). Institutions `mint` and `mine_wages` (Mining Free Town)
are now `mechanic` (institution audit 68 mechanic, 2 waits).

- **Taxes** (11.1): for each standing AI town but the capital, T = taxCoin x pi x c_s x Y_s from the town's purse to the
  faction's treasury (TAX); Y_s = every resource's last-day output x the town's dawn price; pi = 1.5 with Heavy Taxes,
  0.5 with Light Taxes; c_s = the exchange mode's coin share for the town's tier. Kind and labour taxes, and the jizya
  and the metics' tax as purse-paid lines, are not built yet (D-E27).
- **Wages** (11.2): where the mode's wages are `coin` or `coin_kind`, W = wagePerWorker x population x c_s from the
  treasury to each town but the capital (WAGES); unpaid wages are arrears (`Bankruptcy.due`); with `mine_wages` a day
  with unpaid wages costs Stability 2.
- **Mint** (6): an AI capital of a minting government (`exchange_modes` `mint`) strikes min(0.25 x O, 2) emeralds, O =
  ore stock - 7 x the capital's daily ore need; the cap doubles with the `mint` institution; ore units used = minted /
  0.25; booked as created (MINTED).
- The legacy purse refill stays on (D-E27); `Taxes.active` (system property `colonynations.taxesOff` for the soak) turns
  the step off.

Tests: `TaxesTest` (11.1 Polis worked example 6.0 and its dawn: capital neither taxed nor paid, conservation; 11.2
Mining Free Town 1.2 unpaid: arrears and Stability -2; 6 worked example 4.0, ore used, Sapa never mints).
`FactionSoakTest` prints `[econ-soak]` per run (R-E28). Pure suite 808 of 808 on top of 0.88.0 (sandbox 2026-12-07). One earlier run
of the same tree reported 766 passed and 1 failed; the failing test was not captured and the next full run passed, so
the cause is unknown (R-E29).


### 20.9 Phase 4a part 2 (0.93.0-economy4b2, player colony taxes, the Coin Mint, the capital's Treasury)

The player side of 11.1 and 6, and the two Capitals keys this phase reads (`GovState.capital`, spec 08, read only).

Code: `economy/tax/Taxes` (`playerColonies`, `playerRate`, `mintCap`, `capital`, `playerTaxes`), new pure
`economy/mint/CoinMint` (`perItem`, `plan`, `lots`, `struck`, `left`, `record`), `CitizenTrade.State.wage`,
`EconomyRecord.minted` / `mintDay`, `core/EconomyService` (`mint`, `mintRefusal`, `mintCap`, `warNTaxes`, tag
`colonynations:mint_ore`), `core/EconomyPages` (tax line, Mint row and button), `GovernmentService` action
`gov:treasury_mint`. Data from `tools/textgen/economy.py`: item tag `colonynations:mint_ore` (raw iron, raw copper) and
their values in `valuations/default.json`.

- **Player colony taxes** (11.1, D-E28): each dawn, every citizen of a player colony who earned wages the day before
  pays `taxCoin x pi x (1 + tax) x c x wages` from the citizen's purse to the player's treasury (TAX), delivered as
  emerald items like every payment to a player (2.5). `tax` is the capital Treasury hut's `GovState.capital` value
  (0.02 x L x s). Only citizens paid through a Market earn wages, so a colony without a Market pays nothing. The tax also
  comes off yesterday's income, so the citizen's purchasing power and happiness (10.3) fall with it. Gifts between
  citizens are not taxed. Nothing is taxed while War 'N Taxes is installed (D-E7; mod id `minecolonytax`,
  `war/WarAddons`). *Worked example (`TaxesTest`):* a Polis colony with Heavy Taxes and a Treasury giving 4%:
  0.10 x 1.5 x 1.04 x 1 = 15.6%; a citizen paid 2.0 pays 0.31.
- **The Coin Mint** (6, D-E29): a player faction whose government strikes coin (`exchange_modes` `mint`) has a Mint
  row and button on the Treasury page. The button takes raw ore from the player's inventory (item tag
  `colonynations:mint_ore`) and books the emeralds to the faction (MINTED). They reach the treasury with the dawn
  delivery. One item gives the AI Mint's share of the ore's value, `mintPerOreUnit x item value / (16 x the reference ore
  item's value)`: 0.25 x 1.0 / 1.12 = 0.22 for raw iron and 0.06 for raw copper. Raw ores are valued as the ingot they
  smelt into one to one (vanilla 1.21.1 recipes `iron_ingot_from_smelting_raw_iron` and
  `copper_ingot_from_smelting_raw_copper`, misode/mcmeta branch 1.21.1-data). Raw gold has no value in the table, so it
  is not taken. The Mint takes whole items while the next one still fits under the day's cap, and none for nothing.
- **The cap** for both the AI Mint and the Coin Mint: `(mintCap + the Treasury and Mint's mintCap) x 2 with the mint
  institution`. The Treasury and Mint core building's `mintCap` (0.4 x k, Capitals design 7.3, "added to spec 06's
  capPerDay") is added before the institution doubles it.
- The Capitals lang line for the Treasury's tax bonus now says what it does (agreed with the Capitals thread).

Tests: `TaxesTest` (mint cap with the core building and the institution, and an AI capital minting to it; a player
colony taxed on yesterday's wages with Heavy Taxes and a Treasury, money conserved, wages two days old untaxed; no tax
under War 'N Taxes and none through this step for AI colonies). New `CoinMintTest` covers per-item values, the plan
under the cap and the daily reset. TradeGameTests stage 8e has the player press Mint as a Monarchy with 20 raw iron and
10 raw copper: struck up to the cap and owed to the faction, a second press takes nothing, and the Sapa Empire is
refused. Pure suite 818 of 818 on top of 0.90.0 (sandbox 2026-12-08).

### 20.10 Phase 4a part 3 (0.93.0-economy4b2, selling to AI markets, the capital Exchange)

Code: `trade/Market` (`Terms.trade`, `withTrade`, `Refusal.NOT_FRIENDLY`; `unitSell` pays x (1 + trade)),
`core/TradeService` (`tradeBonus`, `personRefusal`; `terms` and `personTerms` carry the bonus; `personTrade` and
`personMarket` apply the refusal), `core/TalkService.tradeMenu` (says why), `economy/market/MarketDay.damp`.

- **Selling to AI markets in person** (7.3, D-E3, spec 06 open decision "Can players sell to AI markets directly?
  Default: yes at Friendly standing or better, at the AI market's prices"): the talk menu's in-person trade at an AI town
  is the town's market, so with the economy on a player sells there only when the town is Friendly or better. Buying
  keeps its rule (any standing but Hostile, no embargo). The state-to-state trade on the Town Hall's Nations page keeps
  its rule too.
- **Foreign citizen trade** (7.3): a town whose government has `foreignCitizenTrade` false (Sapa Empire, Shogunate;
  cited in `exchange_modes/`) refuses all in-person trade with a foreign player and names state trade instead.
- **The capital Exchange** (spec 08 hut `exchange`, `GovState.capital`, read only, agreed with the Capitals thread):
  `trade` (0.04 x L x s) raises what a player faction is paid when it sells to an AI market, in person or state to
  state: the town's purse pays x (1 + trade), so no money is created. `priceDrift` (0.08 x L x s) damps each dawn's price
  factor of every town of that faction toward 1: `f' = 1 + (f - 1) x (1 - priceDrift)`. Only player factions have these
  huts, so AI factions are unchanged. The Capitals lang line for the Exchange now says what it does.

Tests: `MarketTest.anExchangeRaisesWhatTheSellerGetsOnly` (0.2 -> 0.22 a loaf, 12 -> 14 for 64; buying unchanged; with
a fair), `PricesTest.anExchangeDampsPriceDrift` (the damping formula, and a short town's food factor 24% nearer its value
after a dawn). TradeGameTests stage 5b covers two cases: selling in person is refused below Friendly and allowed at
Friendly or better, buying is not refused; and a town switched to the Sapa Empire refuses in-person trade and lists no
goods.

### 20.11 Phase 4b part 1 (0.93.0-economy4b2, emerald country and mining)

Code: pure `economy/geo/EmeraldCountry` (the biome set, `richness`, `mineLevels`, `mined`, `mines`, `dawn`, `applySet`,
`fingerprint`), server `core/EmeraldCountryService` (scan, sampling, `biomeAt`, `richnessNow`), `Settlement.emeraldRichness`
(-1 until sampled), `EconomyRecord.emeraldSet`, `price_rules` field `emeraldsPerMineLevel`, biome tag
`colonynations:emerald_biomes` (from `tools/textgen/economy.py`), config `economy.geography.mining` and
`economy.geography.extraBiomes`.

- **Emerald country** (5.1, D-E31). On the first economy tick after a server starts, a biome is emerald country if it is
  in the tag `colonynations:emerald_biomes`, or if its generation settings place an ore feature whose target block is in
  `#c:ores/emerald` or is emerald ore (nested features included), or if it is in `extraBiomes`. The tag lists the ten
  vanilla biomes and eleven Terralith biomes as optional entries (`"required": false`, so a missing one is skipped;
  Terralith 2.6.2's data is `UNVERIFIED`). NeoForge's `Biome#getGenerationSettings` returns the settings after biome
  modifiers (NeoForge 1.21.1 `Biome.java.patch`), so the scan also sees ores a mod adds that way. The set is logged:
  "Colony Nations economy: N emerald biomes (n from the tag, m place emerald ore): [...]". A biome whose features cannot
  be read is logged and left to the tag.
- **Richness** (5.2, D-E32). R = the share of the 81 chunks within 4 chunks of the town's centre (a 9 x 9 square) whose
  biome is emerald country, rounded to 3 places. The biome comes from the dimension's biome source at each chunk's
  centre and at y 256, above any surface, where the overworld gives the surface biome; no chunk is loaded or generated.
  The server samples 9 chunks a tick, so a town takes nine ticks, one town at a time, and keeps the result. When the
  set read at start differs from the one saved (`EconomyRecord.emeraldSet`, a count and a hash), every town samples
  again. Territory is not used: a town's square is the design's "without territory" case for every town.
- **Mining** (5.2, D-E33). Each dawn, before taxes, every AI town that is simulated or materialized (not a player's, not
  a ruin, not of an ended faction) with R > 0 mines `emeraldsPerMineLevel x R x the sum of its miner levels` (price_rules,
  0.10) into its purse, booked `mined` (created money). Design 5.2's worked example (R 0.75, a level 3 and a level 1
  mine) gives 0.30 a day. The legacy purse refill still runs (4b part 2 replaces it), so the money supply grows faster
  than before until then (R-E33).

Tests: `EmeraldCountryTest` (4: the worked example; richness 0.333 for 3 of 9 columns; only AI towns in emerald country
mine, booked as created, `mining` off; a changed set resamples). GameTest `EconomyGameTests.emeraldCountryIsReadWithoutLoadingChunks`
(batch `colonynations_economy`): the ten vanilla biomes are in the set, plains and desert are not, the ore scan alone
finds all ten and not plains, and richness far away is in 0..1 without loading the chunk (the 81 lookups' time is logged).

### 20.12 Phase 4b part 2 (0.93.0-economy4b2, the purse refill off, attrition, jizya and the metics' tax from purses)

Code: `EconomySettings` fields `legacyPurseIncome` (default false) and `attrition` (0.002) with `purseRefill()`,
`Market.purse` (the refill runs only when `purseRefill()`), `MoneyLedger.attrition`, `EconomyDay.dawn` (attrition after the
accruals), `Taxes.townLine`, `Sultanate.day` and `Institutions` (one call each), config `economy.money.legacyPurseIncome`
and `economy.money.attrition` (0 to 0.1).

- **The refill is off by default** (4.3, D-E34). With the economy on, an AI town's purse no longer refills itself
  (`1 + 0.25 x population` a day up to the cap). Its money now comes from trade with other towns and players, coin wages,
  mining, the Mint and tax flows. A town still opens with half its cap the first time its purse is read (booked
  `town_income`, the only `town_income` left). `economy.money.legacyPurseIncome = true` brings the refill back; with the
  economy off it runs as before.
- **Attrition** (4.1, 4.2). Each dawn, after the accruals are booked, every AI town purse (not a player's, not a ruin)
  and every household balance loses `economy.money.attrition` (0.002) of itself, rounded to cents, booked once as
  `attrition` (destroyed money). A capital purse counts as its faction's funds, so its share is an `attrition` line out
  of the faction's book. Rate 0 turns it off.
- **Jizya and the metics' tax are tax lines** (11.1, D-E35). With the economy on, each town's purse pays its line to the
  faction (`tax`, money moved, none created): the jizya is `payers x 0.15 x (1 + jizya mods)` per town (Sultanate,
  formula unchanged), the metics' tax `0.002 x population` per simulated town (Polis). A purse pays what it holds, so a
  poor town pays less; `GovState.jizyaToday` is what was paid. Player towns pay neither. With the economy off both are
  credited to the treasury as before (created money).

Soak (`FactionSoakTest.twoHundredDaysWithAndWithoutThePurseRefill`, 200 days, events on, 3 seeds, the refill on and off,
mining on with 1 town in 4 given a richness between 0.25 and 1.0, a soak choice). Money supply on day 1 / 100 / 200:

| Seed | Refill on | Refill off |
|---|---|---|
| 1 | 279.55 / 3,807.84 / 8,219.81 | 279.55 / 1,163.66 / 1,755.35 |
| 2 | 259.52 / 2,802.71 / 6,398.29 | 259.52 / 979.90 / 1,569.88 |
| 3 | 279.56 / 2,597.60 / 5,851.01 | 279.56 / 961.39 / 1,677.29 |

(Measured on 4b part 2's base. Rerun on 0.93.0 with parts 3 and 4, main 622bf5de, the same soak gives on day 200
8,219.73 / 6,398.06 / 5,850.52 with the refill and 1,593.55 / 1,480.10 / 1,577.05 without it. The cause of the move
was not traced (part 3's rules on and off give identical runs, so not them); still no faction bankrupt in any run.)

With the refill on, the supply grew faster in days 101 to 200 than in days 1 to 100 in every seed (seed 1: +3,528 then
+4,412). With it off it grew +884 then +592 (seed 1), +720 then +590 (seed 2) and +682 then +716 (seed 3), so it is not
yet flat; Phase 5's soak checks design 18.2's growth test. In both settings no faction was bankrupt on any day, wages paid
were the same (seed 1: 919.37 of 919.78 due), and wars, treaties and the lowest Stability were the same for each seed.
Treasuries on day 200 were 3,576 / 1,279 (seed 1), 2,606 / 1,187 and 1,956 / 1,184 (on / off); taxes collected fell with
the smaller purses (seed 1: 3,635 to 1,388). Attrition took 1,156 (on) and 210 (off) in seed 1.

Tests: `LedgerTest.attritionTakesItsShareOfPursesAndIsBookedAsDestroyed` (100 and 2 and a household of 50 at 0.002: 0.3
taken, the small purse's 0.004 rounds to 0, booked destroyed, no drift; rate 0 takes nothing), `TaxesTest.theJizyaAndTheMeticsTaxAreTownLines`
(jizya 0.9 from a capital and 0.2 from a town that owed 0.45 but held 0.2; metics 0.1; economy off credits the treasury
and leaves purses alone), `MarketTest` (no refill by default; the refill pinned on still gives 41 and 64). `SultanateTest`
runs with the economy off (the pre-06 jizya numbers). Pure suite 827 of 827 for 4a part 2 to 4b part 2 together on top of
0.90.0 (sandbox 2026-12-08).

### 20.13 Phase 4b part 3 (emeralds in AI choices: Mineral Wealth, conquest, emerald-poor factions)

Code: pure `economy/geo/EmeraldPolitics`, hooks `Goals.goalHook` and `Goals.actionHook` (with `Goals.resetHooks`), a new
`Wars.Plan` component `emerald` (before `score`), one condition in `AiDiplomacy.tributeFits`, `EconomyRecord.near` and
`EconomyRecord.poor`, server `core/EmeraldCountryService` (`sampleNear`, `nearNow`, `politicsDawn`), config
`economy.geography.politics` (default true). Spec 06 section 2.3: "Emerald-rich regions raise the Mineral Wealth goal
weight (02) and become contested ground (03, 04). Emerald-poor factions must trade, raid, or conquer to stay solvent."

- **Mineral Wealth** (5.3, D-E36). An AI faction's R_near is the share of emerald country among sample points it does
  not hold: one point in every 4 x 4 chunks (multiples of 4) within 24 chunks (Euclidean) of its towns in its capital's
  dimension. Held means owned by it on the territory map when the Territory module runs, else inside one of its towns'
  9 x 9 squares. Each point's biome is read from the biome source at y 256, as richness is (no chunk loaded), 9 points a
  tick after the towns' richness, and kept in memory for the server's run; every dawn each AI faction is measured again,
  one at a time, and R_near is saved (`EconomyRecord.near`). The goal score of Mineral Wealth is multiplied by
  `1 + 0.5 x R_near` (the factor shows as `emerald_country` in `/colonynations goals`); goals are chosen again at the
  usual review (every 30 days) or on a change of ruler, government or capital.
- **Conquest of emerald country** (5.3, D-E37). A war plan whose goal takes a settlement (border settlement, capture of
  the capital) gets D + 2 (Government design 18.4) when the target has a standing town with richness above 0 and the
  attacker has none. Shown as `Plan.emerald`.
- **Emerald-poor factions** (5.3, D-E38). Each dawn after taxes, an AI faction is emerald-poor when, over the last 30
  days of its books, its income (money in less money paid to other factions, as Balance of Power reads it) is below its
  upkeep (categories `upkeep`, `wages`, `janissaries`, `companies`); not before the ledger covers 30 days. While it is:
  the `propose_trade` action weight x 1.25 (so it proposes treaties more often), `raid` x 1.15, the value V of a war
  goal that takes a settlement x 1.15, and it puts a tribute treaty forward to a weaker faction as the lord even when the
  weaker one does not bandwagon toward it (the other side still decides). The log says when a faction becomes or stops
  being emerald-poor.
- **Not built in this part:** the border pressure term of design 5.3 (`0.25 x the emerald share of the shared border
  chunks`, Territory design 10). It needs the biome of each border chunk inside the territory's adjacency count, so it
  is part 4 (section 20.14).

Soak (`FactionSoakTest.twoHundredDaysWithAndWithoutEmeraldPolitics`, 200 days, events on, no purse refill, soak
richness): with the rules on, factions were emerald-poor on 18, 8 and 36 of 2,000 faction-days (seeds 1, 2, 3); wars,
treaties (36, 25, 49), raids, hostile pairs, the lowest Stability, the money supply on day 200 (1,593.55, 1,480.10,
1,577.05) and treasuries were the same with the rules off. No faction was bankrupt. Mineral Wealth is not exercised by
the soak (no world to sample).

Tests: `EmeraldPoliticsTest` (4: x1.2 at R_near 0.4 on Mineral Wealth only, listed as a factor, off with the switch;
13 grid points within 8 chunks, 9 of them the town's own, 0.25 with one emerald point, NaN while a point is unknown;
+2 for border settlement and capture of the capital only, not when the attacker has its own, carried by `Wars.plan`;
income 30 against upkeep 60 over 30 days makes a faction poor, trade x1.25, raid x1.15 through `Goals.action`, V x1.15
in `Wars.plan`, tribute asked only as the stronger, nothing before 30 days of books, players never poor). GameTest
`EconomyGameTests.emeraldCountryIsReadWithoutLoadingChunks` also reads R_near far away with `nearNow` (in 0..1, no chunk
loaded, time logged). Pure suite 831 of 831 (sandbox 2026-12-08, on top of PR #112's 4b part 2).
On 0.93.0 (main 622bf5de) with part 4 the soak gives the same numbers.


### 20.14 Phase 4b part 4 (contested ground: emerald borders raise border pressure)

Design 5.3's last rule: "border pressure (Territory design 10, `BorderEffects`) adds 0.25 x emerald share of the shared
border chunks". Built as follows (D-E39):

- **What is counted.** Territory's `Adjacency` counts, per pair of factions, the chunk edges of their shared border
  (Territory design 10.1). It now also counts, when the economy gives it an emerald test, how many of the two chunks on
  each of those edges are emerald country (0, 1 or 2 an edge), region by region like the other counts. The emerald
  share is `e = emerald / (2 x border)`, 0..1. A chunk is emerald country when the biome at its centre (y 256, the
  biome source, no chunk loaded) is in the emerald set (design 20.11), the same test as a town's richness and R_near.
- **Pressure.** `pressure = min(1, 0.5 a + 0.5 c + w x e)`, w = 0.25 (config `economy.geography.borderWeight`, 0..1).
  The cap keeps Territory's opinion cap (driftCap 20): a border already at full pressure gains nothing. Pressure drives
  the daily "Shared border" opinion drift and its target (Territory design 10.3), so an emerald border sours relations
  faster and further between factions without Open Borders or an Alliance, and warms them faster with one. Disputes,
  proximity, caravan risk and border projects keep their own terms (they read a and c, not pressure).
- **Sampling.** The economy's tick gives each territory dimension's adjacency the test once (then counts that map
  again); a border chunk the test does not know counts 0 and is queued. Each tick, after the towns' richness and before
  R_near, up to 9 queued chunks are sampled and their regions counted again (`EmeraldCountryService.borders`). The
  samples are the same cache R_near uses, emptied when the emerald set changes; nothing is saved.
- **When it applies.** Economy on, `economy.geography.politics` on and the Territory module on; otherwise w = 0 and
  Territory is exactly as before (its own tests unchanged). `TerritoryGameTests`' check that the region-by-region
  counts equal a full count compares the three territory counts only, since the emerald count follows the samples.
- **Shown.** `/colonynations territory adjacency <faction>` adds a line under a neighbour whose border has emerald
  country: the emerald chunk sides, all chunk sides, the share and the border pressure.

Worked example (unit test `AdjacencyTest#anEmeraldBorderAddsAQuarterOfItsShareToBorderPressure`): a border of 32
edges, nothing contested, half of its 64 chunk sides emerald: a = 0.5, pressure 0.25 without the economy; with it
0.25 + 0.25 x 0.5 = **0.375**, so the target opinion without a treaty is -20 x 0.375 = **-7.5** instead of -5.

Tests: `AdjacencyTest` (+2: emerald sides counted across a region line, an unknown chunk queued and counted once known,
a full count equals the kept count, no test = the old counts; the worked example, the cap at 1, weight 0 = unchanged).
The soak has no world to sample, so it does not exercise this rule (as with Mineral Wealth). Pure suite 849 of 849 for parts 3 and 4
on top of 0.93.0 (main 622bf5de, sandbox 2026-12-08).

### 20.15 Phase 4b part 5 (0.98.0-economy4b5, taxes in kind and labour, the storehouse, rations and adequacy)

Design 11.1's kind and labour taxes and design 12's storehouse and adequacy, for AI factions (pure
`economy/tax/Storehouse`, run in `EconomyService.onNewDay` right after `Taxes.dawn`, and in `FactionSoakTest`):

- **Who pays.** Each standing AI faction with a capital that is not a ruin. Its holdings other than the capital that are
  simulated (ABSTRACT) or real (REAL) towns pay; player colonies never do (their taxes are coin on wages, 20.9). Outposts are not levied while the Outposts module is on (garrisons fed by their parent's supply,
  Outposts design 8; asked by the Outposts thread), though they are issued to and measured. The
  government's exchange mode (`exchange_modes/`, Historical Basis section 19) says which taxes exist: `kind` in its
  `tax` list (Monarchy, Jarldom, Shogunate, Sultanate, Clan Chiefdom, Holy Lordship, Ecclesiastical Principality,
  Military Order State, Pharaonic Throne, Mining Free Town), `labour` (Sapa Empire: labour only, X5 "people owed only
  labor time to the state, nothing in kind"; Pharaonic Throne and Holy Lordship: kind and labour). The Polis and the
  Merchant Republic tax in coin only.
- **How much.** Per town and resource, with pi = tax policy x (1 + the capital Treasury's `tax`) as for coin taxes:

      kind share   = taxKind x pi x (1 - c_s)        taxKind 0.10, c_s the town's coin share (design 7)
      labour share = labourShare x pi                labourShare 0.20 (D-E40)
      T_k = min(stock_k, min(0.9, kind + labour) x output_k, storage cap - capital stock_k)

  moved from the town's stock into the capital's stock (the storehouse). The Mining Free Town lists `kind` but its coin
  share is 1 at every tier, so it pays nothing in kind. Goods move; no emerald moves (`MoneySupply.drift` unchanged,
  asserted in `StorehouseTest`), so the ledger is untouched.
- **The issue (design 12.1).** Governments whose mode is `rations` or `redistribution` and has `storehouse` true (the
  Pharaonic Throne and the Sapa Empire) issue from the capital's stock each dawn, after the taxes: for food, goods and
  luxury, a town's shortfall is `max(0, n_k x N x issueDays - stock_k)` (n_k as `sim/EconomyRules`: food 1.0, goods
  0.2, luxury 0.05 a person; N = the town's people, D-E41; `issueDays` 1); the storehouse fills every shortfall when it
  holds enough, else each in proportion to its size (`Storehouse.share`). Wood, stone and ore are building stock and are
  not issued.
- **Adequacy (design 12.2).** For those two governments, every town and the capital: A = sum_k w_k x min(1, stock_k /
  (n_k x N)) / sum_k w_k (w 3, 1, 0.5), measured on what the town holds after the issue; h = clamp((A - 0.8) / 0.2, -1, 1);
  the town's economy morale term becomes `moraleWeight` (10) x h, replacing the purchasing-power term of 10.3 for that
  day ("exactly like 10.3"). The capital is measured but neither taxed nor issued to (its stock is the storehouse).
- **Institution.** `ration_economy` (Pharaonic Throne, S4) is now a mechanic (audit 69 mechanics, 1 waits); the Sapa
  Empire's `storehouse_network` was a mechanic already (Government design 27).
- **Switch and numbers.** Config `economy.storehouse` (default true; off = none of the above, the soak compares), and
  `-Dcolonynations.storehouseOff=true`. `price_rules` fields `taxKind`, `labourShare`, `issueDays`, `adequacyFloor`,
  `adequacyFood`, `adequacyGoods`, `adequacyLuxury` (both rule files; game balance, not historical claims).
- **Not built.** The morale cost of taxes (`-40 x tau_eff`, 11.1) is still left out (D-E27). Real colonies' Warehouse
  as the storehouse, ranks of the ration, and a Storehouse page wait (D-E41, R-E40). Other storehouse governments
  (Shogunate, Ecclesiastical Principality, Military Order State, Merchant Republic) collect in kind but do not issue;
  a reserve issue in famine (with Capitals' `famineReserve`) is left for later (R-E41).

Worked examples (unit tests `StorehouseTest`): the Monarchy village of 11.1 (c = 0.6, food output 20) pays 0.10 x 1 x
0.4 x 20 = **0.8 food**. Adequacy: 20 people holding food 16.4, goods 8, luxury 0.328: A = (3 x 0.82 + 1 x 1 + 0.5 x
0.328) / 4.5 = **0.805**, h = **0.027** (12.2's example with N = 20 people instead of N_eff 30.5). A Sapa faction: a
town with food output 50 and stock 50 gives 0.20 x 50 = **10 food**; a town of 10 people holding 2 food is issued
**8**; the capital keeps 2; the first town (food covered, no goods or luxury) has A = 3 / 4.5 = 0.667 and morale term
10 x (0.667 - 0.8) / 0.2 = **-6.67**. A Pharaonic capital holding 45 food with storage 50 takes only **5**.

Soak (`FactionSoakTest#twoHundredDaysWithAndWithoutTheStorehouse`, 10 AI factions, 200 days, 3 seeds, off then on;
sandbox 2026-12-08): goods taken in kind and labour 13,985.17 / 5,274.32 / 7,882.35 units; rations issued 389.87 /
327.05 / 318.70 units over 400 ration faction-days (the Sapa and Pharaonic factions); lowest town adequacy 0.78 /
0.67 / 0.67; no faction bankrupt at the end with or without. Side effect: ore taken in kind reaches the capitals, whose
Mint strikes it (minted 620.21 -> 714.24, 704.75 -> 737.25, 660.41 -> 709.19), so money supply on day 200 is
1,593.55 -> 1,659.48, 1,480.10 -> 1,517.00, 1,577.05 -> 1,641.74 (R-E42). Lowest Stability 48.6 / 46.9 -> 47.2 / 50.1.
In seed 3 the one war declared without the storehouse is not declared with it; the cause was not traced.

### 20.16 Phase 5 (0.99.0-economy5, the economy soak and the price level)

- **Price level.** Pure `economy/market/PriceLevel` builds design 4.4: weights food 1.0, goods 0.2, luxury 0.05 (a
  person's day, `sim/EconomyRules`), wood and stone 0.05 x the town's building levels, ore 0; a town's price of a
  resource is its value x the dawn's price factor (`Purchasing.price`); P(s) = sum w p / sum w v, and the soak's P is the
  population-weighted mean over standing towns with people (NaN when there are none). Measurement only: nothing in play
  reads it. Unit tests `PriceLevelTest`: the worked example of 4.4 (2.85 / 2.80 = **1.018**), a town at its reference
  prices is 1 and at factors 1.25 is 1.25, and the weighted mean (30 x 1.2 + 10 x 0.8) / 40 = **1.1**.
- **Soak.** `FactionSoakTest#twoHundredDaysEconomySoak` (design 18.2): 200 days, 10 AI factions, seeds 1 to 3,
  government events, territory and Balance of Power on, every economy step at its default, the shipped valuation table.
  One `[economy-day]` row a day (M, P, sources, sinks, the cost of `EconomyDay` and of the whole economy dawn) and an
  `[economy-soak]` summary per seed (sources and sinks by category, mean treasury and 30-day income per government, each
  resource's price factor and the share of people in towns at the price floor). Every soak run now also records P and
  the economy dawn's cost. Asserted per seed: conservation every day (as before), no NaN P, P within 0.5 to 2.0, the
  growth check of D-E42 over days 101 to 200, the worst economy dawn under 20 ms (day 1, with class loading, apart).
- **Results** (sandbox 2026-12-08, seeds 1 / 2 / 3; full tables in [completion-report.md](completion-report.md)):
  M on day 1 279.55 / 259.52 / 279.56, day 100 1,038.61 / 926.50 / 890.81, day 200 1,232.24 / 1,315.52 / 1,281.62;
  g_M = 0.186 / 0.420 / 0.439 against g_K = 1.837 / 2.115 / 2.038. P 0.86 / 0.88 / 0.86 on day 1, 0.52 / 0.53 / 0.54 on
  day 200 (R-E43). Sources a day in the last ten days 7.21 / 6.01 / 9.28 against sinks 4.82 / 2.83 / 3.05 (R-E44).
  Created 1,953.89 / 1,724.20 / 1,815.19 (minted about 720, mined 132 to 252, new towns' starting purses 858 to 988);
  destroyed 725.68 / 410.87 / 535.89 (upkeep, attrition, janissaries, arrears, companies). Worst `EconomyDay` 0.13 to
  0.43 ms, worst economy dawn 0.92 to 1.82 ms. Bankrupt factions on day 200: 1 / 2 / 1. One 400-day run of seed 1 (not
  committed): M 1,598.09 on day 400, P 0.506.
- **No tuning.** Every asserted exit criterion passes with the shipped numbers, and prices fell rather than rose, so
  the spec's aim that emeralds stay valuable holds. The two findings and their candidate tunings are R-E43 and R-E44.
- **R-E42 answered:** the extra ore the kind tax brings to the Mint is inside these numbers; the supply stays within the
  growth check.

### 20.17 Spec 10 decrees (overhaul design 7.1; agreed with the spec 10 thread)

- **Coin tax only.** `overhaul/OverhaulHooks.taxFactor(state, s)` multiplies the coin tax of an AI town (`Taxes.faction`, run by `Taxes.dawn`, after `coinTax`) and the rate of the player's colonies (`Taxes.playerColonies`, after `playerRate`): max(0, 1 + the sum of the `tax` terms of the decrees in force in the town's province for its faction (Tax Collection +0.25, Public Works -0.1, a village under `derbend_villages` -1, so 0). The storehouse's kind and labour taxes (20.15) are not changed by any decree.
- **Food price.** `OverhaulHooks.priceFactor(state, s, resource)` multiplies the food price factor in `MarketDay` after `damp`, clamped to the price rules' floor and ceiling (Grain Distribution x 1.1); a NaN factor is left as it is.
- Both are exactly 1 with spec 10's decrees off or none in force, so every economy number above is unchanged: `FactionSoakTest#twoHundredDaysEconomySoak` and `PricesTest` pass as before (sandbox 2026-12-08).
