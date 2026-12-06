# 06 Test plan

## Unit tests (JUnit, run in CI on every push: 70 tests)

| Test | What it proves |
|---|---|
| `data/ContentTest` | the shipped datapack loads; broken files are skipped; dangling references are dropped |
| `sim/EconomyTest` | day-1 worked example (A4, A5) |
| `diplomacy/DiplomacyTest` | base opinion, trust changes, accept and refuse worked examples (B1, B3) |
| `diplomacy/DiplomacyCoreTest` | Phase 3: opinion blended with the towns' view, proposal answers, treaty lifecycle (break, lapse, renew, expire, withdraw), embargo, envoys, gifts, hearsay ([12](12-phase-3.md)) |
| `trade/TradeTest` | prices, embargo, caravans (B4, B5) |
| `project/FundingTest` | funding and reneging (04) |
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

## 100-day soak in game (Phase 6)

A test world with 30+ settlements, `/colonynations advance` in 10-day steps, measuring tick time with Spark. Exit: no tick over 50 ms caused by Colony Nations, no growing save.
