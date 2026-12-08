# 02 — Workstream A: pathing and environmental hazards

## What MineColonies already does (so we do not redo it)

From `00-ground-truth.md`:

* Fire, campfire, magma, sweet berry bush, powder snow, lava cauldron, and anything in `#minecolonies:dangerousblocks` are **impassable** for citizens (`PathfindingUtils#isDangerous`).
* Swimming costs 4 per node and 24 to enter water; drops cost `|dY|³`; road blocks cost 1/6.
* Citizens run from `Monster`s within 5 blocks (`EntityAICitizenAvoidEntity`), go home during raids (`CitizenAI` → SLEEP), idle in rain unless allowed to work, and float (`EntityAIFloat`).
* Stuck handling escalates to a teleport (`PathingStuckHandler`, `withTeleportOnFullStuck`). Block breaking and ladder placing exist but are **not enabled for citizens**, which already satisfies "never destroy player builds".

So Workstream A adds **costs** where MineColonies only has walls, a **memory**, **earlier and smarter reactions**, **reports**, and **visible stuck escalation**.

## A0. Zero-code part: the dangerous-blocks tag

Colony Minds ships `data/minecolonies/tags/block/dangerousblocks.json` with `"replace": false` adding `minecraft:cactus` and `minecraft:wither_rose`. Datapack tags merge, so this only adds. These become impassable like magma. Players can extend the tag with their own datapack. This works even when Pathfinding Edition is installed (it still calls `PathfindingUtils#isDangerous`, though it has a Mixin on `PathfindingUtils`, so this is **UNVERIFIED** with it installed).

## A1. Hazard-aware path costs

### Hook

`IPathNavigateRegistry.getInstance().registerNewPathNavigate(mob -> mob instanceof AbstractEntityCitizen, HazardAwareNavigator::new)`.

`HazardAwareNavigator extends MinecoloniesAdvancedPathNavigate` overrides only:

* `protected PathResult<PathJobMoveToLocation> walkTo(BlockPos, double, boolean)`: same body as MineColonies' (Ground Truth §2) but constructs `HazardPathJobMoveToLocation` and attaches a `HazardContext` captured **on the server thread**.
* `public void setStuckHandler(IStuckHandler)`: wraps whatever MineColonies passes in `EscalatingStuckHandler` (A5).

`HazardPathJobMoveToLocation extends PathJobMoveToLocation` overrides `modifyCost(...)` and calls `HazardCostModel`. Because `modifyCost` runs on MineColonies' pathfinding thread, the model reads only: the block states MineColonies passes in, `cachedBlockLookup` (the job's own cache), and the immutable `HazardContext`.

### HazardContext (built on the server thread in `walkTo`)

| Field | Source |
|---|---|
| `hazardMemory` | immutable snapshot of the colony's `HazardMap` (A2), published through a `volatile` reference |
| `threats` | list of `(x, y, z, radius, weight)` for hostile mobs and primed TNT / swelling creepers within 32 blocks, refreshed by the scheduler at most once every 20 ticks per colony |
| `night`, `thunder` | `level.isNight()`, `level.isThundering()` at job start |
| `riskMultiplier` | from health, armour, traits and job (below) |
| `isGuard` | `IJob#isGuard()` |

### Cost formula

For a node at `(x, y, z)` with feet block `state`, ground block `below`, previous node `parent`:

```
extra = min(E_max, M × Σ wᵢ·hᵢ)
cost' = cost + extra
```

