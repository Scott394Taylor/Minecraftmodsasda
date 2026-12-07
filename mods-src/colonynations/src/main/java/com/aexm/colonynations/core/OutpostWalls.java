package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.faction.FactionRoad;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.outpost.wall.Piece;
import com.aexm.colonynations.outpost.wall.WallBuild;
import com.aexm.colonynations.outpost.wall.WallPlace;
import com.aexm.colonynations.outpost.wall.WallPlan;
import com.aexm.colonynations.outpost.wall.WallPlanner;
import com.aexm.colonynations.outpost.wall.WallSite;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.territory.TerrainCache;
import com.aexm.colonynations.territory.TerrainRules;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Tuple;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Outposts Phase 2a (docs/outposts/design.md 7.1 to 7.4): plans each outpost's wall. One outpost at a time, inside the
 * config's time budget per tick ({@code outposts.wallPlannerMicros}): a real outpost whose footprint chunks are all loaded
 * is read from its heightmaps, one chunk per tick (ground through trees, fluid depth, block entities, the colony's claim),
 * plus road blocks in loaded chunks up to {@value #ROAD_RING_CHUNKS} chunks (48 blocks) around the footprint; any other
 * outpost is planned on the territory's per-chunk height estimates (never loading a chunk). Then the pure
 * {@link WallPlanner} runs in slices and the plan is saved in {@link OutpostRecord#wall}. A plan with nothing built is made
 * again when the buildings change, when real terrain becomes readable for an estimated plan, or when the cell size
 * changes. Planning places no block (building is Phase 2b).
 */
public final class OutpostWalls
{
    /** How often outposts are checked for a missing or stale plan. */
    static final int CHECK_TICKS = 1200;
    /** Road blocks are looked for this many chunks around the footprint (design 7.3: within 48 blocks). */
    public static final int ROAD_RING_CHUNKS = 3;
    /** Columns read for road blocks: every column (a path is often one block wide). */
    static final int ROAD_STRIDE = 1;

    private static final Deque<String> QUEUE = new ArrayDeque<>();
    private static final Set<String> FORCED = new HashSet<>();
    private static Job job;
    private static boolean checked;
    private static int planned;

    private OutpostWalls()
    {
    }

    static void clear()
    {
        QUEUE.clear();
        FORCED.clear();
        job = null;
        checked = false;
        planned = 0;
    }

    /** Plans made since the server started (GameTests). */
    public static int plannedCount()
    {
        return planned;
    }

    /** True while an outpost's plan is being read or computed. */
    public static boolean busy(final String settlementId)
    {
        return (job != null && job.id.equals(settlementId)) || QUEUE.contains(settlementId);
    }

    /** Asks for a new plan of one outpost (command {@code replan}); refused when part of its wall is built. */
    public static boolean request(final NationsService svc, final String settlementId)
    {
        final Settlement s = svc.state().settlement(settlementId);
        final OutpostRecord r = Outposts.record(svc.state(), s);
        if (!Outposts.isOutpost(s) || r == null || built(r.wall))
        {
            return false;
        }
        FORCED.add(settlementId);
        if (job != null && job.id.equals(settlementId))
        {
            job = null; // started on what may be stale terrain: start again
        }
        QUEUE.remove(settlementId);
        QUEUE.addLast(settlementId);
        return true;
    }

    static boolean enabled()
    {
        return NationsConfig.loaded() && NationsConfig.OUTPOST_WALL_PLANNING.get();
    }

    static void tick(final NationsService svc)
    {
        if (!enabled())
        {
            return;
        }
        final long now = svc.ticks();
        if (!checked || now % CHECK_TICKS == 0)
        {
            checked = true;
            checkAll(svc);
        }
        final long deadline = System.nanoTime() + NationsConfig.OUTPOST_WALL_MICROS.get() * 1000L;
        if (job == null)
        {
            while (!QUEUE.isEmpty() && job == null)
            {
                job = start(svc, QUEUE.pollFirst());
            }
            if (job == null)
            {
                return;
            }
        }
        try
        {
            if (job.work(svc, deadline))
            {
                finish(svc, job);
                job = null;
            }
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.warn("[colonynations] outpost wall plan for {} failed: {}", job.id, e.toString());
            job = null;
        }
    }

    /** Queues every outpost with no plan or a stale one. */
    static void checkAll(final NationsService svc)
    {
        for (final Settlement s : List.copyOf(svc.state().settlements.values()))
        {
            if (!Outposts.isOutpost(s) || busy(s.id))
            {
                continue;
            }
            final OutpostRecord r = Outposts.record(svc.state(), s);
            if (r != null && stale(svc, s, r))
            {
                QUEUE.addLast(s.id);
            }
        }
    }

    static boolean built(final WallPlan p)
    {
        if (p == null)
        {
            return false;
        }
        for (final WallPlan.Cell c : p.loop)
        {
            if (c.built > 0)
            {
                return true;
            }
        }
        return false;
    }

    /** Design 7.1: whether an outpost needs a (new) plan. */
    static boolean stale(final NationsService svc, final Settlement s, final OutpostRecord r)
    {
        if (r.wall == null)
        {
            return true;
        }
        final boolean built = built(r.wall);
        if (built && (r.wall.real || s.state != SettlementState.REAL || WallPlace.KEPT.equals(r.wall.reason)))
        {
            return false;
        }
        final OutpostRulesDef rules = svc.content().outpostRules();
        if (!built && r.wall.cell != rules.wallCell)
        {
            return true;
        }
        final IColony colony = s.state == SettlementState.REAL ? RealColonies.colony(s) : null;
        final ServerLevel level = svc.server().getLevel(RealColonies.dimension(s.dimension));
        final boolean readable = colony != null && level != null && loaded(level, site(svc, s, colony, rules));
        if (built)
        {
            // Phase 2b part 3: a wall the simulation built on estimated heights is planned again on the real ground of
            // the colony it became, keeping its level (WallPlace.carry).
            return readable;
        }
        if (readable && !r.wall.real)
        {
            return true;
        }
        return site(svc, s, readable ? colony : null, rules).buildingsHash() != r.wall.buildingsHash;
    }

    /** The footprint of an outpost with its buildings marked: a real colony's from MineColonies, else the simulated list. */
    static WallSite site(final NationsService svc, final Settlement s, final IColony colony, final OutpostRulesDef rules)
    {
        final int footprint = Outposts.settings.footprintChunks();
        if (colony != null)
        {
            final BlockPos c = colony.getCenter();
            final WallSite site = WallSite.around(c.getX() >> 4, c.getZ() >> 4, footprint, rules.wallCell);
            for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
            {
                final Tuple<BlockPos, BlockPos> corners = b.getCorners();
                final BlockPos a = corners == null ? null : corners.getA();
                final BlockPos z = corners == null ? null : corners.getB();
                if (a == null || z == null || (a.getX() == z.getX() && a.getZ() == z.getZ()))
                {
                    site.building(b.getPosition().getX(), b.getPosition().getZ()); // no blueprint yet: D-O42
                }
                else
                {
                    site.building(a.getX(), a.getZ(), z.getX(), z.getZ());
                }
            }
            return site;
        }
        final WallSite site = WallSite.around(s.x >> 4, s.z >> 4, footprint, rules.wallCell);
        site.building(s.x, s.z); // the hub
        for (final BuildingRecord b : s.buildings)
        {
            if (b.dx != 0 || b.dz != 0)
            {
                site.building(s.x + b.dx, s.z + b.dz);
            }
        }
        return site;
    }

    static boolean loaded(final ServerLevel level, final WallSite site)
    {
        for (int cz = site.minChunkZ(); cz <= site.maxChunkZ(); cz++)
        {
            for (int cx = site.minChunkX(); cx <= site.maxChunkX(); cx++)
            {
                if (level.getChunkSource().getChunkNow(cx, cz) == null)
                {
                    return false;
                }
            }
        }
        return true;
    }

    private static Job start(final NationsService svc, final String id)
    {
        final Settlement s = svc.state().settlement(id);
        final OutpostRecord r = Outposts.record(svc.state(), s);
        if (!Outposts.isOutpost(s) || r == null)
        {
            FORCED.remove(id);
            return null;
        }
        final boolean forced = FORCED.remove(id);
        if (!forced && !stale(svc, s, r))
        {
            return null;
        }
        final boolean carry = built(r.wall);
        if (carry && (r.wall.real || s.state != SettlementState.REAL || WallPlace.KEPT.equals(r.wall.reason)))
        {
            return null;
        }
        final OutpostRulesDef rules = svc.content().outpostRules();
        final ServerLevel level = svc.server().getLevel(RealColonies.dimension(s.dimension));
        if (level == null)
        {
            return null;
        }
        final IColony colony = s.state == SettlementState.REAL ? RealColonies.colony(s) : null;
        if (colony != null)
        {
            final WallSite site = site(svc, s, colony, rules);
            if (loaded(level, site))
            {
                return new Job(id, site, level, colony, rules);
            }
        }
        if (carry)
        {
            return null; // a built wall is planned again on real terrain only
        }
        // Estimate: the territory's per-chunk heights (design 7.1), only once every footprint chunk was sampled.
        final WallSite site = site(svc, s, null, rules);
        final TerritoryService.Dim d = NationsConfig.territory() ? svc.territory().dim(s.dimension) : null;
        if (d == null)
        {
            return null;
        }
        final TerrainCache cache = d.engine.terrain;
        final TerrainRules terrainRules = d.engine.rules();
        for (int cz = site.minChunkZ(); cz <= site.maxChunkZ(); cz++)
        {
            for (int cx = site.minChunkX(); cx <= site.maxChunkX(); cx++)
            {
                if (!cache.sampled(cx, cz))
                {
                    return null; // not sampled yet: the next check tries again
                }
                // An ocean chunk is deep water; a river chunk is left dry (a river may be one block wide: a simplification).
                final int water = terrainRules.water(cache.rule(cx, cz)) == TerrainRules.WATER_OCEAN ? 2 : 0;
                site.chunk(cx, cz, cache.height(cx, cz), water);
            }
        }
        return new Job(id, site, null, null, rules);
    }

    /** One outpost's planning: reading (real terrain only), then the planner in slices. */
    static final class Job
    {
        final String id;
        final WallSite site;
        final ServerLevel level;
        final IColony colony;
        final OutpostRulesDef rules;
        final Set<String> roadIds;
        final List<long[]> chunks = new ArrayList<>();
        final List<int[]> roads = new ArrayList<>();
        int next;
        WallPlanner planner;

        Job(final String id, final WallSite site, final ServerLevel level, final IColony colony, final OutpostRulesDef rules)
        {
            this.id = id;
            this.site = site;
            this.level = level;
            this.colony = colony;
            this.rules = rules;
            this.roadIds = new LinkedHashSet<>(rules.roadBlocks);
            if (level != null)
            {
                for (int cz = site.minChunkZ() - ROAD_RING_CHUNKS; cz <= site.maxChunkZ() + ROAD_RING_CHUNKS; cz++)
                {
                    for (int cx = site.minChunkX() - ROAD_RING_CHUNKS; cx <= site.maxChunkX() + ROAD_RING_CHUNKS; cx++)
                    {
                        chunks.add(new long[] {cx, cz});
                    }
                }
            }
        }

        boolean real()
        {
            return level != null;
        }

        /** Returns true when the plan is ready. */
        boolean work(final NationsService svc, final long deadline)
        {
            if (next < chunks.size())
            {
                final long[] c = chunks.get(next++);
                read((int) c[0], (int) c[1]);
                return false; // one chunk per tick
            }
            if (planner == null)
            {
                planner = new WallPlanner(site.terrain());
            }
            while (!planner.done())
            {
                planner.work(deadline);
                if (System.nanoTime() >= deadline)
                {
                    return planner.done();
                }
            }
            return true;
        }

        private void read(final int cx, final int cz)
        {
            final LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null)
            {
                return; // unloaded since: the footprint keeps what it read; a road chunk is skipped
            }
            final boolean footprint = cx >= site.minChunkX() && cx <= site.maxChunkX() && cz >= site.minChunkZ() && cz <= site.maxChunkZ();
            if (footprint)
            {
                final boolean claimed = colony.isCoordInColony(level, new BlockPos((cx << 4) + 8, 64, (cz << 4) + 8));
                final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
                for (int z = cz << 4; z < (cz << 4) + 16; z++)
                {
                    for (int x = cx << 4; x < (cx << 4) + 16; x++)
                    {
                        int ground = TerrainProbe.groundTop(level, x, z);
                        int water = 0;
                        pos.set(x, ground, z);
                        if (!level.getBlockState(pos).getFluidState().isEmpty())
                        {
                            final int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
                            water = Math.max(1, ground - floor);
                            ground = Math.min(ground, floor);
                        }
                        site.column(x, z, ground, water, !claimed);
                    }
                }
                // Block entities that are not huts (a player's chest, for instance) are forbidden cells (design 7.1).
                for (final BlockPos p : chunk.getBlockEntitiesPos())
                {
                    if (colony.getServerBuildingManager().getBuilding(p) == null)
                    {
                        site.block(p.getX(), p.getZ());
                    }
                }
            }
            if (roadIds.isEmpty())
            {
                return;
            }
            final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int z = cz << 4; z < (cz << 4) + 16; z += ROAD_STRIDE)
            {
                for (int x = cx << 4; x < (cx << 4) + 16; x += ROAD_STRIDE)
                {
                    pos.set(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
                    final BlockState state = level.getBlockState(pos);
                    if (roadIds.contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString()))
                    {
                        roads.add(new int[] {x, z});
                    }
                }
            }
        }
    }

    private static void finish(final NationsService svc, final Job j)
    {
        final Settlement s = svc.state().settlement(j.id);
        final OutpostRecord r = Outposts.record(svc.state(), s);
        final WallPlan old = r == null ? null : r.wall;
        final boolean carry = built(old);
        if (s == null || r == null || (carry && (old.real || !j.real())))
        {
            return;
        }
        final double cx = j.colony != null ? j.colony.getCenter().getX() + 0.5 : s.x + 0.5;
        final double cz = j.colony != null ? j.colony.getCenter().getZ() + 0.5 : s.z + 0.5;
        final List<double[]> ends = new ArrayList<>();
        final Nation n = svc.state().nation(s.nation);
        if (n != null && n.roads != null)
        {
            for (final FactionRoad road : n.roads)
            {
                if (road == null || !road.open(svc.state().day) || (!s.id.equals(road.a) && !s.id.equals(road.b)))
                {
                    continue;
                }
                final Settlement other = svc.state().settlement(s.id.equals(road.a) ? road.b : road.a);
                if (other != null && other.dimension.equals(s.dimension))
                {
                    ends.add(new double[] {other.x + 0.5, other.z + 0.5});
                }
            }
        }
        final Settlement parent = svc.state().settlement(r.parent);
        final double[] toParent = parent == null ? null : new double[] {parent.x + 0.5, parent.z + 0.5};
        final List<double[]> targets = j.site.targets(new double[] {cx, cz}, j.roads, ends, toParent);
        final WallPlan p = j.planner.plan(j.site.originX, j.site.originZ, j.site.cell, targets, j.rules.towerSpacing);
        p.day = svc.state().day;
        p.buildingsHash = j.site.buildingsHash();
        p.real = j.real();
        p.gateTarget = !j.roads.isEmpty() ? "road" : !ends.isEmpty() ? "faction_road" : toParent != null ? "parent" : "none";
        if (carry)
        {
            final int was = WallBuild.level(old);
            if (WallPlace.carry(old, p) < was)
            {
                // The real ground gives no plan that holds the wall: keep the simulated one, never planned again or pasted.
                old.reason = WallPlace.KEPT;
                svc.markDirty();
                ColonyNations.LOGGER.info("[colonynations] outpost {}: no plan on real terrain keeps its level-{} wall ({} {}); the simulated plan is kept",
                    s.name, was, p.status, p.reason);
                return;
            }
            ColonyNations.LOGGER.info("[colonynations] outpost {}: wall planned again on real terrain at level {}; {} pieces to paste", s.name, was,
                WallPlace.toPlace(p).size());
        }
        r.wall = p;
        planned++;
        svc.markDirty();
        ColonyNations.LOGGER.info("[colonynations] outpost {}: wall {} ({}) {} loop cells, {} pieces, {} gate(s) toward {}, {} tower slots, cost {}, {} changes{}",
            s.name, p.status, p.real ? "real terrain" : "estimate", p.loop.size(), p.pieces(), p.gates.size(), p.gateTarget, p.towers.size(), p.cost,
            p.changes, p.reason == null ? "" : ", " + p.reason);
    }

    /** Pieces of a plan by kind, for the command and logs. */
    public static String summary(final WallPlan p)
    {
        final StringBuilder b = new StringBuilder();
        for (final Piece piece : Piece.values())
        {
            final int k = p.count(piece);
            if (k > 0)
            {
                b.append(b.length() == 0 ? "" : ", ").append(piece.id()).append(' ').append(k);
            }
        }
        return b.toString();
    }
}
