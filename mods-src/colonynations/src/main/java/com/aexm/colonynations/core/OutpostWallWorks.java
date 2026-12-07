package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.WallStyleDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.outpost.WallDay;
import com.aexm.colonynations.outpost.wall.WallBuild;
import com.aexm.colonynations.outpost.wall.WallPlace;
import com.aexm.colonynations.outpost.wall.WallPlan;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.management.Manager;
import com.ldtteam.structurize.operations.PlaceStructureOperation;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.placement.structure.CreativeStructureHandler;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.util.BlockInfo;
import com.ldtteam.structurize.util.ChangeStorage;
import com.ldtteam.structurize.util.ITickedWorldOperation;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.jobs.IJob;
import com.minecolonies.api.colony.workorders.IServerWorkOrder;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.core.colony.workorders.WorkOrderDecoration;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Outposts Phase 2b part 3 (docs/outposts/design.md 7.6 to 7.8): the wall in the world.
 * <ul>
 *   <li><b>Builder work orders</b> for a player's outpost whose wall is being raised ({@code OutpostRecord.wallTarget}
 *       above its level, the fee paid through the Government page): one piece at a time in build order (gate first), as
 *       MineColonies' own {@code DecorationBuildRequestMessage} queues a decoration: {@code StructurePacks.getBlueprintFuture},
 *       {@code WorkOrderDecoration.create(BUILD, pack, path, name, anchor, NOT_MIRRORED[facing], 0)}, {@code setBlueprint},
 *       {@code IWorkManager#addWorkOrder(order, false)} (ground truth section 4). A finished order removes itself; when
 *       {@code getWorkOrder(id)} returns null the piece counts as built only if at least 90% of the blueprint's blocks
 *       (not air, not Structurize placeholders) stand at the cell ({@link WallPlace#standing}); otherwise the order was
 *       removed by a player and raising stops ({@code wallStop} "removed") until resumed on the page. An order MineColonies
 *       refuses (outside the claim) stops it with "refused".</li>
 *   <li><b>Paste of simulated pieces</b> for an AI outpost that is a real colony: pieces the simulation built
 *       ({@code WallDay.build}) but which do not stand yet ({@code WallPlan.Cell.placed} below {@code built}) are pasted with
 *       Structurize's {@link CreativeStructureHandler} once the cell's chunks are loaded, one at a time, only on a plan made
 *       on real terrain. An outpost that was simulated and became a real colony gets a plan on real terrain that keeps the
 *       wall's level ({@code OutpostWalls}, {@link WallPlace#carry}), so its pieces are pasted on the real ground.</li>
 *   <li><b>Guards</b> at dawn: citizens of a real outpost with a guard job ({@code IJob#isGuard}, as
 *       {@code WarService.captureStep} counts them) into {@code OutpostRecord.guards}; a player's outpost is rated then
 *       ({@code WallDay.rate}), an AI one by its simulated day.</li>
 * </ul>
 * Never loads a chunk.
 */
public final class OutpostWallWorks
{
    /** How often outposts are checked for an order to queue, a finished order or a piece to paste. */
    static final int CHECK_TICKS = 100;
    /** A paste not finished in this many ticks is given up (tried again later). */
    static final int PASTE_TIMEOUT = 2400;

    private static Load load;
    private static Paste paste;
    private static int ordered;
    private static int finished;
    private static int pasted;

    private OutpostWallWorks()
    {
    }

    static void clear()
    {
        load = null;
        paste = null;
        ordered = 0;
        finished = 0;
        pasted = 0;
    }

    /** Work orders queued since the server started (GameTests). */
    public static int orderedCount()
    {
        return ordered;
    }

    /** Pieces a builder finished since the server started (GameTests). */
    public static int finishedCount()
    {
        return finished;
    }

    /** Simulated pieces pasted since the server started (GameTests). */
    public static int pastedCount()
    {
        return pasted;
    }

    static boolean enabled()
    {
        return NationsConfig.loaded() && Outposts.settings != null && Outposts.settings.enabled();
    }

    // ------------------------------------------------------------------------------------------------------- tick

    static void tick(final NationsService svc)
    {
        if (!enabled())
        {
            return;
        }
        if (load != null && load.future.isDone())
        {
            final Load l = load;
            load = null;
            try
            {
                loaded(svc, l);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations] outpost wall order for {} failed: {}", l.id, e.toString());
            }
        }
        if (paste != null)
        {
            try
            {
                advance(svc);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations] outpost wall paste for {} failed: {}", paste.id, e.toString());
                paste = null;
            }
        }
        if (svc.ticks() % CHECK_TICKS != 0)
        {
            return;
        }
        for (final Settlement s : List.copyOf(svc.state().settlements.values()))
        {
            if (!Outposts.isOutpost(s) || s.state != SettlementState.REAL)
            {
                continue;
            }
            final OutpostRecord r = Outposts.record(svc.state(), s);
            if (r == null || r.wall == null || !r.wall.ok() || !WallPlace.fits(r.wall))
            {
                continue;
            }
            final IColony colony = RealColonies.colony(s);
            final ServerLevel level = svc.server().getLevel(RealColonies.dimension(s.dimension));
            if (colony == null || level == null)
            {
                continue;
            }
            if (s.playerOwned)
            {
                orders(svc, s, r, colony, level);
            }
            if (paste == null && r.wall.real)
            {
                startPaste(svc, s, r, level);
            }
        }
    }

    /** True when every chunk under cell {@code i} is loaded (never loads one). */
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

    private static WallStyleDef style(final NationsService svc, final Settlement s)
    {
        final Nation n = svc.state().nation(s.nation);
        return WallDay.style(svc.content(), n);
    }

    private static BlockPos anchor(final WallPlan p, final int i)
    {
        final int[] a = WallPlace.anchor(p, i);
        return new BlockPos(a[0], a[1], a[2]);
    }

    private static RotationMirror rotation(final WallPlan p, final int i)
    {
        return RotationMirror.NOT_MIRRORED[WallPlace.rotation(p, i)];
    }

    // ------------------------------------------------------------------------------------------- work orders

    /** A blueprint being read for a new order ({@code verify} false) or to check a finished one ({@code verify} true). */
    private record Load(String id, int cell, int level, String pack, String path, boolean verify, CompletableFuture<Blueprint> future)
    {
    }

    private static void orders(final NationsService svc, final Settlement s, final OutpostRecord r, final IColony colony, final ServerLevel level)
    {
        final WallPlan p = r.wall;
        if (r.wallOrder != 0)
        {
            final IServerWorkOrder o = colony.getWorkManager().getWorkOrder(r.wallOrder);
            if (o != null || load != null)
            {
                return; // still being built, or a blueprint is being read
            }
            if (r.wallOrderCell < 0 || r.wallOrderCell >= p.loop.size())
            {
                clearOrder(r);
                svc.markDirty();
                return;
            }
            if (!cellLoaded(level, p, r.wallOrderCell))
            {
                return; // check what stands once the cell is loaded
            }
            final WallStyleDef style = style(svc, s);
            final String path = WallPlace.path(style, p, r.wallOrderCell, r.wallOrderLevel);
            if (style == null || path == null)
            {
                stop(svc, s, r, "blueprint");
                return;
            }
            load = new Load(s.id, r.wallOrderCell, r.wallOrderLevel, style.pack, path, true,
                StructurePacks.getBlueprintFuture(style.pack, path, level.registryAccess()));
            return;
        }
        final int lvl = WallBuild.level(p);
        if (r.wallStop != null || r.wallTarget <= lvl || load != null)
        {
            return;
        }
        final int i = WallBuild.next(p, r.wallTarget);
        if (i < 0)
        {
            return;
        }
        final int need = WallBuild.need(p, i, r.wallTarget);
        final WallStyleDef style = style(svc, s);
        final String path = WallPlace.path(style, p, i, need);
        if (style == null || path == null || style.pack == null)
        {
            stop(svc, s, r, "blueprint");
            return;
        }
        load = new Load(s.id, i, need, style.pack, path, false, StructurePacks.getBlueprintFuture(style.pack, path, level.registryAccess()));
    }

    private static void loaded(final NationsService svc, final Load l)
    {
        final Settlement s = svc.state().settlement(l.id);
        final OutpostRecord r = Outposts.record(svc.state(), s);
        final IColony colony = s == null ? null : RealColonies.colony(s);
        final ServerLevel level = s == null ? null : svc.server().getLevel(RealColonies.dimension(s.dimension));
        if (r == null || r.wall == null || colony == null || level == null || l.cell >= r.wall.loop.size())
        {
            return;
        }
        final Blueprint bp = l.future.getNow(null);
        if (bp == null)
        {
            ColonyNations.LOGGER.warn("[colonynations] outpost {}: wall blueprint {} in pack {} could not be read", s.name, l.path, l.pack);
            if (l.verify)
            {
                clearOrder(r);
            }
            stop(svc, s, r, "blueprint");
            return;
        }
        final WallPlan p = r.wall;
        if (l.verify)
        {
            bp.setRotationMirror(rotation(p, l.cell), level);
            final int[] counts = count(level, bp, anchor(p, l.cell));
            clearOrder(r);
            if (WallPlace.standing(counts[0], counts[1]))
            {
                WallBuild.markBuilt(p, l.cell, l.level);
                WallPlace.placed(p, l.cell, l.level);
                finished++;
                svc.markDirty();
                ColonyNations.LOGGER.info("[colonynations] outpost {}: wall piece {} built at level {} ({} of {} blocks); wall {}/{} pieces at level {}",
                    s.name, l.cell, l.level, counts[0], counts[1], WallBuild.builtAt(p, r.wallTarget), p.pieces(), r.wallTarget);
                if (WallBuild.level(p) >= r.wallTarget)
                {
                    WallDay.rate(svc.content(), s, r);
                    ColonyNations.LOGGER.info("[colonynations] outpost {}: wall raised to level {}", s.name, WallBuild.level(p));
                }
            }
            else
            {
                ColonyNations.LOGGER.info("[colonynations] outpost {}: the work order for wall piece {} is gone and {} of {} blocks stand: raising stops",
                    s.name, l.cell, counts[0], counts[1]);
                stop(svc, s, r, "removed");
            }
            return;
        }
        if (r.wallOrder != 0 || r.wallStop != null || r.wallTarget <= WallBuild.level(p))
        {
            return;
        }
        final WorkOrderDecoration order = WorkOrderDecoration.create(WorkOrderType.BUILD, l.pack, l.path,
            "Wall " + WallBuild.segment(p, l.cell, l.level).replace('_', ' '), anchor(p, l.cell), rotation(p, l.cell), 0);
        order.setBlueprint(bp, level);
        colony.getWorkManager().addWorkOrder(order, false);
        if (order.getID() == 0 || colony.getWorkManager().getWorkOrder(order.getID()) == null)
        {
            ColonyNations.LOGGER.info("[colonynations] outpost {}: MineColonies refused the work order for wall piece {} at {}", s.name, l.cell,
                order.getLocation().toShortString());
            stop(svc, s, r, "refused");
            return;
        }
        r.wallOrder = order.getID();
        r.wallOrderCell = l.cell;
        r.wallOrderLevel = l.level;
        ordered++;
        svc.markDirty();
        ColonyNations.LOGGER.info("[colonynations] outpost {}: work order {} for wall piece {} ({}) at {}, {}", s.name, order.getID(), l.cell, l.path,
            order.getLocation().toShortString(), rotation(p, l.cell));
    }

    /** Blocks of the (rotated) blueprint standing in the world at {@code anchor}: {matched, counted}. */
    static int[] count(final ServerLevel level, final Blueprint bp, final BlockPos anchor)
    {
        final BlockPos origin = anchor.subtract(bp.getPrimaryBlockOffset());
        int matched = 0;
        int solid = 0;
        for (final BlockInfo info : bp.getBlockInfoAsList())
        {
            final BlockState want = info.getState();
            if (want == null || want.isAir() || "structurize".equals(BuiltInRegistries.BLOCK.getKey(want.getBlock()).getNamespace()))
            {
                continue;
            }
            solid++;
            final BlockState have = level.getBlockState(origin.offset(info.getPos()));
            // Structurize's fancy placement keeps any #minecraft:dirt block where the blueprint has dirt
            // (BlockUtils.areBlockStatesEqual, Structurize 1.0.840 BlockUtils.java:369), so grass under a bank counts.
            if (have.getBlock() == want.getBlock() || (want.is(Blocks.DIRT) && have.is(BlockTags.DIRT)))
            {
                matched++;
            }
        }
        return new int[] {matched, solid};
    }

    private static void clearOrder(final OutpostRecord r)
    {
        r.wallOrder = 0;
        r.wallOrderCell = -1;
        r.wallOrderLevel = 0;
    }

    private static void stop(final NationsService svc, final Settlement s, final OutpostRecord r, final String why)
    {
        r.wallStop = why;
        svc.markDirty();
        ColonyNations.LOGGER.info("[colonynations] outpost {}: raising the wall stopped ({})", s.name, why);
    }

    // ------------------------------------------------------------------------------------------------- paste

    /** One paste of a simulated piece. */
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

    /** Lets Colony Nations see when Structurize finished a paste (as the {@code Materializer} does). */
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

    private static void startPaste(final NationsService svc, final Settlement s, final OutpostRecord r, final ServerLevel level)
    {
        final WallPlan p = r.wall;
        for (final int i : WallPlace.toPlace(p))
        {
            if (r.wallOrder != 0 && r.wallOrderCell == i)
            {
                continue; // the builder has it
            }
            final int built = p.loop.get(i).built;
            final WallStyleDef style = style(svc, s);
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
        final OutpostRecord r = Outposts.record(svc.state(), s);
        final ServerLevel level = s == null ? null : svc.server().getLevel(RealColonies.dimension(s.dimension));
        if (r == null || r.wall == null || level == null || pa.cell >= r.wall.loop.size())
        {
            paste = null;
            return;
        }
        if (svc.ticks() - pa.started > PASTE_TIMEOUT)
        {
            ColonyNations.LOGGER.warn("[colonynations] outpost {}: wall piece {} paste took over {} ticks; tried again later", s.name, pa.cell, PASTE_TIMEOUT);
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
            final RotationMirror rot = rotation(r.wall, pa.cell);
            bp.setRotationMirror(rot, level);
            final CreativeStructureHandler handler = new CreativeStructureHandler(level, anchor(r.wall, pa.cell), bp, rot, true);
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
        ColonyNations.LOGGER.info("[colonynations] outpost {}: simulated wall piece {} pasted at level {} ({} still to paste)", s.name, pa.cell,
            pa.level, WallPlace.toPlace(r.wall).size());
    }

    /** Pastes cell {@code i} now through the same path as a simulated piece (GameTests): returns false when busy. */
    public static boolean pasteForTest(final NationsService svc, final String settlementId, final int i)
    {
        final Settlement s = svc.state().settlement(settlementId);
        final OutpostRecord r = Outposts.record(svc.state(), s);
        final ServerLevel level = s == null ? null : svc.server().getLevel(RealColonies.dimension(s.dimension));
        if (paste != null || r == null || r.wall == null || level == null)
        {
            return false;
        }
        final int built = Math.max(1, r.wall.loop.get(i).built);
        final WallStyleDef style = style(svc, s);
        final String path = WallPlace.path(style, r.wall, i, built);
        if (style == null || path == null)
        {
            return false;
        }
        paste = new Paste(s.id, i, built, StructurePacks.getBlueprintFuture(style.pack, path, level.registryAccess()), svc.ticks());
        return true;
    }

    /** True while a paste runs (GameTests). */
    public static boolean pasting()
    {
        return paste != null;
    }

    // ------------------------------------------------------------------------------------------------- dawn

    /** Each dawn: guards of real outposts ({@code IJob#isGuard}); a player's outpost is rated (design 7.8). */
    public static void onNewDay(final NationsService svc)
    {
        if (!enabled())
        {
            return;
        }
        for (final Settlement s : svc.state().settlements.values())
        {
            if (!Outposts.isOutpost(s) || s.state != SettlementState.REAL)
            {
                continue;
            }
            final OutpostRecord r = Outposts.record(svc.state(), s);
            final IColony colony = RealColonies.colony(s);
            if (r == null || colony == null)
            {
                continue;
            }
            r.guards = guards(colony);
            if (s.playerOwned && r.wall != null)
            {
                WallDay.rate(svc.content(), s, r);
            }
            svc.markDirty();
        }
    }

    /** Citizens of the colony with a guard job ({@code IJob#isGuard}). */
    public static int guards(final IColony colony)
    {
        int g = 0;
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            final IJob<?> job = c.getJob();
            if (job != null && job.isGuard())
            {
                g++;
            }
        }
        return g;
    }
}
