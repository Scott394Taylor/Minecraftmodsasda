# 06. Performance plan

Target from the brief: 100+ citizens without TPS loss, measured on a mid-range PC running the client and the integrated server together (single player, CR-CM-3): server-thread average ≤ 0.5 ms and spikes ≤ 5 ms, and no frame hitch. A tick has 50 ms. MineColonies itself already spends a share of that; Colony Minds should stay under **0.5 ms per tick on average** with 100 citizens, and never add a single spike over **5 ms**.

**All numbers below are estimates from operation counts, not measurements.** They are there to show where the cost is and which knob bounds it. Real numbers come from the profiling step at the end.

## Where the work happens

| Work | Thread | Frequency | Bound by | Estimated cost (100 citizens, 1 colony) |
|---|---|---|---|---|
| Scheduler turn (needs, nearest citizen within 6 blocks, utility of 6 activities, text roll) | server | each citizen at most every `minTurnIntervalTicks` (200); at most `citizenBudgetPerTick` (4) turns per tick | both config values | O(N) distance check per turn ≈ 100 × ~20 ns + model ≈ 5 µs → 0.5 turns/tick × ~10 µs ≈ **5 µs/tick** |
| Queue refill | server | when the queue is empty | N | 100 small objects; ≈ 2 µs |
| Colony scan (minds, births, removed citizens, raid end, partner mirror, age rule over all edges) | server | every 100 ticks per colony | N + E (E = relationship edges) | E worst case N(N−1)/2 = 4950; each edge `getCivilian` × 2 + `isRelatedTo` ≈ 200 ns → ≈ 1 ms every 100 ticks, **≈ 10 µs/tick average, 1 ms spike** |
| Hazard map publish (copy of ≤ 4096 cells) | server | every 100 ticks | `MAX_CELLS` 4096 | ≈ 50 µs per publish |
| Threat cache (entities within 32 blocks) | server | per colony, refreshed at most every 20 ticks, only when a path is requested | 20-tick cache | one AABB entity query ≈ 20–100 µs per refresh |
| Path cost (`modifyCost` per explored node) | MineColonies' pathfinding thread, **not** the server thread | per node | MineColonies' own node limit | ≈ 30 block lookups from the job's `CachingBlockLookup` + a few map reads ≈ 1–2 µs/node. A 2000-node path costs 2–4 ms on the path thread, i.e. paths take longer to arrive, not lower TPS |
| Damage / block listeners | server | per event | event rate | O(1) map updates |
| Text event selection | server | per fired event (`chancePerTurn` 0.08, colony gap 200 ticks) | gap | ≤ 1 event per 200 ticks per colony; ≈ 20 µs each |
| Network: Mind snapshot | server → one client | when a player opens the Mind tab | player action | ≤ 64 lines, a few KB |
| Network: bubbles | server → tracking clients | per displayed line | colony gap | ≤ 1 packet per 200 ticks per colony |

Estimated total ≈ **0.03 ms/tick average, ≈ 1 ms worst spike** for one 100-citizen colony. Even if these guesses are off by 10×, they stay under the target. The path thread is the one place where the cost is real and noticeable (slower path arrival); the cost cap `E_max = 20` and MineColonies' node limit bound it.

## Design choices that keep it cheap

* Round-robin scheduler with a hard per-tick budget instead of per-entity ticking.
* Nothing reads the world from the path thread except through the path job's own block cache; the hazard memory and threats reach it as immutable snapshots.
* The dark check (block light) is off by default (`darkPenalty = false`) because it is the most expensive per-node read and its thread safety is unconfirmed (Open Q5).
* Relationship edges are only created by actual interactions, not for every pair.

## Known hot spot and the fix if profiling confirms it

The age-rule sweep in the colony scan is O(E) every 100 ticks. If profiling shows it, run it only on day change and when the scan sees a citizen's `isChild()` change (the data layer already blocks romance on every delta, so the sweep is only a safety net for old data).

## How to measure (step L3-8 of the test plan)

1. Install [spark](https://spark.lucko.me/) on the instance (CurseForge project `spark`; check whether the pack already has it, it often does).
2. `/spark profiler start --thread "Server thread" --thread "*pathfinding*"` (MineColonies names its path thread; exact name **UNVERIFIED**, use `--thread *` if unsure).
3. Play 10 minutes in the largest colony with all Colony Minds features on, then `/spark profiler stop --save-to-file`. Without the flag spark uploads the report to its web viewer; with it the report stays on the PC (flag checked in spark's source, `SamplerModule.java`, 2026-12-08; CR-CM-6).
4. In the report, filter by `com.aexm.colonyminds`. Pass: ≤ 0.5 ms/tick average on the server thread.
5. Repeat with `pathing.enabled = false`, `autonomy.enabled = false`, `relationships.enabled = false` to attribute cost.
