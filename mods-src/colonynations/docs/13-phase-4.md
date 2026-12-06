# 13 Phase 4: trade

Scott, 2026-12-06: "Begin Phase 4". Roadmap scope ([08](08-roadmap.md)): markets per settlement, contracts, caravans
to the warehouse, Trade Post coins. Exit: buy and sell with prices from B4; a caravan arrives after the computed days.
Version `0.4.0-phase4`.

As in Phase 3, trade is between **a player's colony** and **an AI town**. AI towns trading with each other is Phase 6.

## 1. What a player sees

| Where | What |
|---|---|
| Town Hall, **Nations** bookmark, a nation's page | A **Trade** section: up to 8 of that nation's towns, each with a **Market** button. Closed (and why) when you are Hostile or under embargo. A count of your contracts with that nation. |
| Market page | Your standing and the terms (trade agreement, embargo), the route (blocks, days on the road, chance of loss), the town's purse, the currency you hold, a lot toggle (1 or 4 lots; a lot is 16 items). One row per good the town sells (**Buy**) and one per good it buys (**Sell**), with the price of one lot. Links to **Contracts** and the **Trade board**. |
| Contracts page | Sign a weekly supply contract (they deliver) or sales contract (you deliver) for any good, at today's price. Your contracts with this town, with **Cancel**. |
| Trade board (left page) | Every caravan on the road and every contract of your colony, with days left. Cancel asks for a confirmation that shows the cost. |
| Right-click a townsperson, **[Trade]** | The same goods in chat, with **[x1]** and **[x4]** buttons. Goods change hands at once, from and to your own inventory; no caravan. Needs Unfriendly or better with that town. |
| Chat | Caravan arrived, lost, waiting at a full warehouse, unloaded at the Town Hall; contract delivered, missed, broken, ended, lapsed, completed. |

Buying from the Town Hall pays from your inventory first, then from the colony's warehouse. Bought goods travel by
caravan into the warehouse. Selling from the Town Hall takes the goods from the warehouse at once and pays you at
once; the town's caravan then carries them home.

## 2. Markets (`trade/Market`)

Each AI town has a market built on the settlement economy of Phase 1 (stocks per resource, need, surplus, storage).

```
lot        = perUnit items of a good (16 for every good in the pack) = 1 unit of its resource
use        = what the town eats or uses of that resource per day (Prices.consumption)
keep       = 7 x use                       a week's worth the town never sells
available  = floor(max(0, stock - keep))   lots the town can sell
room       = floor(max(0, storageCap - stock))   lots the town can buy
buy total  = max(1, ceil(buy price x items))     what you pay
sell total = floor(sell price x items)           what the town pays; refused as WORTHLESS below 1
```

