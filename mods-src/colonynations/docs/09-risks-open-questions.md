# 09 Risks and open questions

## Risks

| # | Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|---|
| R1 | MineColonies changes internal behaviour the founding relies on (fancy placement registering huts, `onUpgradeComplete`) | medium on updates | founding breaks | only public API used; pinned `[1.1.1420,)`; re-run the in-game founding check on every MineColonies update |
| R2 | A fake-player-owned colony behaves oddly (owner offline forever, permissions UI) | medium | cosmetic or protection issues | owner removed from subscribers; real players get MineColonies' default Neutral rank (cannot break blocks) |
| R3 | Real AI colonies have citizens without food when a player is near (MineColonies simulates them for real) | medium | starving citizens visible | town life (Phase 1+) gives hungry citizens bread paid from the abstract food stock; warehouses are deliberately not stocked (stock stays abstract) |
| R4 | Raids in AI colonies (MineColonies raids active colonies) | medium | buildings damaged while the player watches | allowed (it is MineColonies' world); the next sleep sync copies the real state |
| R5 | Mixed styles when a pack lacks a hut | high for some packs | looks patchy | fallback order: culture packs, then Minecolonies Original |
| R6 | Terrain fill/clearing looks rough on slopes | medium | cosmetic | roughness limit 3.5, max fill 8, 9 candidate centres |
| R7 | Save growth from rejected-region records | low | small | one short string per region; could be compacted later |
| R8 | Chunk loads during a paste if the player leaves mid-founding | low | brief load | one founding at a time; Structurize finishes in seconds |
| R9 | Unexplored check misses chunks a player only flew over | by design | a settlement may appear in land seen from far | threshold is time spent (1 minute), as Scott chose |
| R10 | The Nations page extends MineColonies' `AbstractWindowTownHall` (a core class, not API) and loads into its book layout | medium on updates | the tab or page stops opening | every hook is wrapped so a failure only logs and MineColonies' own window keeps working; `/colonynations diplomacy` and talking in person do not need the page |
| R11 | Friend rank from open borders is MineColonies' stock Friend rank (includes hitting citizens) | low | a player with open borders can hurt townsfolk | hurting townsfolk still costs standing ([10](10-player-relations.md)), which ends the treaty when it falls far enough |
| R12 | Caravans put goods straight into warehouse racks (Phase 4); MineColonies' warehouse bookkeeping might not see them until its next scan | low | couriers notice delivered goods late | the request system is told after each arrival (`onColonyUpdate`); racks are the same blocks couriers fill |
| R13 | An AI town trades from its abstract stock, also while its real colony is awake (its real warehouse is never stocked, R3) | by design | what you see in their warehouse does not match the market | the market page shows the abstract stock's effect directly (available lots, room); `/colonynations trade market <town>` prints the stock |
| R14 | Event happiness uses a modifier id MineColonies does not know; it drops it when a citizen loads and its happiness window does not list it | certain | the effect is invisible in MineColonies' window and gone for up to a minute after a load | re-applied every minute from Colony Nations' save; the chat card and event page say what it does; `eventColonyHappiness` turns it off |
| R15 | Tools, seeds and saplings for AI towns are made from nothing ([16](16-tools-and-planting.md)) | by design | a player could farm AI towns' workers for tools | unasked tools capped at iron (`providedToolMaxLevel`); killing a townsperson costs standing; everything switchable in `provisioning` |
| R16 | Fields are pasted next to farmers inside the claim | medium | a field on ground the player wanted, or none where the claim is crowded | only inside the AI town's own claim, clear of buildings; `aiFieldsPerFarmer` 0 stops it |

## Open questions for Scott

- **Q1 Colony Trade overlap.** Keep the two mods separate with the same caravan rules (recommended), or later fold Colony Trade's routes into Colony Nations?
- **Q2 Density.** Default one settlement per 1500×1500 region and none within 1000 blocks of spawn (spec default). Fine for your world?
- **Q3 Player colonies.** Closed by spec 02 (2026-12-06): "a player's colonies now form one faction" (`factions.playerColoniesFormOneFaction`, default on; `groupPlayerColonies` is no longer read). See [factions/design.md](factions/design.md) section 2.2.
- **Q4 Marriage alliances.** Colony Relations handles relationships inside one colony. A marriage between your leader and an AI leader needs cross-colony support there. Build that in Colony Relations (Phase 3 here), or drop marriage alliances?
- **Q5 Hostile rank.** Keep `mapHostileRank` off (hostile nations only embargo and protest, guards never attack you), or turn it on?
- **Q6 Currency.** Emeralds (spec default) unless Trade Post is added.
- **Q7 Letters.** The spec has a second channel, letters through a Messenger building or Postbox. Phase 3 has envoys from the Town Hall and talking in person. Build the Postbox (a new block), or leave it out?
- **Q8 Map.** The spec's world map of known nations is not built. Options: a nations layer on MineColonies' colony map, Xaero waypoints for known towns, or neither.
- **Q9 Envoy as a citizen.** Envoys are abstract (travel time and road risk, no citizen leaves). A real citizen could be marked "away" for the trip without walking. Wanted?
- **Q10 Visible caravans.** Caravans are abstract (whole days on the road, loss rolled when they leave). Show a cart or pack animals near your colony when one arrives, or keep them abstract?
- **Q11 Barter.** Phase 4 trades for currency only. Add swapping goods for goods at the two prices, or leave it out?
- **Q12 Trade Post coins.** Trade Post is not in the pack and its coin's item id could not be confirmed, so `tradePostCoinItem` is empty and emeralds are the currency. Add Trade Post, or stay with emeralds?
- **Q13 Project structures.** Joint projects are simulated (no blocks placed). Build real structures at the site (needs blueprints for 8 projects and a builder), or keep them abstract?
- **Q14 Morale and defense for your colony.** The market fair, monument, watchtowers and fortress only help the AI town. Also give your colony a happiness or guard bonus (needs MineColonies core calls), or leave it?
- **Q15 Event pace.** One event a week on average while you are online (`eventFrequency` 1), at most 2 waiting. More, fewer, or also while you are offline?
- **Q16 AI politics pace.** AI nations decide 5 times less often than you can send envoys (`aiDecisionMultiplier` 5). In the 100-day test about 160 treaties were signed among 67 nations and no pair turned Hostile. Livelier (lower multiplier, more incidents) or calmer?
- **Q17 War.** Hostile AI pairs only embargo each other (and post `HostilityEvent`). Should AI nations ever fight (raids between towns, towns changing hands), or stay at embargoes?
- **Q18 More growers.** AI towns build farmers and foresters, but no plantation (sugar cane, cactus, bamboo, ...) or florist. The planting rules already cover both. Add them to the village and town templates, or keep AI towns to fields and forests?

## Unverified

- War 'N Taxes on 1.21.1 NeoForge: I cannot confirm this.
- Dynasty internals: no source available.
- The founding pipeline has compiled in CI but has not been run in game yet.
