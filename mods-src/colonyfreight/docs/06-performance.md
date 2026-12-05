# 06 — Performance

Budget (spec): < 1 ms per tick for a 150-citizen colony with 15 couriers.

## Phase 1 cost model

One colony scan visits each token in each Warehouse queue once and each courier's own queue once:
O(Q + C*q) request lookups (hash map in MineColonies' request handler), one building lookup per task (hash map by
position), classification O(1) per task, one sort of the queue O(Q log Q), and one pass over citizens for the
starving count O(N).

Rough expected numbers for the target colony (estimate, **not measured yet**): Q <= 60 queued tasks, 15 couriers
with <= 5 tasks each, 150 citizens: ~135 task lookups + 150 citizen reads + a 60-element sort, roughly tens of
microseconds on a desktop CPU. Scans happen once per 22-200 ticks per colony, not every tick.

## Budget enforcement

`FreightScheduler` spends at most `tickBudgetMicros` (default 1000) per server tick across colonies, round-robin.
A single colony scan is not split; if one scan alone is longer than the budget it overruns once per interval
(risk R4). `/colonyfreight status` shows the last measured scan time in microseconds so this can be checked in
Scott's real world.

## Measurement plan

- In game: `/colonyfreight status` after a few minutes in the main colony; target < 200 microseconds per scan.
- Spark profiler (if installed) on `FreightScheduler.onServerTick` during a builder-heavy period.
- Benchmark harness (Phase 6, docs/08) records tick cost for vanilla vs Colony Freight.
