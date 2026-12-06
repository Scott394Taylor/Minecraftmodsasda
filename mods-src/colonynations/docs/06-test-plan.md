# 06 Test plan

## Unit tests (JUnit, run in CI on every push: 117 tests)

| Test | What it proves |
|---|---|
| `data/ContentTest` | the shipped datapack loads; broken files are skipped; dangling references are dropped |
| `sim/EconomyTest` | day-1 worked example (A4, A5) |
| `diplomacy/DiplomacyTest` | base opinion, trust changes, accept and refuse worked examples (B1, B3) |
| `diplomacy/DiplomacyCoreTest` | Phase 3: opinion blended with the towns' view, proposal answers, treaty lifecycle (break, lapse, renew, expire, withdraw), embargo, envoys, gifts, hearsay ([12](12-phase-3.md)) |
| `trade/TradeTest` | prices, embargo, caravans (B4, B5) |
| `trade/MarketTest` | Phase 4: stock, keep and room, quotes and refusals, purse, trade opinion, caravans (merge, loss, payment), contracts (deliver, miss, break, short, complete, limit, lapse), save ([13](13-phase-4.md)) |
| `project/FundingTest` | funding and reneging (04) |
| `event/EventsTest`, `diplomacy/AiDiplomacyTest`, `nation/SuccessionTest`, `sim/WorldSoakTest` | Phase 6: the event rate, triggers, choices and defaults, AI-to-AI decisions, incidents, embargoes and trade, successions, and a 100-day world of 80 settlements timed per day ([15](15-phase-6.md)) |
| `provision/ProvisionRulesTest` | Tools and planting: job kits, tool tier by hut level and cap, growers' rules, seed choice, field blueprint order ([16](16-tools-and-planting.md)) |
| `project/ProjectsTest` | Phase 5: the AI's weighing and counter-offers, goods by value, a trade road funded, built, kept up and paused, reneging both ways, leaving, limits, market fair, prestige, granary, save ([14](14-phase-5.md)) |
| `worldgen/SitePlannerTest` | deterministic sites, spawn distance, neighbour rule |
| `nation/FoundingTest`, `nation/PlayerNationsTest` | culture choice, joining, player nations, colony deletion |
| `settlement/HandOffTest` | abstract → real → abstract loses nothing; unplaced buildings survive a sync |
| `persist/WorldStateJsonTest`, `persist/GzipTest` | save round trip, migration, broken save, compression past the NBT string limit |
| `sim/TimeSlicerTest` | no settlement simulated twice per day |
| `sim/SoakTest` | 100 days, 79 settlements: no ruins beyond 20%, worst day under 50 ms |

Data: `tools/validate_data.py` (JSON schemas, cross references, lang keys, at least 20 dialogue lines per culture and standing, at least 12 events).

## In-game checks for Phase 1 (manual, on a test copy of the world first)

1. Server starts; log shows the data counts; `/colonynations status` works.
2. Walk into unexplored land: `/colonynations list settlements` shows planned settlements; regions you have played in show "explored" (none planned there).
3. Walk toward a planned settlement (`/colonynations nearest`); within ~176 blocks the colony is founded, buildings appear over some seconds, the Town Hall shows the settlement's name and owner.
4. Walk away: the colony goes inactive (MineColonies colony list); TPS stays at 20 with `/colonynations advance 30`.
5. Restart: everything is still there.

## GameTests (Phase 2)

`NationsGameTests#handOffLifecycle`, run by the CI job "In-game tests": found a hamlet, grow its record while nobody is near, visit and check that the colony builds it (Town Hall level 2, one more residence, beds registered, citizens), dissolve as ruins (no citizens for 2400 ticks), relocate a blocked site 192 blocks further out, dissolve with REMOVE (colony deleted, record a ruin). Details in [11-phase-2.md](11-phase-2.md) section 7.

## GameTests (Phase 3)

`DiplomacyGameTests#diplomacyLifecycle`, same CI job: a real AI colony and a player colony 1000 blocks apart. Every treaty type is proposed and the answer compared with the formula recomputed from the datapack; open borders gives and takes back the Friend rank; treaties are broken through the Nations page's server side; envoys, a lost gift, renewal, expiry, withdrawal and embargo. Details in [12-phase-3.md](12-phase-3.md) section 10.

## In-game checks for Phase 3 (manual; the client window cannot run in CI)

