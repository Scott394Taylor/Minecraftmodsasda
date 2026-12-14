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
Since 0.6.1 a Dispatcher scan is a `DispatchService.Pass` of steps: setup (rules, reservation book), then per
Warehouse couriers, classify, stock check, plan (batch and solve), apply, reorder and observe, then board, KPIs and
events. A tick runs steps while the next one is expected to end within the budget (`StepClock`: a moving average of
each step kind's cost) and the next tick resumes the pass. Stock scans and district rebuilds are units of their own
and also wait for the next tick when the budget is spent. A colony visit always does its first unit of work, so
every colony progresses; that one unit is the only thing that can pass the budget.

Steps in one tick behave exactly like the old single scan. When a pass spans ticks: apply skips a courier that took
Warehouse work by itself since the plan, re-checks every rack delivery against live rack stock and what couriers are
sent for (so the Phase 3 rule still holds at the moment of the move), and skips tokens that left the queue; reorder
classifies tokens that arrived after classify; a pass older than 200 ticks (colony unloaded mid-pass) is dropped and
a fresh one starts. `/colonyfreight status` shows the last finished pass's total time in microseconds.

`PassProfile` times every step and each colony visit ("busy tick": a tick in which Colony Freight did work for the
colony), notes visits that overlapped a garbage collection or came before the JIT warmed up (first 50), and the
benchmark report carries the summary (`colonyFreightProfile`).

### Measured (benchmark, 62 citizens, 8 couriers, Dispatcher seated, 10 in-game days)

Each mode ran on its own GitHub runner; runner speed differs between runs, so compare ranges, not single numbers.

| Busy ticks | Before the split (run 47889008768, 1 run) | Split (run 47889956825, 3 runs) | Split + step clock (run 47891220244, 3 runs) |
| --- | --- | --- | --- |
| Over 1 ms, normal load | 2.7% (38 of 1,413) | 2.3-3.7% | 1.3-2.6% |
| Over 1 ms, heavy load | 9.7% (151 of 1,554) | 5.8-10.8% | 2.8-5.6% |
| Median, normal / heavy | 0.31 / 0.68 ms | 0.30-0.32 / 0.65-0.67 ms | 0.28-0.34 / 0.66-0.77 ms |
| 99th percentile, normal / heavy | 1.42 / 1.75 ms | 1.16-1.34 / 1.14-1.25 ms | 1.07-1.26 / 1.18-1.36 ms |
| Slowest, normal / heavy | 6.6 / 11.4 ms | 4.5-8.8 / 5.6-9.9 ms | 4.9-5.6 / 5.9-15.0 ms |

Before the split, three earlier runs (47595006568, tick-level only) had slowest ticks of 11.9-13.9 ms (normal) and
18.7-40.8 ms (heavy).

What is left: in 1-6% of busy ticks Colony Freight still passes 1 ms, by a little in most (99th percentile about
1.2 ms), and a few single steps per run take 5-15 ms although the same steps average 0.02-0.14 ms. Most of those
did not overlap a garbage collection (`maxWithoutGcMs` equals the maximum in 4 of 6 runs). I cannot confirm their
cause; on shared CI runners the server thread can be descheduled, which would look like this. Splitting single steps
further (classify or solve in chunks) is possible but was not done: the steps are already small on average, and an
outlier of that kind would hit any chunk. Deviation D33.

## Measurement plan

- In game: `/colonyfreight status` after a few minutes in the main colony; target < 200 microseconds per scan.
- Spark profiler (if installed) on `FreightScheduler.onServerTick` during a builder-heavy period.
- Benchmark harness (Phase 6, docs/08) records tick cost for vanilla vs Colony Freight.