Buy and sell prices per item are B4's ([03](03-workstream-b-diplomacy-trade.md)): `buy = base x market x relation x
agreement x thirdParty`, `sell = buy x 0.8`. Need and surplus are recomputed after each trade, so buying makes the
next lot dearer and selling into a hungry town pays more.

**Purse.** A town pays for what it buys from its purse. `cap = 32 + 4 x population`, income `1 + 0.25 x population` a
day up to the cap, starting at half the cap; computed lazily on the day it is read. Money you pay goes into the purse
and may take it over the cap; daily income stops at the cap.

**Refusals**, shown on the row instead of a button: Hostile, embargo, not enough stock, no room, empty purse, worthless.

**Worked example** (`MarketTest`): a village of 8 with 17 building levels and a level 1 warehouse (storage 280), food
stock 100. keep = 7 x 8 = 56, available 44 lots, room 180. Cordial, no need, no surplus: bread 0.25 an item, one lot of
16 costs 4 and sells for floor(0.2 x 16) = 3. Purse 32 on day 0, 41 on day 3, capped at 64. With food at 28, need =
(56 - 28) / 56 = 0.5: bread costs 0.25 x 1.3 = 0.33 and the town pays 0.26, so 4 for a lot. With a trade agreement,
bread is 0.24, 4 a lot.

### Which standing sets the price

| Where | Standing | Agreement and embargo |
|---|---|---|
| Town Hall (remote) | The AI nation's view of your colony's nation (Phase 3) | Between your colony's nation and theirs |
| In person | That town's view of you (Phase 1+, [10](10-player-relations.md)) | Any of your nations with theirs |

`thirdParty` (x 1.15) applies when you have a treaty with a nation this AI nation embargoes. AI nations do not
embargo each other before Phase 6, so this never applies yet.

### Trade makes friends

Every trade adds its value to a trade volume per pair that halves every 15 days. The opinion bonus is
`clamp(3 x ln(1 + volume / 16), 0, 12)`, one modifier that is refreshed (not stacked) and fades over 30 days.
Remote trade raises the nation's opinion of your colony; trade in person raises the town's opinion of you.
Worked example: three trades of 16 make volume 48 and +4.16 opinion. Trading also counts as having dealt with the
nation (insight 2, Phase 3).

## 3. Caravans (`trade/Caravan`, `trade/Caravans`)

```
days on the road = ceil(max(1, distance / caravanBlocksPerDay))     1000 blocks a day, as Colony Trade and envoys
risk             = Caravans.risk(distance, caravanRiskPer1000, no road, hostile land, no escort)   (B5)
hostile land     = their standing toward you is below Cold
lost             = rolled once, when the caravan leaves; reported on its arrival day
```

- **Who bears the risk**: the buyer. You pay when you buy; a lost caravan costs you the goods. When you sell, you are
  paid when the goods leave; a lost caravan costs the town.
- Purchases from one town on one day share one caravan (and its fate). Contract deliveries have their own.
- A caravan unloads into the colony's warehouse racks (`core/WarehouseStore`; the warehouse hut's own inventory if it
  has no racks) and tells MineColonies' request system that goods arrived, so waiting requests can be filled.
- **Full warehouse**: the caravan waits and tries again every day. After 10 days the rest is dropped at the colony
  center (the Town Hall).
- A colony that no longer exists when the caravan arrives: the cargo is lost and you are told.
- A capital or colony in another dimension counts as 5000 blocks (as for envoys).

**Worked example** (`MarketTest#caravansTravelMergeAndCanBeLost`): 2500 blocks at 1000 a day = 3 days, risk 0.05; in
hostile land 0.08. A roll of 0.04 loses it. 400 blocks still takes a day.

## 4. Contracts (`trade/Contract`, `trade/Contracts`)

| Rule | Value |
|---|---|
| Needs | A Trade Agreement in force (an alliance includes one), standing better than Hostile, no embargo |
| Limit | 4 contracts per pair of nations |
| Schedule | Every 7 days, 4 deliveries; the first is the next day |
| Price | Fixed at signing for all 4 deliveries |
| Supply (they deliver) | Paid from the warehouse on the delivery day, then the goods travel by caravan |
| Sales (you deliver) | The goods are taken from the warehouse on the delivery day; payment is put into the warehouse the same day; the goods travel to the town |
| Your miss | Not enough money (supply) or goods (sales) in the warehouse. 2 in a row break the contract |
| Their shortfall | Not enough stock, room or purse. No blame; 2 shortfalls end the contract |
| Completed | All 4 deliveries: counts as a kept agreement (trust `+5 x (1 - trust/100)`) |
| Broken (2 misses, or Cancel) | Trust -10; opinion -10 fading over 30 days, at most 3 at once |
| Lapse | The Trade Agreement ends: every contract under it ends without penalty |

