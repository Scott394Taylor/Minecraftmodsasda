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
import com.aexm.colonynations.outpost.wall.WallRepair;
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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Outposts Phase 2b part 3 (docs/outposts/design.md 7.6 to 7.9): the wall in the world.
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
 *   <li><b>Wall checks</b> (part 3b, design 7.9): each standing piece's blueprint is read again and counted by the same
 *       90% rule, one piece a tick, loaded cells only. A damaged piece no longer counts as placed ({@link WallRepair}), so a
 *       player's outpost gets a builder order for it first ("Wall repair ...", no fee: the builder asks for the blocks),
 *       and an AI outpost (checked each dawn, at most {@code wallPiecesPerDay} pieces) gets it pasted again. Only AI
 *       outposts are pasted; a player's pieces are always built by its builder.</li>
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
    private static int repaired;
    /**
     * GameTest hook: this player outpost's waiting pieces are pasted as an AI outpost's are (null in play), so the paste
     * of a simulated piece can be tested without turning the outpost into an AI settlement.
     */
    public static volatile String testPasteFor;
    /** Wall checks waiting (design 7.9); the first runs, one piece a tick. */
    private static final ArrayDeque<Survey> surveys = new ArrayDeque<>();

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
        repaired = 0;
        surveys.clear();
        testPasteFor = null;
    }

    /** Damaged pieces a builder put back since the server started (GameTests). */
    public static int repairedCount()
    {
        return repaired;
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
        if (!surveys.isEmpty())
        {
            try
            {
                survey(svc);
            }
            catch (final RuntimeException e)
            {
                final Survey sv = surveys.poll();
                ColonyNations.LOGGER.warn("[colonynations] outpost wall check for {} failed: {}", sv == null ? "-" : sv.id, e.toString());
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
            if ((!s.playerOwned || s.id.equals(testPasteFor)) && paste == null && r.wall.real)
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

    /** The style to build, check and paste the outpost's wall in: pinned once a piece stands (Phase 5b part 2, D-O105). */
    private static WallStyleDef style(final NationsService svc, final Settlement s)
    {
        final Nation n = svc.state().nation(s.nation);
        return WallDay.pin(svc.content(), n, Outposts.record(svc.state(), s));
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
    private record Load(String id, int cell, int level, String pack, String path, boolean verify, boolean repair, CompletableFuture<Blueprint> future)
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
            load = new Load(s.id, r.wallOrderCell, r.wallOrderLevel, style.pack, path, true, r.wallOrderRepair,
                StructurePacks.getBlueprintFuture(style.pack, path, level.registryAccess()));
            return;
        }
        if (r.wallStop != null || load != null)
        {
            return;
        }
        // Part 3b (design 7.9): a damaged piece is put back first, by the builder, at the level it was built.
        final List<Integer> fix = WallPlace.toPlace(p);
        if (!fix.isEmpty())
        {
            final int i = fix.get(0);
            final int built = p.loop.get(i).built;
            final WallStyleDef style = style(svc, s);
            final String path = WallPlace.path(style, p, i, built);
            if (style == null || path == null || style.pack == null)
            {
                stop(svc, s, r, "blueprint");
                return;
            }
            load = new Load(s.id, i, built, style.pack, path, false, true, StructurePacks.getBlueprintFuture(style.pack, path, level.registryAccess()));
            return;
        }
        final int lvl = WallBuild.level(p);
        if (r.wallTarget <= lvl)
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
        load = new Load(s.id, i, need, style.pack, path, false, false, StructurePacks.getBlueprintFuture(style.pack, path, level.registryAccess()));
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
                if (l.repair)
                {
                    repaired++;
                    ColonyNations.LOGGER.info("[colonynations] outpost {}: damaged wall piece {} put back at level {} ({} of {} blocks); {} still to put back",
                        s.name, l.cell, l.level, counts[0], counts[1], WallPlace.toPlace(p).size());
                    return;
                }
                ColonyNations.LOGGER.info("[colonynations] outpost {}: wall piece {} built at level {} ({} of {} blocks); wall {}/{} pieces at level {}",
                    s.name, l.cell, l.level, counts[0], counts[1], WallBuild.builtAt(p, r.wallTarget), p.pieces(), r.wallTarget);
                if (WallBuild.level(p) >= r.wallTarget)
                {
                    WallDay.rate(svc.content(), s, r, government(svc, s));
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
        final WallPlan.Cell cell = p.loop.get(l.cell);
        if (r.wallOrder != 0 || r.wallStop != null || (l.repair ? cell.placed >= cell.built : r.wallTarget <= WallBuild.level(p)))
        {
            return;
        }
        final WorkOrderDecoration order = WorkOrderDecoration.create(WorkOrderType.BUILD, l.pack, l.path,
            (l.repair ? "Wall repair " : "Wall ") + WallBuild.segment(p, l.cell, l.level).replace('_', ' '), anchor(p, l.cell), rotation(p, l.cell), 0);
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
        r.wallOrderRepair = l.repair;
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
        r.wallOrderRepair = false;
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

    // ------------------------------------------------------------------------------------------------ checks

    /** One wall check (design 7.9): reads each standing piece's blueprint again and counts its blocks. */
    private static final class Survey
    {
        final String id;
        final int limit;
        final List<Integer> cells = new ArrayList<>();
        WallPlan plan;
        int at;
        int checked;
        int skipped;
        int damaged;
        int cell = -1;
        CompletableFuture<Blueprint> future;
        long started;

        Survey(final String id, final int limit)
        {
            this.id = id;
            this.limit = limit;
        }
    }

    /**
     * Queues a wall check of the REAL outpost {@code settlementId} (the Government page's "Check the wall", the admin
     * line, an AI outpost at dawn): pieces below the 90% rule are marked damaged, at most {@code limit} of them, and wait
     * again for their order (player) or paste (AI). Returns false when one is already queued or the outpost has no
     * standing piece.
     */
    public static boolean requestCheck(final NationsService svc, final String settlementId, final int limit)
    {
        final Settlement s = svc.state().settlement(settlementId);
        final OutpostRecord r = Outposts.record(svc.state(), s);
        if (!enabled() || s == null || s.state != SettlementState.REAL || r == null || r.wall == null || !WallPlace.fits(r.wall)
            || WallRepair.standing(r.wall) == 0 || checking(settlementId))
        {
            return false;
        }
        surveys.add(new Survey(settlementId, Math.max(0, limit)));
        return true;
    }

    /** True while a wall check of this settlement waits or runs. */
    public static boolean checking(final String settlementId)
    {
        for (final Survey sv : surveys)
        {
            if (sv.id.equals(settlementId))
            {
                return true;
            }
        }
        return false;
    }

    private static void survey(final NationsService svc)
    {
        final Survey sv = surveys.peek();
        final Settlement s = svc.state().settlement(sv.id);
        final OutpostRecord r = Outposts.record(svc.state(), s);
        final ServerLevel level = s == null ? null : svc.server().getLevel(RealColonies.dimension(s.dimension));
        if (r == null || r.wall == null || level == null || s.state != SettlementState.REAL || (sv.plan != null && sv.plan != r.wall))
        {
            surveys.poll(); // gone, or planned again meanwhile
            return;
        }
        final WallPlan p = r.wall;
        if (sv.plan == null)
        {
            sv.plan = p;
            sv.cells.addAll(WallRepair.toCheck(p, r.wallOrder != 0 ? r.wallOrderCell : -1));
        }
        if (sv.future == null)
        {
            final WallStyleDef style = style(svc, s);
            while (sv.at < sv.cells.size())
            {
                final int i = sv.cells.get(sv.at);
                final WallPlan.Cell c = p.loop.get(i);
                final String path = WallPlace.path(style, p, i, c.placed);
                if (c.placed <= 0 || (r.wallOrder != 0 && r.wallOrderCell == i) || path == null || style.pack == null)
                {
                    sv.at++;
                    continue;
                }
                if (!cellLoaded(level, p, i))
                {
                    sv.skipped++;
                    sv.at++;
                    continue;
                }
                sv.cell = i;
                sv.started = svc.ticks();
                sv.future = StructurePacks.getBlueprintFuture(style.pack, path, level.registryAccess());
                return;
            }
            surveys.poll();
            r.wallDamaged = sv.damaged;
            svc.markDirty();
            ColonyNations.LOGGER.info("[colonynations] outpost {}: wall check: {} pieces read, {} damaged, {} not loaded", s.name, sv.checked,
                sv.damaged, sv.skipped);
            return;
        }
        if (!sv.future.isDone())
        {
            if (svc.ticks() - sv.started > PASTE_TIMEOUT)
            {
                sv.future = null;
                sv.skipped++;
                sv.at++;
            }
            return;
        }
        final Blueprint bp = sv.future.getNow(null);
        sv.future = null;
        sv.at++;
        final WallPlan.Cell c = p.loop.get(sv.cell);
        if (bp == null || c.placed <= 0 || !cellLoaded(level, p, sv.cell))
        {
            sv.skipped++;
            return;
        }
        bp.setRotationMirror(rotation(p, sv.cell), level);
        final int[] counts = count(level, bp, anchor(p, sv.cell));
        sv.checked++;
        if (!WallPlace.standing(counts[0], counts[1]) && sv.damaged < sv.limit && WallRepair.damage(p, sv.cell))
        {
            sv.damaged++;
            svc.markDirty();
            ColonyNations.LOGGER.info("[colonynations] outpost {}: wall piece {} is damaged ({} of {} blocks stand); it waits to be put back", s.name,
                sv.cell, counts[0], counts[1]);
        }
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
                WallDay.rate(svc.content(), s, r, government(svc, s));
            }
            else if (r.wall != null && r.wall.real)
            {
                // D-O62: an AI outpost checks its wall each dawn and puts back up to wallPiecesPerDay damaged pieces.
                requestCheck(svc, s.id, svc.content().outpostRules().wallPiecesPerDay);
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

    /** The owner's government id, for its outpost form (Phase 5b); null when the faction is gone. */
    private static String government(final NationsService svc, final Settlement s)
    {
        final com.aexm.colonynations.nation.Nation n = svc.state().nation(s.nation);
        return n == null ? null : n.government;
    }
}
