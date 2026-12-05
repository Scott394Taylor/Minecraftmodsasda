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

Both colonies need a warehouse. Warehouse chunks of the partner colony are loaded on demand, so distant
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
- The page layout lives at `assets/minecolonies/gui/townhall/colonytrade_layouttrade.xml` because MineColonies
  loads town hall pages from its own namespace.

## Building

CI builds it on every PR (`.github/workflows/colonytrade.yml`) and uploads the jar as the `colonytrade-jar`
artifact. Locally: `gradle build` with Gradle 8.14 and Java 21 (no wrapper jar is committed, per repo rules).
It compiles against the exact MineColonies, BlockUI, Structurize and Domum Ornamentum files pinned in
`pack/manifest.json`, fetched through CurseMaven.