| Term hᵢ | Definition | Default wᵢ |
|---|---|---|
| `h_adjDanger` | number of the 4 horizontal neighbours at feet level that are dangerous (`isDangerous`) or lava | 2.0 |
| `h_lavaNear` | 1 if any block within 2 (horizontal) at feet or ground level is lava | 6.0 |
| `h_deepWater` | 1 if `state` is water and the block above is water too (head under water) | 3.0 |
| `h_flowingWater` | 1 if `state`'s fluid is water and not a source | 2.0 |
| `h_fall` | `max(0, parent.y − y − 3)²` (drop beyond 3 blocks; MineColonies' own `dropCost` already charges `|dY|³`) | 1.5 |
| `h_suffocation` | 1 if the block two above is a `FallingBlock` (sand, gravel) over air | 2.0 |
| `h_crops` | 1 if `below` is farmland or `state` is a crop | 4.0 |
| `h_dark` | 1 if `night` and the block light at the node is < 7 (**off by default**: light reads off the server thread are not proven safe, UNVERIFIED) | 1.0 |
| `h_storm` | 1 if `thunder` and the node is at or above the motion-blocking heightmap (open sky); heightmap reads off-thread are UNVERIFIED, so this uses the `canSeeSky` result cached per 16×16 column in the context instead | 1.0 |
| `h_threat` | `Σ over threats: max(0, 1 − d/r)` where `d` is distance node→threat, `r` its radius (8 for hostiles, 7 for creepers/TNT) | 8.0 (creeper/TNT entries carry their own weight 15.0) |
| `h_memory` | heat of the node's cell in the hazard memory snapshot, 0..1 | 10.0 |

`E_max = 20` (config). It keeps one very bad node from dominating the search; MineColonies' own `PathingOptions.MAX_COST` is 25 for a single step.

**Risk multiplier `M`:**

```
M = (1 + 0.8·(1 − hp/maxHp)) × (1 − 0.25·armorFraction) × traitFactor × jobFactor
armorFraction = min(1, armorValue / 20)
traitFactor   = 1.4 if cautious, 0.7 if bold, else 1.0
jobFactor     = 0 for h_threat if isGuard (guards walk toward danger), otherwise 1
```

Example: a citizen at half health (`hp/maxHp = 0.5`), no armour, cautious, one node next to a cactus and 4 blocks from a zombie (r = 8): `M = 1.4 × 1.4 × 1 = 1.96`; `Σ = 2·1 + 8·(1 − 4/8) = 6`; `extra = min(20, 11.76) = 11.76`. That node now costs about 12.8 instead of about 1, so A* routes around unless the detour is longer than ~12 nodes.

**Why additive and capped:** every term is ≥ 0, so the A* heuristic (distance) stays admissible and MineColonies' search limits still hold. Rejected alternative: multiplying cost, which turns road nodes (1/6) into near-free hazard nodes.

### Route preference (A6)

MineColonies already prices road blocks at 1/6 of a normal step (`onPathCost`). Colony Minds does not change that. `h_crops` adds the crop penalty; `h_dark` (when enabled) adds the lit-route preference.

## A2. Colony hazard memory

`HazardMap` per colony:

* Cell = 2×2×2 blocks, key `BlockPos.asLong(x>>1, y>>1, z>>1)`, stored in a fastutil `Long2ObjectOpenHashMap<Cell>`.
* `Cell { float heat; long lastUpdateGameTime; byte causeMask; short incidents; long reporters (bitset of up to 64 citizen-id hashes) }`.
* Read-time decay: `heat(t) = heat₀ × 0.5^((t − t₀) / halfLife)`, `halfLife = 72000` ticks (3 Minecraft days, config).
* Inputs (server thread):

| Event | Heat added | Cause bit |
|---|---|---|
| Citizen hurt (`LivingDamageEvent.Post`, damage `d`, max health `H`) | `min(1, d/H) × 0.5` | from damage type: fire/lava, drowning, fall, mob, explosion, other |
| Citizen died there (`CitizenDiedModEvent`) | 1.0 | as above |
| Stuck level ≥ 4 at the cell (A5) | 0.3 | stuck |

* Cleared when the area changes: `BlockEvent.BreakEvent`, `BlockEvent.EntityPlaceEvent`, `BlockEvent.FluidPlaceBlockEvent` and `BuildingConstructionModEvent` (building footprint) remove cells within 2 cells of the change.
* Pruned when `heat < 0.05`. Hard cap 4096 cells per colony; when full, the coldest cell is replaced.
* Snapshot: when dirty, at most every 100 ticks, a `Long2FloatOpenHashMap` copy (heat pre-decayed to "now") is published through a `volatile` field for path jobs.
* Saved in `ColonyMindsSavedData` (cells with `heat ≥ 0.1` only).

## A3. Reactive behaviour

All reactions are emergency states added to the citizen AI with `AIEventTarget(AIBlockingEventType.AI_BLOCKING, condition, state, tickRate)` on `EntityCitizen#getCitizenAI()` (core method; Ground Truth §7). AI_BLOCKING transitions run before MineColonies' own EVENT transition, so they work during work too, which is the point of an emergency. Each one ends by returning `CitizenAIState.IDLE`, so MineColonies immediately re-decides what to do.

| Reaction | Condition (checked every 10 ticks) | Action | Ends when |
|---|---|---|---|
| `ESCAPE_FIRE` | `isOnFire()` and not in water | walk to the nearest water or non-flammable open block within 8 (searched on the server thread, max 300 block reads) | not on fire, or 100 ticks |
| `SURFACE` | in water, `airSupply < 30%` of max | walk to the nearest air block above (column scan up to 10) | air > 80% |
| `RETREAT` | not a guard, `hp < retreatHealth(traits)` (default 40%), a hostile within 10 | walk toward home or the nearest guard tower | no hostile within 12, or 200 ticks |
| `SHELTER` | thunderstorm, not a guard, MineColonies state is IDLE, citizen can see sky | walk home | storm over or indoors |

`retreatHealth = 0.4 + 0.15·cautious − 0.15·bold`. Guards never get `RETREAT` (MineColonies' guard AI already has flee-and-regen logic). Raid shelter is **not** added because MineColonies already sends citizens home during raids.

## A4. Reporting

When a cell's decayed heat ≥ 0.6, `incidents ≥ 3`, and at least 2 different citizens contributed, the citizen with the most incidents there triggers a `StandardInteraction` (`ChatPriority.CHITCHAT`):

* Text: `colonyminds.hazard.report.<cause>` with arguments (citizen name, nearest building's display name or compass direction from the town hall). Example: "The path near the Mine floods. Someone nearly drowned there."
* Validator (registered once per cause key through `InteractionValidatorRegistry.registerStandardPredicate`): the cell is still hot. When it cools or the area is rebuilt, MineColonies removes the message.
* Rate limits: one report per cell per 2 Minecraft days; at most 3 open hazard reports per colony.

## A5. Smarter stuck recovery

`EscalatingStuckHandler implements IStuckHandler<…>` wraps MineColonies' handler (decorator). `checkStuck` delegates first, then reads `delegate.getStuckLevel()` (0–9):

| Stuck level | Colony Minds action |
|---|---|
| ≥ 2 | record "stuck" in the hazard memory for the current cell; `navigator.recalc()` once (re-plan) |
| ≥ 4 | mark the original destination as a "bad target" for 2,400 ticks in the citizen's mind; the next leisure decision picks another site (we cannot change a *job's* target without a Mixin, so for work paths this tier only records) |
| ≥ 6 | one interaction: "I keep getting stuck near the {place}." (`colonyminds.stuck.report`), validated by "still stuck in that cell during the last day" |
| full stuck | MineColonies' own teleport, **only if** `pathing.allowLastResortTeleport = true` (default true, as in MineColonies). If false, Colony Minds passes MineColonies a handler built without `withTeleportOnFullStuck()`. |

## Pathfinding Edition coexistence

`CompatDetector` checks `ModList.get().isLoaded("colonypathingedition")`. Config `pathing.navigatorMode`:

* `AUTO` (default): `DEFER` if Pathfinding Edition is loaded, else `LAYER`.
* `LAYER`: register `HazardAwareNavigator`.
* `DEFER`: do **not** register the navigator and do not wrap the stuck handler (Pathfinding Edition has its own `UnstuckMixin`). Still active: dangerous-block tag, hazard memory, reactions, reports. Pathfinding Edition replaces `exploreInDirection` but still calls `modifyCost` through an invoker, so `LAYER` could work with it; that combination is **UNVERIFIED** and is only available by setting `LAYER` by hand.

## Tick cost

See `06-performance.md`. Path-cost work happens on MineColonies' pathfinding thread, adds about 4–10 block lookups per node (cached), and does not touch the server tick.
