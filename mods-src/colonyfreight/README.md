# Colony Freight (`colonyfreight`)

A logistics addon for MineColonies 1.1.1420 on NeoForge 1.21.1 (Arcanus Ex Machina personal build).
Goal: a tiered distribution network, a Dispatcher with a task board, courier specializations and player tools.
This is **Phase 1**: task board, Dispatcher seat, priority classes with aging, player priority rules, KPIs.

## What Phase 1 does in game

1. Every courier task (deliveries, pickups, Postbox orders) appears on a task board with a priority class
   (Critical / High / Normal / Low) and a reason. Waiting tasks gain priority over time so nothing starves.
2. Seat a Dispatcher (`/colonyfreight dispatcher candidates`, then `dispatcher set <id>`). With a Warehouse at
   level 2+, the Dispatcher reorders the front of the Warehouse queue every 1-10 seconds (better Intelligence and
   Adaptability = faster and deeper), and Critical tasks get MineColonies' highest aging priority.
3. `/colonyfreight status` shows backlog and mean / 90th-percentile lead time for the last day and week.
4. `/colonyfreight mode vanilla` switches a colony back to MineColonies' own behaviour at any time.

It never takes requests or items away from MineColonies, so removing the jar leaves the colony working.
Known limit: a far-away Critical task can still lose to nearby routine work in a short queue (docs/03 3.1).

## Build

CI (`.github/workflows/colonyfreight.yml`) builds against the pack's exact jars through CurseMaven and uploads the
`colonyfreight-jar` artifact. Locally: `gradle build` with Java 21.

## Docs

`docs/00-ground-truth.md` (Phase 0 report) to `docs/09-open-questions.md`. MineColonies asks addon authors not to
patch its internals; this addon uses no Mixins or reflection (docs/00 section 10).
