# Colony Freight (`colonyfreight`)

A logistics addon for MineColonies 1.1.1420 on NeoForge 1.21.1 (Arcanus Ex Machina personal build).
Goal: a tiered distribution network, a Dispatcher with a task board, courier specializations and player tools.
This is **Phases 1 to 3**: task board, Dispatcher, priority classes with aging, player priority rules, KPIs,
and direct assignment of batched trips to MineColonies' own couriers with roles, backhaul and large-order waves,
stock reservations per rack, storage zones and advice, a movement ledger and daily cycle counts,
all controlled from a Dispatch tab in the Warehouse window.

## What it does in game

1. Every courier task (deliveries, pickups, Postbox orders) appears on a task board with a priority class
   (Critical / High / Normal / Low) and a reason. Waiting tasks gain priority over time so nothing starves.
2. Open the Warehouse and pick the **Dispatch** tab (map icon). Seat a Dispatcher on its Dispatcher page (or
   `/colonyfreight dispatcher candidates`, then `dispatcher set <id>`). With a Warehouse at level 2+, the Dispatcher reorders the front of the Warehouse queue every 1-10 seconds (better Intelligence and
   Adaptability = faster and deeper), and Critical tasks get MineColonies' highest aging priority.
3. Phase 2: the Dispatcher puts whole trips straight into couriers' own queues: same-destination deliveries
   together, pickups near the destination on the way back, pickup loops, at most 8 stacks of one big order in
   flight at a time, Critical work slotted in right after a courier's current task. Give couriers roles on the
   tab's Couriers page or with `/colonyfreight courier <id> runner|hauler|collector|generalist`.
4. The tab's header (or `/colonyfreight status`) shows backlog and mean / 90th-percentile lead time.
5. Phase 3: the Dispatcher never sends two couriers for the same stack in a rack (a delivery whose rack is short
   waits as "waiting for stock"). The tab's Stock page shows rack fill, fast and slow movers, advice for rack zones
   (`/colonyfreight zone food` while looking at a rack), and what the daily count found missing.
   `/colonyfreight stock`, `count` and `ledger` show the same in chat.
6. "Switch to vanilla" on the tab (or `/colonyfreight mode vanilla`) returns a colony to MineColonies' own
   behaviour at any time.

It never takes requests or items away from MineColonies, so removing the jar leaves the colony working.
Phase 2 is built to remove Phase 1's limit (a far-away Critical task losing to nearby work); not yet checked in game.
Roles change which work a courier gets, not how much it carries (docs/03 section 6).

## Build

CI (`.github/workflows/colonyfreight.yml`) builds against the pack's exact jars through CurseMaven and uploads the
`colonyfreight-jar` artifact. Locally: `gradle build` with Java 21.

## Docs

`docs/00-ground-truth.md` (Phase 0 report) to `docs/09-open-questions.md`. MineColonies asks addon authors not to
patch its internals; this addon uses no Mixins or reflection (docs/00 section 10).
