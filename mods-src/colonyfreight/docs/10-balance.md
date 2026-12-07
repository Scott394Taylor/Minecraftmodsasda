# 10 — Balance pass (Phase 6)

What this pass is: every tuning default checked against the math in docs/02-03, with the KPI that shows when it is
wrong. What it is not: tuning from play data. Nothing has been played in game yet, so no default was changed on
a guess. Real tuning uses the benchmark (Phase 6b, docs/08) and Scott's own KPI page.

## Changed in Phase 6

| Setting | Was | Now | Why |
| --- | --- | --- | --- |
| `kpi.samples` | 2048 | 8192 | The KPI page shows 7 days. 2048 finished tasks cover 7 days only up to 2048 / 7 = 292 tasks a day; 8192 covers 1170 a day. Each sample is 4 numbers, so 8192 samples are a few hundred KB in the save at most |

## Changed after the Phase 6 benchmark

| Setting | Was | Now | Why |
| --- | --- | --- | --- |
| `assignment.fillAhead` (new) | Phase 2 always filled queues ahead | false | Filling ahead put 6 tasks on one courier while others idled, and left planned work in sleeping couriers' queues (docs/08, causes). Watch: utilization spread between couriers, lead time p90 |
| `waveStacks` | 8 | 16 | With 8, builder orders took 425 s on average against 223.9 s with the addon off (one benchmark run, run 47592849308, before this change). Watch: builder lead time, backlog of other huts while a builder order runs |

## Checked, kept

| Setting | Default | Check | Watch on the KPI page |
| --- | --- | --- | --- |
| Class bases (code) | Critical 3000, High 2000, Normal 1000, Low 0 | 1000 apart, so aging (cap 1500) lets a class pass the next one up but never two | On time per class |
| `agingStepTicks` / `agingPerStep` / `agingCap` | 600 / 50 / 1500 | A Normal task passes a fresh High one after (2000 - 1000) / 50 x 600 = 12000 ticks = 10 min; a Low task passes a fresh Normal one after 10 min and never passes High; Critical is never passed by aging (1000 + 1500 < 3000) | Lead time p90 (starving Low work shows up here) |
| `pinBonus` | 500 | A pinned task jumps half a class at once. A pinned, fully aged High task (2000 + 1500 + 500 = 4000) can pass a fresh Critical one: a pin is the player's choice, like player rules beating Critical (docs/09 Q4) | - |
| `scoreWeights` | 1.0, 1.0, 0.5, 0.5, 0.2, 0.3, 0.3 | Priority and travel are scaled to about 1 for a typical batch (docs/03 4.1 worked example: +6.150 priority vs -2.0 travel for 200 blocks), so the other terms only break near-ties | Blocks per stack, utilization |
| `weightPair` | 0.3 | Same size as the skill term. Travel costs 1.0 / 100 = 0.01 per block, so a spouse pairing (0.5 x 0.3 = +0.15) is worth 15 blocks of walking: it decides between nearly equal couriers but never sends one much further | Blocks per stack |
| `backhaulMax` / `backhaulRadius` | 2 / 16 blocks | A pickup on the way back costs at most about 2 x 16 = 32 extra blocks | Blocks per stack |
| `shortHoldTicks` | 1200 (1 min) | A delivery whose rack is short waits 1 minute for a refill before MineColonies takes over | Stockouts |
| `dockUrgentFill` | 0.75 | Put-away turns High with a quarter of the Dock still free, so arrivals keep fitting | Warehouse fill, stockouts |
| `onTimeTargetSeconds` | 30, 120, 300, 1200 | Targets from the spec's KPI table (docs/04); they only change the On time KPI, never dispatching | On time |
| `courierMaxBlocksPerTick` | 0.6 | Citizen walking speed is about 0.3 blocks per tick (UNVERIFIED for 1.21.1: not measured); 0.6 leaves room for sprint and stairs while catching teleports | Blocks per stack |
| `ledgerMaxEntries` | 5000 | Enough for 7 days at 714 deliveries a day; busier colonies keep fewer days, so the Map's routes cover less than 7 days there | - |

## Known limits of the numbers

- Lead time starts when Colony Freight's board first sees a task (scan interval 22-200 ticks), not when the hut
  asked, so it reads up to 10 s short.
- Distance is measured between position samples (one per scan), so a winding walk counts as a straight line.
- Utilization counts a courier as busy when its queue is not empty, including the walk back to the Warehouse.
