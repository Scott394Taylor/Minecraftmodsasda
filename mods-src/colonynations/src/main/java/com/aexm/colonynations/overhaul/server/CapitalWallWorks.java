package com.aexm.colonynations.overhaul.server;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.data.WallStyleDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.wall.WallBuild;
import com.aexm.colonynations.outpost.wall.WallPlace;
import com.aexm.colonynations.outpost.wall.WallPlan;
import com.aexm.colonynations.outpost.wall.WallPlanner;
import com.aexm.colonynations.outpost.wall.WallSite;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.tier.CapitalWallRecord;
import com.aexm.colonynations.overhaul.tier.CapitalWalls;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.management.Manager;
import com.ldtteam.structurize.operations.PlaceStructureOperation;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.placement.structure.CreativeStructureHandler;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.util.ChangeStorage;
import com.ldtteam.structurize.util.ITickedWorldOperation;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Tuple;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Spec 10 Phase 3 part 5b (docs/overhaul/design.md 3.5): the wall of an AI capital that is a real colony, in the world.
 * <ul>
 *   <li><b>Plan on real ground</b>: a capital wall planned in simulation ({@link CapitalWalls#plan}, nominal square) is
 *   planned again around the colony's buildings ({@code IBuilding#getCorners}) on real heights once every chunk of the
 *   footprint is loaded (never loads one): one chunk read a tick, then 05's planner in slices. The new plan keeps the
 *   wall's level (05's {@link WallPlace#carry}); when the real ground gives no plan that holds it, or the town is too large
 *   for the planner's grid, the simulated plan is kept and never pasted ({@link WallPlace#KEPT}, 05's D-O60). A real plan
 *   with nothing built is planned again when the colony's buildings change.</li>
 *   <li><b>Paste</b>: pieces the simulation built ({@code CapitalWalls.build}) that do not stand yet are pasted one at a
 *   time with Structurize's {@link CreativeStructureHandler} on loaded cells, only on a plan made on real terrain, as 05
 *   pastes an AI outpost's pieces ({@code OutpostWallWorks}; copied here at the Outposts thread's wish so their files stay
 *   as they are).</li>
 * </ul>
 * AI factions' settlements only; a player's capital is never touched.
 */
public final class CapitalWallWorks
{
    /** How often walled capitals are checked for a plan to make or a piece to paste. */
    static final int CHECK_TICKS = 100;
    /** A paste not finished in this many ticks is given up (tried again later). */
    static final int PASTE_TIMEOUT = 2400;
    /** Cells of free ground around the buildings' box: the planner's margin, the loop and one spare. */
    static final int PAD_CELLS = 3;
    /** Microseconds of planner work a tick. */
    static final long PLAN_MICROS = 300;

    private static Job job;
    private static Paste paste;
    private static int planned;
    private static int pasted;
    /** GameTest hook: when set (null in play), only this settlement is checked, every tick. */
    public static volatile String testOnly;

    private CapitalWallWorks()
    {
    }

    static void clear()
    {
        job = null;
        paste = null;
        planned = 0;
        pasted = 0;
        testOnly = null;
    }

    /** Plans made on real terrain since the server started (GameTests). */
    public static int plannedCount()
    {
        return planned;
    }

    /** Pieces pasted since the server started (GameTests). */
    public static int pastedCount()
    {
        return pasted;
    }

    /** True while a plan is being made or a piece pasted (GameTests). */
    public static boolean busy()
    {
        return job != null || paste != null;
    }

    /** Each server tick while the site tiers run ({@code RegionService.tick}). */
    static void tick(final NationsService svc)
    {
        if (!CapitalWalls.enabled)
        {
            job = null;
            return;
        }
        if (paste != null)
        {
            advance(svc);
            return;
        }
        if (job != null)
        {
            try
            {
                if (job.work(System.nanoTime() + PLAN_MICROS * 1000L))
                {
                    finish(svc, job);
                    job = null;
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations] capital wall plan for {} failed: {}", job.id, e.toString());
                job = null;
            }
            return;
        }
        final String only = testOnly;
        if (only == null && svc.ticks() % CHECK_TICKS != 0)
        {
            return;
        }
        for (final Map.Entry<String, CapitalWallRecord> e : List.copyOf(svc.state().overhaul.walls.entrySet()))
        {
            if (only != null && !only.equals(e.getKey()))
            {
                continue;
            }
            check(svc, e.getKey(), e.getValue());
            if (job != null || paste != null)
            {
                return;
            }
        }
    }

    /** One walled settlement: start a plan on real ground, or the next paste. */
    private static void check(final NationsService svc, final String id, final CapitalWallRecord r)
    {
        final Settlement s = svc.state().settlement(id);
        if (s == null || r.wall == null || s.state != SettlementState.REAL || s.playerOwned)
        {
            return;
        }
        final Nation n = s.nation == null ? null : svc.state().nation(s.nation);
        if (n == null || !n.isAi() || n.ended())
        {
            return;
        }
        final IColony colony = RealColonies.colony(s);
        final ServerLevel level = svc.server().getLevel(RealColonies.dimension(s.dimension));
        if (colony == null || level == null)
        {
            return;
        }
        if (WallPlace.KEPT.equals(r.wall.reason))
        {
            return; // no plan on real ground holds it: never pasted (D-O60)
        }
        final WallSite site = r.wall.real && built(r.wall) ? null : site(colony);
        if (!r.wall.real || (site != null && site.buildingsHash() != r.wall.buildingsHash))
        {
            if (site == null)
            {
                keep(svc, s, r, "too_large");
                return;
            }
            if (loaded(level, site))
            {
                job = new Job(id, site, level, colony);
            }
            return;
        }
        if (WallPlace.fits(r.wall) && !WallPlace.toPlace(r.wall).isEmpty())
        {
            startPaste(svc, s, n, r, level);
        }
    }

    private static boolean built(final WallPlan p)
    {
        return p != null && p.loop.stream().anyMatch(c -> c.built > 0);
    }

    private static void keep(final NationsService svc, final Settlement s, final CapitalWallRecord r, final String why)
    {
        r.wall.reason = WallPlace.KEPT;
        svc.markDirty();
        ColonyNations.LOGGER.info("[colonynations] capital {}: no wall plan on real terrain ({}); the simulated plan is kept and not pasted", s.name, why);
    }

    // ------------------------------------------------------------------------------------------------ plan

    /**
     * The footprint: the box of the colony's buildings (corners, else 05's 7 blocks each way, D-O42) and its centre, with
     * {@link #PAD_CELLS} cells around it, square, in 5-block cells; null when wider than {@link CapitalWalls#MAX_SIDE}.
     */
    static WallSite site(final IColony colony)
    {
        final BlockPos centre = colony.getCenter();
        int minX = centre.getX() - WallSite.UNKNOWN_HALF;
        int maxX = centre.getX() + WallSite.UNKNOWN_HALF;
        int minZ = centre.getZ() - WallSite.UNKNOWN_HALF;
        int maxZ = centre.getZ() + WallSite.UNKNOWN_HALF;
        final List<int[]> boxes = new ArrayList<>();
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            final Tuple<BlockPos, BlockPos> corners = b.getCorners();
            final BlockPos a = corners == null ? null : corners.getA();
            final BlockPos z = corners == null ? null : corners.getB();
            final int[] box;
            if (a == null || z == null || (a.getX() == z.getX() && a.getZ() == z.getZ()))
            {
                final BlockPos p = b.getPosition();
                box = new int[] {p.getX() - WallSite.UNKNOWN_HALF, p.getZ() - WallSite.UNKNOWN_HALF, p.getX() + WallSite.UNKNOWN_HALF,
                    p.getZ() + WallSite.UNKNOWN_HALF};
            }
            else
            {
                box = new int[] {Math.min(a.getX(), z.getX()), Math.min(a.getZ(), z.getZ()), Math.max(a.getX(), z.getX()),
                    Math.max(a.getZ(), z.getZ())};
            }
            boxes.add(box);
            minX = Math.min(minX, box[0]);
            minZ = Math.min(minZ, box[1]);
            maxX = Math.max(maxX, box[2]);
            maxZ = Math.max(maxZ, box[3]);
        }
        final int cell = CapitalWalls.CELL;
        final int span = Math.max(maxX - minX + 1, maxZ - minZ + 1);
        final int size = (span + cell - 1) / cell + 2 * PAD_CELLS;
        if (size > CapitalWalls.MAX_SIDE)
        {
            return null;
        }
        final int originX = (minX + maxX) / 2 - size * cell / 2;
        final int originZ = (minZ + maxZ) / 2 - size * cell / 2;
        final WallSite site = new WallSite(originX, originZ, cell, size);
        for (final int[] b : boxes)
        {
            site.building(b[0], b[1], b[2], b[3]);
        }
        site.building(centre.getX(), centre.getZ());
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

    /** One capital's planning on real ground: one chunk read a tick, then the planner in slices. */
    static final class Job
    {
        final String id;
        final WallSite site;
        final ServerLevel level;
        final IColony colony;
        final List<long[]> chunks = new ArrayList<>();
        int next;
        WallPlanner planner;

        Job(final String id, final WallSite site, final ServerLevel level, final IColony colony)
        {
            this.id = id;
            this.site = site;
            this.level = level;
            this.colony = colony;
            for (int cz = site.minChunkZ(); cz <= site.maxChunkZ(); cz++)
            {
                for (int cx = site.minChunkX(); cx <= site.maxChunkX(); cx++)
                {
                    chunks.add(new long[] {cx, cz});
                }
            }
        }

        /** Returns true when the planner is done. */
        boolean work(final long deadline)
        {
            if (next < chunks.size())
            {
                final long[] c = chunks.get(next++);
                read((int) c[0], (int) c[1]);
                return false;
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

        /** As 05's {@code OutpostWalls.Job.read}: ground through trees, fluid depth, outside the claim or a non-hut block entity blocked. */
        private void read(final int cx, final int cz)
        {
            final LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null)
            {
                return;
            }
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
            for (final BlockPos p : chunk.getBlockEntitiesPos())
            {
                if (colony.getServerBuildingManager().getBuilding(p) == null)
                {
                    site.block(p.getX(), p.getZ());
                }
            }
        }
    }

    private static void finish(final NationsService svc, final Job j)
    {
        final Settlement s = svc.state().settlement(j.id);
        final CapitalWallRecord r = s == null ? null : svc.state().overhaul.walls.get(s.id);
        if (r == null || r.wall == null)
        {
            return;
        }
        final WallPlan old = r.wall;
        final OutpostRulesDef rules = svc.content().outpostRules();
        final List<double[]> targets = new ArrayList<>();
        final Settlement towards = gateTowards(svc, s);
        if (towards != null)
        {
            targets.add(j.site.toCells(towards.x + 0.5, towards.z + 0.5));
        }
        final WallPlan p = j.planner.plan(j.site.originX, j.site.originZ, j.site.cell, targets, rules.towerSpacing);
        p.day = OverhaulClock.day();
        p.buildingsHash = j.site.buildingsHash();
        p.real = true;
        p.gateTarget = towards == null ? "none" : "capital";
        final int was = WallBuild.level(old);
        final boolean holds = p.ok() && (was <= 0 || WallPlace.carry(old, p) >= was);
        if (!holds)
        {
            if (old.real)
            {
                // A real plan with nothing built, planned again after the buildings changed: keep it, try again on the next change.
                old.buildingsHash = j.site.buildingsHash();
                svc.markDirty();
                ColonyNations.LOGGER.info("[colonynations] capital {}: no new wall plan around the changed buildings ({}); the last one is kept",
                    s.name, p.status);
                return;
            }
            keep(svc, s, r, p.status + (p.reason == null ? "" : " " + p.reason));
            return;
        }
        // A level being raised (fee paid) goes on on the new plan; pieces built towards it on the old plan are not carried.
        r.wall = p;
        r.radius = s.radius;
        r.planned = OverhaulClock.day();
        planned++;
        svc.markDirty();
        ColonyNations.LOGGER.info("[colonynations] capital {}: wall planned on real terrain, {} loop cells, {} gate(s) toward {}, {} tower slots, "
            + "level {} carried, {} pieces to paste", s.name, p.loop.size(), p.gates.size(), p.gateTarget, p.towers.size(), was,
            WallPlace.toPlace(p).size());
    }

    /** The gate faces the faction capital; a faction capital faces its nearest other settlement in the dimension. */
    private static Settlement gateTowards(final NationsService svc, final Settlement s)
    {
        final Nation n = svc.state().nation(s.nation);
        if (n == null)
        {
            return null;
        }
        final Settlement cap = svc.state().settlement(n.capital);
        if (cap != null && cap != s && s.dimension.equals(cap.dimension) && cap.state != SettlementState.RUIN)
        {
            return cap;
        }
        Settlement best = null;
        double bestD = Double.MAX_VALUE;
        for (final String id : n.settlements)
        {
            final Settlement o = svc.state().settlement(id);
            if (o == null || o == s || o.state == SettlementState.RUIN || !s.dimension.equals(o.dimension))
            {
                continue;
            }
            final double d = Math.hypot(o.x - s.x, o.z - s.z);
            if (d < bestD)
            {
                bestD = d;
                best = o;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------------------------------------ paste

    /** True when every chunk under cell {@code i} is loaded (never loads one); as 05's {@code OutpostWallWorks.cellLoaded}. */
    static boolean cellLoaded(final ServerLevel level, final WallPlan p, final int i)
    {
        final int[] a = WallPlace.anchor(p, i);
        for (final int dx : new int[] {-WallPlace.OFFSET, WallPlace.CELL - 1 - WallPlace.OFFSET})
        {
            for (final int dz : new int[] {-WallPlace.OFFSET, WallPlace.CELL - 1 - WallPlace.OFFSET})
            {
                if (level.getChunkSource().getChunkNow((a[0] + dx) >> 4, (a[2] + dz) >> 4) == null)
                {
                    return false;
                }
            }
        }
        return true;
    }

    private static void startPaste(final NationsService svc, final Settlement s, final Nation n, final CapitalWallRecord r, final ServerLevel level)
    {
        final WallPlan p = r.wall;
        final WallStyleDef style = CapitalWalls.pin(svc.content(), n, r);
        for (final int i : WallPlace.toPlace(p))
        {
            final int built = p.loop.get(i).built;
            final String path = WallPlace.path(style, p, i, built);
            if (style == null || path == null || style.pack == null)
            {
                WallPlace.placed(p, i, built); // nothing to paste for this piece: do not ask again
                svc.markDirty();
                continue;
            }
            if (!cellLoaded(level, p, i))
            {
                continue;
            }
            paste = new Paste(s.id, i, built, StructurePacks.getBlueprintFuture(style.pack, path, level.registryAccess()), svc.ticks());
            return;
        }
    }

    private static void advance(final NationsService svc)
    {
        final Paste pa = paste;
        final Settlement s = svc.state().settlement(pa.id);
        final CapitalWallRecord r = s == null ? null : svc.state().overhaul.walls.get(s.id);
        final ServerLevel level = s == null ? null : svc.server().getLevel(RealColonies.dimension(s.dimension));
        if (r == null || r.wall == null || level == null || pa.cell >= r.wall.loop.size())
        {
            paste = null;
            return;
        }
        if (svc.ticks() - pa.started > PASTE_TIMEOUT)
        {
            ColonyNations.LOGGER.warn("[colonynations] capital {}: wall piece {} paste took over {} ticks; tried again later", s.name, pa.cell, PASTE_TIMEOUT);
            paste = null;
            return;
        }
        if (pa.op == null)
        {
            if (!pa.future.isDone())
            {
                return;
            }
            final Blueprint bp = pa.future.getNow(null);
            if (bp == null || !cellLoaded(level, r.wall, pa.cell))
            {
                paste = null;
                return;
            }
            final RotationMirror rot = RotationMirror.NOT_MIRRORED[WallPlace.rotation(r.wall, pa.cell)];
            bp.setRotationMirror(rot, level);
            final int[] a = WallPlace.anchor(r.wall, pa.cell);
            final CreativeStructureHandler handler = new CreativeStructureHandler(level, new BlockPos(a[0], a[1], a[2]), bp, rot, true);
            pa.op = new Tracked(new PlaceStructureOperation(new StructurePlacer(handler), null));
            Manager.addToQueue(pa.op);
            return;
        }
        if (!pa.op.done)
        {
            return;
        }
        WallPlace.placed(r.wall, pa.cell, pa.level);
        pasted++;
        paste = null;
        svc.markDirty();
        ColonyNations.LOGGER.info("[colonynations] capital {}: wall piece {} pasted at level {} ({} still to paste)", s.name, pa.cell, pa.level,
            WallPlace.toPlace(r.wall).size());
    }

    private static final class Paste
    {
        final String id;
        final int cell;
        final int level;
        final CompletableFuture<Blueprint> future;
        final long started;
        Tracked op;

        Paste(final String id, final int cell, final int level, final CompletableFuture<Blueprint> future, final long started)
        {
            this.id = id;
            this.cell = cell;
            this.level = level;
            this.future = future;
            this.started = started;
        }
    }

    /** Lets this class see when Structurize finished a paste (as 05's {@code OutpostWallWorks.Tracked}). */
    static final class Tracked implements ITickedWorldOperation
    {
        private final PlaceStructureOperation delegate;
        volatile boolean done;

        Tracked(final PlaceStructureOperation delegate)
        {
            this.delegate = delegate;
        }

        @Override
        public boolean apply(final ServerLevel world)
        {
            final boolean over = delegate.apply(world);
            if (over)
            {
                done = true;
            }
            return over;
        }

        @Override
        public @NotNull ChangeStorage getChangeStorage()
        {
            return delegate.getChangeStorage();
        }
    }
}