1. Open your Town Hall: a **Nations** bookmark is in the column with the others, none overlap (also with Colony Trade's Trade bookmark).
2. Before meeting anyone the page says so. Walk within 160 blocks of an AI town: chat says you met its nation, and the page lists it.
3. Select the nation: culture, government, leader, standing with its reasons, and proposals with hints. `/colonynations diplomacy opinion <nation> 100` and `trust <nation> 100` make every treaty available for testing.
4. Send a proposal: the page shows the envoy on the road and no Send buttons; after the stated days (sleep, or `/colonynations advance <days>`) chat brings the answer and the treaty is listed with its days left.
5. With open borders, MineColonies' permission list of their Town Hall is not visible to you, but you can now open their huts; break the treaty (Break, then confirm) and you cannot.
6. Right-click a townsperson, choose [Diplomacy]: proposals and gifts are answered at once.
7. The ledger lists all of it, newest first.

## GameTests (Phase 4)

`TradeGameTests#tradeLifecycle`, same CI job: a village founded by the pipeline (with a real warehouse) is handed to a player; an AI village 2000 blocks away is the market. Prices match B4 recomputed from the town's stock; a caravan reaches the warehouse on the computed day and not before; selling, a lost caravan, buying in person, contracts (refused without an agreement, deliveries, cancel, missed payments, lapse), the page codec and the embargo. Details in [13-phase-4.md](13-phase-4.md) section 9.

## In-game checks for Phase 4 (manual)

1. Open a met nation's page in the Nations bookmark: a Trade section lists its towns with a Market button.
2. The market shows the route (days, chance of loss), the town's purse and a Buy and Sell row per good; the lot toggle switches between 16 and 64 items. `/colonynations trade market <town>` prints the town's stock and its prices at Neutral standing.
3. Buy a lot: the price leaves your inventory (or the warehouse), the trade board shows the caravan; after the stated days (`/colonynations advance 1` per day) chat says it arrived and the goods are in the warehouse racks.
4. Sell a lot: the goods leave the warehouse at once and you are paid.
5. With a Trade Agreement (`/colonynations diplomacy opinion <nation> 100`, `trust <nation> 100`, then propose it), sign a supply contract on the Contracts page; deliveries come every 7 days. Cancel it from the trade board: the confirmation shows the cost.
6. Right-click a townsperson, choose [Trade], press [x1]: the goods are in your inventory at once.

## GameTests (Phase 5)

`ProjectGameTests#projectLifecycle`, same CI job: a player colony with a real warehouse and an AI village about 2600 blocks away build a trade road. The proposal goes by envoy; Send takes the owed value from the warehouse onto FUND caravans that arrive on the computed day; the AI pays from its town; building takes buildDays; completion raises trust; caravans then take the road's days and risk; upkeep is taken weekly, a missed week pauses the road; an unfunded market fair at its deadline costs 15 trust. Details in [14-phase-5.md](14-phase-5.md) section 8.

## In-game checks for Phase 5 (manual)

1. Open a met nation's page (Cordial or better: `/colonynations diplomacy opinion <nation> 40`): a Joint projects section with "Plan a joint project".
2. In the composer, switch between 40, 50, 60 and 70%: costs and hints change. Send a trade road; after the envoy's days (`/colonynations advance 1` per day) chat gives the answer.
3. On the project page, Send stone and wood: the goods leave the warehouse racks; the trade board shows the deliveries; after the stated days chat says they arrived.
4. Once both sides have paid, `/colonynations projects` shows it building; `projects finish <id>` and `advance 1` finish it. The market page of their towns now shows fewer days on the road.
5. Leave a funding project from its page: the confirmation states trust -15 and opinion -20; the nation page then shows "Reneged on a joint project".

## GameTests (Phase 6)

`EventGameTests#eventsAndSoak`, batch `colonynations_phase6`, same CI job: events against a real colony (an aid request paid from the warehouse by value, a gift unloaded by caravan, a default on the due day with the happiness modifier on every citizen, a leader change with news and its event), then the 100-day soak: 30+ more AI settlements, the player meets every nation, eventFrequency 3.5, and 100 days pass with the mod's own tick simulating the towns. It checks the event count against 100 x 0.5 within 4 sd, AI treaties signed and reported, a new day under 25 ms on average with at most 3 over 50 ms, and the mod's tick under 2 ms on average; the numbers are in the log. Details in [15-phase-6.md](15-phase-6.md) section 7.

## In-game checks for Phase 6 (manual)

1. `/colonynations diplomacy meet <nation>`, then `/colonynations events fire gift_received <nation>`: an event card appears in chat. Hover each choice: the preview lists what it does. Click Accept: the outcome lines follow; after the caravan's days (`/colonynations advance 1` per day) the luxury goods are in the warehouse.
2. Open the Town Hall's Nations bookmark: "Diplomatic events" on the left page; the event page shows days left, the default and a Choose button per choice (or why not).
3. Fire `envoy_insulted` and do not answer; `/colonynations advance 3`: chat says it took the default; citizens' happiness drops a little for 7 days.
4. `/colonynations leader <nation>`: chat news of the new ruler; A New Ruler opens; the nation's page says "Ruling since day N".
5. `/colonynations ai decide` a few times, then `/colonynations ai`: treaties between AI nations; a nation's page lists its dealings with nations you know.
6. Play a while, then `/colonynations perf`: Colony Nations' mean tick time and the cost of each new day.

## GameTests (tools and planting, 0.6.1)

`ProvisionGameTests#toolsAndPlanting`, batch `colonynations_provision`, same CI job: an AI village (Caledonia, whose farmer huts have no field) watched by a `QuietPlayer`. Every worker with a kit carries its tools within its hut's level; a forester's shears request is filled within two runs; the same town marked player-owned gets nothing; a field is laid out next to the farmer, seeded and claimed; crops grow on it with at least one seed request filled. Details in [16-tools-and-planting.md](16-tools-and-planting.md) section 4.

## In-game checks for tools and planting (manual)

1. Walk to an AI town and open a forester's or miner's inventory (citizen window): an axe, or a pickaxe and shovel, at most stone in a level-1 hut.
2. Near its farmer: a farm field appears within a few minutes (`/colonynations status`, "laying out fields"), the field window shows a seed, and the farmer tills and plants it.
3. Break a worker's tool (or wait for it to wear out): within 10 seconds it has a new one.

## 100-day soak in game (Phase 6, on a copy of Scott's world)

A copy of the world with 30+ settlements, `/colonynations advance` in 10-day steps, `/colonynations perf` and Spark for tick time. Exit: no tick over 50 ms caused by Colony Nations, no growing save. The CI soak (above) covers the rules; this one covers the real pack.