A delivery resets the miss count. A lost caravan still counts as delivered (the road's fault).

**Worked example** (`MarketTest#contractsDeliverBreakAndLapse`): without an agreement a contract is refused; with one,
bread at 0.24 is 4 a lot; deliveries on days 1, 8, 15, 22, 29; four deliveries complete it; two misses break a sales
contract (trust -10); two town shortfalls end one without blame; a fifth contract is refused; ending the agreement
lapses all four.

## 5. Currency and Trade Post

The currency is `currencyItem` (emerald). With `useTradePostCoins` (on) and `tradePostCoinItem` set to an item that
exists, that item is used instead. Trade Post for MineColonies
([CurseForge](https://www.curseforge.com/minecraft/mc-mods/mc-trade-post)) is not in Scott's pack and its coin's
item id could not be confirmed from a source, so the id is not guessed: `tradePostCoinItem` is empty by default and
emeralds stay the currency (deviation D4). Prices do not change with the currency.

## 6. Trade goods

30 goods in `data/colonynations/colonynations/trade_goods` (generated by `tools/textgen/content.py`). Ten were added
in this phase so every resource has more than one good: apple 0.25, beetroot 0.07, cooked chicken 0.13 (food);
birch log 0.10, oak planks 0.03 (wood); stone 0.05, bricks 0.10 (stone); redstone 0.50 (ore); string 0.07 (goods);
pumpkin pie 0.25 (luxury). These base prices are estimates scaled to the existing goods (deviation D5).

## 7. UI and network

No new payloads. `core/TradeViews` builds the market, contracts, trade board and cancel confirmation pages as rows of
the Phase 3 `NationsViewPayload`; button actions (`market:<town>:<lots>`, `buy:<town>:<good>:<lots>`,
`sell:...`, `contract:<town>:<buy|sell>:<good>:<lots>`, `confirmcancel:<id>`, `cancel:<id>`, `board`) come back
in `NationsRequestPayload` and are checked again on the server (rank, terms, stock, purse, warehouse). The in-person
menu is chat with click events, as for diplomacy.

## 8. Commands (op level 2)

`/colonynations trade` lists every caravan and contract in the world. `trade market <settlement>` prints a town's
purse, and per resource its stock, keep, available lots, room, need and surplus, and every good's price at Neutral. `trade stock <settlement> <resource> <amount>` and `trade purse
<settlement> <amount>` set them for testing. `/colonynations advance <days>` passes days (caravans, contracts).

## 9. Tests

- Unit (`MarketTest`, 6 tests; 76 in the module): the worked examples above, refusals, purse, trade opinion, caravan
  merging and loss, contracts (deliver, short, miss, break, complete, limit, lapse), save and load.
- In game (`TradeGameTests#tradeLifecycle`, CI job "In-game tests", log lines `[colonynations-test] trade`): a village
  founded by the pipeline (with a real MineColonies warehouse) is handed to a player; an AI village 2000 blocks away is
  the market. Checked: the nation page links the market; bread costs what B4 gives from the town's stock; two
  purchases share one caravan that reaches the warehouse on day 2 and not before; selling takes bread from the
  warehouse and pays; a lost caravan delivers nothing; buying in person gives the goods and raises the town's
  opinion; contracts are refused without an agreement, deliver and pay through the warehouse, cost 10 trust when
  cancelled or after two missed payments, and lapse with the agreement; the market page survives its codec; under
  embargo the market and the in-person trade are closed.
- **Not tested by CI:** the client window (no client on the test server) and how couriers then use delivered goods.

## 10. Deviations from the spec

| | Spec | Phase 4 | Why |
|---|---|---|---|
| D1 | Caravans travel the world | Abstract caravans with travel days and risk, like envoys | Same reason as Phase 3 D1: no walking through unloaded chunks, no force-loading. Open question Q10. |
| D2 | Trade | Buying and selling for currency only, no barter | Barter needs a second price model. Open question Q11. |
| D3 | Caravans to the warehouse | Goods go straight into and out of the warehouse racks, not through couriers | Couriers only move goods inside the colony; the caravan stands in for them at the warehouse. MineColonies is told so open requests see the goods. |
| D4 | Trade Post coins | Config item id, empty by default | The coin's item id could not be confirmed; Trade Post is not in the pack (Q12). |
| D5 | Goods | 10 more goods with estimated base prices | Every resource needed more than one or two goods. |

## 11. Known limits

- A player with several colonies trades in person on behalf of the first one (as for diplomacy).
- Contracts read the warehouse only; money or goods in the player's inventory do not count for a contract delivery.
- Buying from the Town Hall needs a warehouse even when you pay from your inventory, because the goods go there.
