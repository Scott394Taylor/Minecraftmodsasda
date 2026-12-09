# Colony Trade (`colonytrade`)

In-house NeoForge 1.21.1 addon for MineColonies in the Arcanus Ex Machina pack.

## What it does

1. **Several colonies per player.** MineColonies normally refuses to found a second colony once you own one.
   With this mod, right-clicking a newly placed (unclaimed) town hall while you already own a colony opens a
   *Found another colony* window instead. The same checks MineColonies makes still apply (within 15 blocks,
   world-spawn distance limits, minimum distance to other colonies). The limit is `maxColoniesPerPlayer`
   (default 5). Sneak + right-click with an empty hand to get MineColonies' normal window (delete/abandon).
2. **Trading between your colonies from the town hall.** Every town hall window gets a **Trade** bookmark.
   On that page you pick a partner colony, an item from this colony's warehouse to send and/or an item from the
   partner's warehouse to receive, set amounts and press **Trade**. Items move directly between the two
   warehouses (hut block + racks). A trade is all-or-nothing: stock and free space on both sides are checked first.

3. **Passive supply routes with caravans.** On the Trade page, **Routes** opens the Supply Routes page. Switch on a
   route from another of your colonies and choose what it covers (**Build** materials, **Gear** = tools/weapons/armour,
   **Food** and fuel). Every minute the route looks at what this colony's workers are waiting for (MineColonies requests
   it could not fill itself, i.e. the ones that would otherwise land in your hands), loads whatever the supplier's
   warehouse has of it onto one caravan (no carrying limit) and sends it off. One caravan per route is on the road at a time.
   - Travel time: one Minecraft day per 1000 blocks between the town halls, proportional (500 blocks = half a day).
     Sleeping through the night moves caravans forward too.
   - Route type (land, sea, or land and sea) is worked out from the biomes on the line between the two town halls,
     without loading chunks.
   - A Caravan Trader walks out of the sending town hall towards the destination, and another walks into the
     receiving town hall on arrival, wherever those areas are loaded. The journey itself is simulated and saved with
     the world (`data/colonytrade_supply.dat`), so it keeps going when you're far away or quit.
   - On arrival the cargo goes into the receiver's warehouse and MineColonies is told, so its couriers take it to
     whoever asked. Anything that doesn't fit is left at the town hall.

4. **Crafter huts learn recipes on their own.** Every 30 seconds each colony looks at what its workers are waiting
   for that nobody can supply. If no hut knows how to make it, the mod finds a crafting or smelting recipe for it and
   adds it to a crafter hut that accepts it (the same check MineColonies uses when you teach a recipe) and still has a
   free recipe slot. When all suitable huts are full, nothing more is added and you get a chat message.
   Learned recipes are normal player-style recipes: they show in the hut's recipe list and can be removed there.
   Only vanilla Minecraft and MineColonies recipes are used (by recipe id, see `allowedRecipeMods`).
   Recipes that use their own result as an ingredient, or that break a storage block back into items, are skipped.
   For ingredients with options (e.g. any planks) the hut uses whichever option the colony's warehouse holds
   the most of (the first option if it has none).

Both colonies need a warehouse for trading and supply routes. Warehouse chunks of the partner colony are loaded on demand, so distant
colonies can trade. Every trade and founding is written to `logs/latest.log` with the `[colonytrade]` prefix.

## Config (`saves/<world>/serverconfig/colonytrade-server.toml`)

| Key | Default | Meaning |
|---|---|---|
| `colonies.maxColoniesPerPlayer` | 5 | Colonies one player may own (1 = vanilla MineColonies) |
| `trading.enableTrading` | true | Show the Trade tab and allow trades |
| `trading.allowCrossDimension` | true | Allow trades between dimensions |
| `trading.maxTradeDistance` | 0 | Max blocks between town halls, 0 = unlimited |
| `trading.transportLossPercent` | 0 | Percent of each shipment lost in transit |
| `trading.maxListedItems` | 300 | Item types listed per warehouse in the window |
| `supplyRoutes.enableSupplyRoutes` | true | Allow passive supply routes |
| `supplyRoutes.blocksPerDay` | 1000 | Caravan speed in blocks per Minecraft day |
| `supplyRoutes.minTravelSeconds` | 30 | Shortest trip, for very close colonies |
| `supplyRoutes.dispatchIntervalSeconds` | 60 | How often a route checks for open requests |
| `supplyRoutes.showCaravanNpc` | true | Show the walking Caravan Trader |
| `supplyRoutes.notifyOwner` | true | Chat messages for caravans and learned recipes |
| `autoRecipes.autoLearnRecipes` | true | Let crafter huts teach themselves needed recipes |
| `autoRecipes.autoLearnIntervalSeconds` | 30 | How often each colony checks |
| `autoRecipes.autoLearnMaxPerRound` | 3 | Most recipes learned per colony per check |
| `autoRecipes.allowedRecipeMods` | `["minecraft", "minecolonies"]` | Only recipes from these mods are learned |

## How it hooks into MineColonies

No mixins or bytecode patches. MineColonies' maintainers state they don't support addons that patch their
internals, so this mod only uses:

- MineColonies' public API (`com.minecolonies.api`: `IColonyManager.createColony`, warehouses, racks, config),
- NeoForge events (`PlayerInteractEvent.RightClickBlock`, `ScreenEvent.Init.Post`),
- BlockUI's public `Loader` to add the bookmark, and a subclass of the town hall page class for the Trade page.

Known limits:

- MineColonies features that look up "the player's colony" (e.g. `/mc home`, hut-item tooltips outside a colony)
  use whichever owned colony MineColonies finds first.
- Items reserved by pending MineColonies requests can be traded away; the request system then re-requests them.
  A supplier colony can also ship items its own workers would have wanted.
- The caravan is not physically walked across the whole map (that would mean keeping every chunk on the way
  loaded); only its departure and arrival are shown. Supply routes work within one dimension.
- The page layout lives at `assets/minecolonies/gui/townhall/colonytrade_layouttrade.xml` because MineColonies
  loads town hall pages from its own namespace.

## Building

CI builds it on every PR (`.github/workflows/colonytrade.yml`) and uploads the jar as the `colonytrade-jar`
artifact. Locally: `gradle build` with Gradle 8.14 and Java 21 (no wrapper jar is committed, per repo rules).
It compiles against the exact MineColonies, BlockUI, Structurize and Domum Ornamentum files pinned in
`pack/manifest.json`, fetched through CurseMaven.
