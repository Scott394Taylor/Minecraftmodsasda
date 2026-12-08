# Colony Freight (`colonyfreight`)

A logistics addon for MineColonies 1.1.1420 on NeoForge 1.21.1 (Arcanus Ex Machina personal build).
Goal: a tiered distribution network, a Dispatcher with a task board, courier specializations and player tools.
This is **Phases 1 to 6a**: task board, Dispatcher, priority classes with aging, player priority rules, KPIs,
and direct assignment of batched trips to MineColonies' own couriers with roles, backhaul and large-order waves,
stock reservations per rack, storage zones and advice, a movement ledger and daily cycle counts,
all controlled from a Dispatch tab in the Warehouse window; plus districts and a new **Depot** building that
keeps forward stock near the huts that use it; plus a **Freight Dock** that receives caravan and bulk freight
and has couriers put it away, and optional links to the other Colony addons.

## What it does in game

1. Every courier task (deliveries, pickups, Postbox orders) appears on a task board with a priority class
   (Critical / High / Normal / Low) and a reason. Waiting tasks gain priority over time so nothing starves.
2. Open the Warehouse and pick the **Dispatch** tab (map icon). Seat a Dispatcher on its Dispatcher page (or
   `/colonyfreight dispatcher candidates`, then `dispatcher set <id>`). With a Warehouse at level 2+, the Dispatcher reorders the front of the Warehouse queue every 1-10 seconds (better Intelligence and
   Adaptability = faster and deeper), and Critical tasks get MineColonies' highest aging priority.
3. Phase 2: the Dispatcher puts whole trips straight into couriers' own queues: same-destination deliveries
   together, pickups near the destination on the way back, pickup loops, at most 16 stacks of one big order in
   flight at a time, Critical work slotted in right after a courier's current task. Give couriers roles on the
   tab's Couriers page or with `/colonyfreight courier <id> runner|hauler|collector|generalist`.
4. The tab's header (or `/colonyfreight status`) shows backlog and mean / 90th-percentile lead time.
5. Phase 3: the Dispatcher never sends two couriers for the same stack in a rack (a delivery whose rack is short
   waits as "waiting for stock"). The tab's Stock page shows rack fill, fast and slow movers, advice for rack zones
   (`/colonyfreight zone food` while looking at a rack), and what the daily count found missing.
   `/colonyfreight stock`, `count` and `ledger` show the same in chat.
6. Phase 4: build a **Depot** (hut block in MineColonies' huts tab; style pack "Colony Freight" in the build
   tool, levels 1-5, 2 to 14 racks). The colony is split into districts automatically (about 12 huts each; see
   `/colonyfreight district list`, draw your own with `district set <name> <corner> <corner>`). The Depot stocks
   what its district uses most (or what you set with `/colonyfreight depot stock <min> <max>` holding the item),
   restocks from the Warehouse through normal MineColonies requests, and serves huts in its district before the
   Warehouse does. Its window shows each stocked item.
7. Phase 5: build a **Freight Dock** (hut block in the huts tab; levels 1-5, 4 to 26 racks, a loading bay
   instead of a door). Freight handed over by a caravan mod, another mod, or `/colonyfreight dock receive` (the
   stack in your hand) lands in its racks; so does anything you, a hopper or a Create funnel put in. The Dock then
   asks for a courier pickup and the Dispatcher shows it as "put away" (High when the Dock is 75% full).
   `/colonyfreight dock info` and the Dock's window show what is staged and what arrived. Couriers who are
   MineColonies spouses are preferred on the same destinations.
8. Phase 6: the Dispatch tab gets four more pages: **KPIs** (lead time, on-time rate, backlog, courier
   utilization, blocks per stack, stockouts, Warehouse fill, count discrepancies, each with a 7-day bar chart;
   also `/colonyfreight kpi`), **Rules** (change or remove priority and Depot stock rules), **Zones** and a
   **Map** of districts, buildings and the busiest routes. Tasks can be filtered, pinned, moved to the next
   courier or cancelled, and show an ETA. Every other hut gets a **Deliveries** tab with its expected wait and its
   open courier tasks.
9. "Switch to vanilla" on the tab (or `/colonyfreight mode vanilla`) returns a colony to MineColonies' own
   behaviour at any time.

Everything goes through MineColonies' own request system (the Depot answers requests the way the Warehouse
does), so removing the jar leaves the colony working. With Depots or Freight Docks built, empty and deconstruct them first: without the mod
their hut blocks disappear with whatever is in the hut block itself (the racks and their items stay), and
MineColonies resets its request system once (docs/07 R19).
Phases 5 and 6 are not yet tested in game either, and the links to Colony Trade, Minds, Relations and Nations need small
changes in those mods before they do anything (docs/07). Phase 4 is not yet tested in game: the Depot blueprints were generated by a script and checked against
Structurize's format, but not yet placed with the build tool (docs/05).
Phase 2 is built to remove Phase 1's limit (a far-away Critical task losing to nearby work); not yet checked in game.
Roles change which work a courier gets, not how much it carries (docs/03 section 6).

**Benchmark (Phase 6b, docs/08):** on GitHub Actions, 10 in-game days, 62 citizens, 8 couriers, 3 runs per mode.
At normal load a seated Dispatcher now gives the same mean lead time as plain MineColonies (265.8 s vs 268.4 s; the
first version was 75% slower), and at heavy load it completes 5.4% more orders, with builder orders taking less than
half as long. The target (30% lower lead time) is missed. Since 0.6.1 a Dispatcher pass is spread over several ticks to stay
within Colony Freight's 1 ms budget per tick; in the benchmark 94-99% of ticks with Colony Freight work stay within
it, and the slowest single tick per run was 4.9-15.0 ms (it was up to 40.8 ms before; docs/06). A colony without a seated
Dispatcher keeps MineColonies' own courier behaviour. Five GameTests (reservations, preemption, vanilla toggle, addon
removal, Depot restock) pass.

**Days (0.6.2):** Colony Freight's days follow the sun, like Colony Nations': a slept night starts a new day for the
KPIs, the daily count and every "last N days" window; with the daylight cycle off the days stand still. Lead and wait
times still count game ticks, so sleeping never makes a task look late (docs/09 D34).

## Build

CI (`.github/workflows/colonyfreight.yml`) builds against the pack's exact jars through CurseMaven and uploads the
`colonyfreight-jar` artifact. Locally: `gradle build` with Java 21.

## Docs

`docs/00-ground-truth.md` (Phase 0 report) to `docs/10-balance.md`. MineColonies asks addon authors not to
patch its internals; this addon uses no Mixins or reflection (docs/00 section 10).
