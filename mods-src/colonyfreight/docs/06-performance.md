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

## Phase 2 cost model

Per Warehouse per Dispatcher interval: batching O(Q log Q + P * Q) for P pickups (nearest-pickup search is a
linear scan), scoring B batches x C couriers, greedy O(B * C), swaps O(passes * A^2) for A <= managed (<= 11)
assignments. Target colony estimate (**not measured**): Q <= 60, C = 15, B <= 30: about 450 scores plus at most
2 x 121 swap checks, each a few dozen floating-point operations. Reading a courier's queue token costs one
`serializeNBT` of the job the first time per job object, then it is cached.

## Budget enforcement

`FreightScheduler` spends at most `tickBudgetMicros` (default 1000) per server tick across colonies, round-robin.
A single colony scan is not split; if one scan alone is longer than the budget it overruns once per interval
(risk R4). `/colonyfreight status` shows the last measured scan time in microseconds so this can be checked in
Scott's real world.

Measured in the Phase 6b benchmark (docs/08; 62 citizens, 8 couriers, Dispatcher seated): mean 0.005 ms per tick at
normal load and 0.008 ms at heavy load, but single passes reached 13.1 ms and 19.3 ms, and 136 of 243,259 ticks (normal) and 636 of 263,999 (heavy)
went over the 1 ms budget. R4 is real: a Dispatcher pass needs to be split across ticks to hold the budget.

After the follow-up fix (docs/08, 3 runs per mode): the slowest single tick per run was 11.9-13.9 ms at normal load
and 18.7-40.8 ms at heavy load, with 119-147 and 710-817 ticks over the budget per run. The fix changed how work is
assigned, not how a pass is timed, so R4 is unchanged and is the next thing to fix.

## Measurement plan

- In game: `/colonyfreight status` after a few minutes in the main colony; target < 200 microseconds per scan.
- Spark profiler (if installed) on `FreightScheduler.onServerTick` during a builder-heavy period.
- Benchmark harness (Phase 6, docs/08) records tick cost for vanilla vs Colony Freight.
