package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.MineColoniesHooks;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.OutpostService;
import com.aexm.colonynations.core.OutpostWallWorks;
import com.aexm.colonynations.core.OutpostWalls;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.data.WallStyleDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.outpost.WallDay;
import com.aexm.colonynations.outpost.WallRaise;
import com.aexm.colonynations.outpost.wall.WallBuild;
import com.aexm.colonynations.outpost.wall.WallPlace;
import com.aexm.colonynations.outpost.wall.WallPlan;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.workorders.IServerWorkOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Outposts Phase 2b part 3 in-game tests (docs/outposts/design.md 7.6 to 7.8), on the real server:
 * <ol>
 *   <li>"The wall blueprints load from the jar": every segment and tower blueprint of every wall style is read from the
 *       structure pack "Colony Nations Walls" through Structurize, one 5 x 5 cell with its anchor at (2, footing rows, 2)
 *       (R-O36: the pack is found in the jar).</li>
 *   <li>"A raised wall is built piece by piece through work orders": a player faction founds an outpost with the charter
 *       (as {@link OutpostWallGameTests} does) on flat ground, the wall is planned, the palisade is raised. Then:
 *       a MineColonies decoration work order stands at the gate cell's anchor with the gate blueprint and the rotation of
 *       its facing; the builder's work is stood in for by pasting the same piece (the paste path of simulated pieces) and
 *       removing the order, after which the piece counts as built and placed, its wall row runs along the facing and the
 *       next piece's order follows; an order removed with nothing built stops the raise, which resumes without a fee;
 *       a second piece is finished the same way while the gate's wall row is broken and the wall checked (part 3b,
 *       design 7.9): the gate is found damaged, the builder gets a repair order for it first, and once it stands again it
 *       counts as placed; a piece marked built in the simulation is pasted by itself (as an AI outpost's, through the
 *       {@code testPasteFor} hook); and the dawn guard count and rating run.</li>
 * </ol>
 * Everything added is removed again (blocks put back as superflat ground) and the id counter restored. Lines starting
 * with {@code [colonynations-test] outpost wall build} in the log tell what happened. No builder works here: whether a
 * real builder finishes the orders is an in-game check (design 18).
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OutpostWallBuildGameTests
{
    private static final int X = 320_000;
    private static final int Z = -60_000;
    private static final int SITE_X = X + 20 * 16;
    private static final int EMERALDS = 90;
    private static final int PARENT_PEOPLE = 8;
    /** Ticks to wait for each step before failing. */
    private static final int STEP_WAIT = 700;

    private OutpostWallBuildGameTests()
    {
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] outpost wall build: {}", line);
    }

    // --------------------------------------------------------------------------------------- blueprints load

    /**
     * R-O35/R-O36: the wall blueprints (135 since Phase 5b part 2: nine styles of fifteen) are found in the jar's pack and
     * have the size and anchor the builder expects.
     */
    @GameTest(template = "empty", timeoutTicks = 800, batch = "colonynations_outpostbuild")
    public static void theWallBlueprintsLoadFromTheJar(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Map<String, CompletableFuture<Blueprint>> futures = new LinkedHashMap<>();
        final Map<String, Integer> footing = new LinkedHashMap<>();
        final String[] failure = {null};
        helper.succeedWhen(() -> {
            if (failure[0] != null)
            {
                throw new GameTestAssertException(failure[0]);
            }
            final NationsService svc = NationsService.of(level.getServer());
            if (futures.isEmpty())
            {
                final Set<String> packs = new LinkedHashSet<>();
                for (final WallStyleDef st : svc.content().wallStyles.values())
                {
                    packs.add(st.pack);
                }
                for (final String pack : packs)
                {
                    if (!StructurePacks.hasPack(pack))
                    {
                        throw new GameTestAssertException("waiting for pack " + pack);
                    }
                }
                for (final WallStyleDef st : svc.content().wallStyles.values())
                {
                    for (int l = 1; l <= WallStyleDef.LEVELS.size(); l++)
                    {
                        final WallStyleDef.Level lv = st.level(l);
                        if (lv == null)
                        {
                            continue;
                        }
                        for (final Map.Entry<String, String> e : lv.segments.entrySet())
                        {
                            final String key = st.pack + " | " + e.getValue();
                            if (futures.containsKey(key))
                            {
                                continue;
                            }
                            futures.put(key, StructurePacks.getBlueprintFuture(st.pack, e.getValue(), level.registryAccess()));
                            final String piece = e.getKey();
                            footing.put(key, 1 + (piece.startsWith("slope") ? Integer.parseInt(piece.substring(5)) : 0));
                        }
                    }
                }
            }
            for (final CompletableFuture<Blueprint> f : futures.values())
            {
                if (!f.isDone())
                {
                    throw new GameTestAssertException("waiting for blueprints");
                }
            }
            for (final Map.Entry<String, CompletableFuture<Blueprint>> e : futures.entrySet())
            {
                final Blueprint bp = e.getValue().getNow(null);
                String bad = null;
                if (bp == null)
                {
                    bad = "did not load";
                }
                else if (bp.getSizeX() != WallPlace.CELL || bp.getSizeZ() != WallPlace.CELL)
                {
                    bad = "is " + bp.getSizeX() + " x " + bp.getSizeZ() + ", not one 5 x 5 cell";
                }
                else if (bp.getPrimaryBlockOffset().getX() != WallPlace.OFFSET || bp.getPrimaryBlockOffset().getZ() != WallPlace.OFFSET
                    || bp.getPrimaryBlockOffset().getY() != footing.get(e.getKey()))
                {
                    bad = "has its anchor at " + bp.getPrimaryBlockOffset().toShortString() + ", not (2, " + footing.get(e.getKey()) + ", 2)";
                }
                if (bad != null)
                {
                    failure[0] = e.getKey() + " " + bad;
                    note("FAILED " + failure[0]);
                    throw new GameTestAssertException(failure[0]);
                }
            }
            note("PASSED: " + futures.size() + " wall blueprints load, each one 5 x 5 cell anchored at (2, footing, 2)");
        });
    }

    // ------------------------------------------------------------------------------------- built by orders

    private enum Stage
    {
        SETUP,
        FOUND,
        PLAN,
        ORDER,
        PASTE,
        FINISH,
        NEXT,
        REMOVED,
        RESUMED,
        SECOND,
        SURVEY,
        REPAIR,
        REPAIR_PASTE,
        REPAIRED,
        AUTOPASTE,
        DAWN,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        /** Cells pasted (loop index), to put the ground back. */
        final Set<Integer> pastedCells = new LinkedHashSet<>();
        Stage stage = Stage.SETUP;
        String failure;
        int wait;
        int waited;
        long nextId = -1;
        int plannedBefore;
        int orderedBefore;
        int finishedBefore;
        int pastedBefore;
        int repairedBefore;
        int firstCell = -1;
        int secondCell = -1;
        int autoCell = -1;
        ServerPlayer founder;
        IColony parentColony;
        IColony outpostColony;
        Settlement parent;
        Settlement outpost;
        String nation;
        WallPlan plan;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        static void check(final boolean ok, final String what)
        {
            if (!ok)
            {
                throw new IllegalStateException(what);
            }
        }

        private void waiting(final String what)
        {
            check(++waited < STEP_WAIT, what + " after " + waited + " ticks");
        }

        private void next(final Stage s)
        {
            stage = s;
            waited = 0;
        }

        @Override
        public void run()
        {
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                return;
            }
            if (wait > 0)
            {
                wait--;
                return;
            }
            final NationsService svc = NationsService.of(level.getServer());
            try
            {
                switch (stage)
                {
                    case SETUP -> setup(svc);
                    case FOUND -> found(svc);
                    case PLAN -> plan(svc);
                    case ORDER -> order(svc);
                    case PASTE -> paste(svc);
                    case FINISH -> finish(svc);
                    case NEXT -> nextOrder(svc);
                    case REMOVED -> removed(svc);
                    case RESUMED -> resumed(svc);
                    case SECOND -> second(svc);
                    case SURVEY -> survey(svc);
                    case REPAIR -> repairOrder(svc);
                    case REPAIR_PASTE -> repairPaste(svc);
                    case REPAIRED -> repaired(svc);
                    case AUTOPASTE -> autopaste(svc);
                    case DAWN -> dawn(svc);
                    default -> {
                    }
                }
                if (stage == Stage.DONE)
                {
                    note("PASSED");
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] outpost wall build threw", e);
                failure = e instanceof IllegalStateException ? e.getMessage() : e.toString();
                note("FAILED " + failure);
                stage = Stage.FAILED;
            }
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                cleanUp(svc);
            }
        }

        private OutpostRecord record(final NationsService svc)
        {
            return svc.state().outposts.get(outpost.id);
        }

        // ---------------------------------------------------------------------------------------- stages

        private void setup(final NationsService svc)
        {
            check(Outposts.settings.enabled(), "outposts.enabled is off");
            final WorldState state = svc.state();
            nextId = state.nextId;
            forceLoad(X, Z, 2);
            forceLoad(SITE_X, Z, 2 + OutpostWalls.ROAD_RING_CHUNKS);
            founder = QuietPlayer.create(level, "CNWallBuilder");
            final BlockPos home = new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z);
            parentColony = IColonyManager.getInstance().createColony(level, home, founder, "Wall Build Home", "Caledonia");
            check(parentColony != null, "the parent colony was not created");
            MineColoniesHooks.registerPlayerColony(svc, parentColony);
            parent = PlayerNations.find(state, level.dimension().location().toString(), parentColony.getID());
            check(parent != null && parent.playerOwned, "the parent colony was not recorded as a player colony");
            nation = parent.nation;
            for (int i = 0; i < PARENT_PEOPLE; i++)
            {
                final ICitizenData c = parentColony.getCitizenManager().spawnOrCreateCivilian((ICitizenData) null, level,
                    new ArrayList<>(List.of(home.above())), true);
                check(c != null, "parent citizen " + i + " was not created");
            }
            final int y = TerrainProbe.baseHeight(level, SITE_X, Z);
            founder.moveTo(SITE_X + 0.5, y, Z + 0.5, 0.0f, 0.0f);
            founder.getInventory().add(new ItemStack(Items.EMERALD, EMERALDS));
            founder.getInventory().add(new ItemStack(ModBlocks.blockHutTownHall.asItem()));
            next(Stage.FOUND);
            wait = 2;
        }

        private void found(final NationsService svc)
        {
            final Nation n = svc.state().nation(nation);
            final OutpostService.Charter r = OutpostService.foundForPlayer(svc, founder, n, true);
            check(r.outpost() != null, "not founded: failures " + r.check().failures() + ", problem " + r.problem());
            outpost = r.outpost();
            outpostColony = RealColonies.colony(outpost);
            check(outpostColony != null, "the outpost's colony does not exist");
            plannedBefore = OutpostWalls.plannedCount();
            check(OutpostWalls.request(svc, outpost.id), "the plan request was refused");
            note("founded " + outpost.name + " (" + outpost.id + "), centre " + outpostColony.getCenter().toShortString());
            next(Stage.PLAN);
        }

        private void plan(final NationsService svc)
        {
            final OutpostRecord rec = record(svc);
            if (OutpostWalls.plannedCount() <= plannedBefore || rec.wall == null || OutpostWalls.busy(outpost.id))
            {
                waiting("no wall plan");
                return;
            }
            plan = rec.wall;
            note("plan: " + plan.status + ", " + plan.loop.size() + " loop cells, " + OutpostWalls.summary(plan) + ", gates " + plan.gates.size()
                + ", real " + plan.real);
            check(plan.ok() && plan.real && !plan.gates.isEmpty(), "no buildable plan on real terrain: " + plan.status + " " + plan.reason);
            check(WallPlace.fits(plan), "cell size " + plan.cell);
            // The page's "Raise wall" (the fee path is in WallRaiseTest): the Sovereign may raise the palisade.
            final Nation n = svc.state().nation(nation);
            final WallRaise.Verdict v = WallRaise.check(n, founder.getUUID().toString(), svc.content().outpostRules(), rec, 99);
            check(v == WallRaise.Verdict.OK, "raise refused: " + v);
            check(WallRaise.raise(rec) == 1, "not raised to the palisade");
            firstCell = WallBuild.next(plan, 1);
            check(firstCell == plan.gates.get(0), "the first piece is not the gate");
            orderedBefore = OutpostWallWorks.orderedCount();
            next(Stage.ORDER);
        }

        private void order(final NationsService svc)
        {
            final OutpostRecord rec = record(svc);
            if (OutpostWallWorks.orderedCount() <= orderedBefore || rec.wallOrder == 0)
            {
                check(rec.wallStop == null, "raising stopped: " + rec.wallStop);
                waiting("no work order");
                return;
            }
            check(rec.wallOrderCell == firstCell && rec.wallOrderLevel == 1, "order for cell " + rec.wallOrderCell + " level " + rec.wallOrderLevel);
            final IServerWorkOrder o = outpostColony.getWorkManager().getWorkOrder(rec.wallOrder);
            check(o != null, "work order " + rec.wallOrder + " is not in the colony");
            final int[] a = WallPlace.anchor(plan, firstCell);
            final String path = WallPlace.path(WallDay.style(svc.content(), svc.state().nation(nation)), plan, firstCell, 1);
            check(o.getLocation().equals(new BlockPos(a[0], a[1], a[2])), "order at " + o.getLocation().toShortString() + ", anchor " + a[0] + " " + a[1] + " " + a[2]);
            check(path != null && path.equals(o.getStructurePath()), "order blueprint " + o.getStructurePath() + ", expected " + path);
            check(o.getRotationMirror() == RotationMirror.NOT_MIRRORED[WallPlace.rotation(plan, firstCell)],
                "order rotation " + o.getRotationMirror() + " for facing " + plan.loop.get(firstCell).facing);
            note("order " + rec.wallOrder + " for the gate at " + o.getLocation().toShortString() + ", " + o.getStructurePath() + ", " + o.getRotationMirror());
            // The builder is stood in for: the same piece is pasted, then the order removed.
            check(OutpostWallWorks.pasteForTest(svc, outpost.id, firstCell), "the paste did not start");
            pastedCells.add(firstCell);
            next(Stage.PASTE);
        }

        private void paste(final NationsService svc)
        {
            if (OutpostWallWorks.pasting())
            {
                waiting("the paste did not finish");
                return;
            }
            checkPiece(firstCell);
            final OutpostRecord rec = record(svc);
            finishedBefore = OutpostWallWorks.finishedCount();
            orderedBefore = OutpostWallWorks.orderedCount();
            outpostColony.getWorkManager().removeWorkOrder(rec.wallOrder);
            next(Stage.FINISH);
        }

        private void finish(final NationsService svc)
        {
            final OutpostRecord rec = record(svc);
            if (OutpostWallWorks.finishedCount() <= finishedBefore)
            {
                check(rec.wallStop == null, "the pasted piece was not recognised: raising stopped (" + rec.wallStop + ")");
                waiting("the finished piece was not counted");
                return;
            }
            final WallPlan.Cell c = rec.wall.loop.get(firstCell);
            check(c.built == 1 && c.placed == 1, "gate cell built " + c.built + ", placed " + c.placed);
            secondCell = WallBuild.next(rec.wall, 1);
            check(secondCell >= 0 && secondCell != firstCell, "no next piece");
            note("the gate counts as built; next piece " + secondCell);
            next(Stage.NEXT);
        }

        private void nextOrder(final NationsService svc)
        {
            final OutpostRecord rec = record(svc);
            if (OutpostWallWorks.orderedCount() <= orderedBefore || rec.wallOrder == 0)
            {
                waiting("no order for the second piece");
                return;
            }
            check(rec.wallOrderCell == secondCell, "second order for cell " + rec.wallOrderCell + ", expected " + secondCell);
            // A player removes the order with nothing built: raising stops.
            outpostColony.getWorkManager().removeWorkOrder(rec.wallOrder);
            next(Stage.REMOVED);
        }

        private void removed(final NationsService svc)
        {
            final OutpostRecord rec = record(svc);
            if (rec.wallStop == null)
            {
                waiting("raising did not stop after the order was removed");
                return;
            }
            check("removed".equals(rec.wallStop), "stopped for " + rec.wallStop);
            check(rec.wallOrder == 0 && rec.wall.loop.get(secondCell).built == 0, "the removed piece counts as built");
            final Nation n = svc.state().nation(nation);
            check(WallRaise.mayResume(n, founder.getUUID().toString(), rec), "the Sovereign may not resume");
            WallRaise.resume(rec);
            orderedBefore = OutpostWallWorks.orderedCount();
            note("raising stopped (removed) and resumed");
            next(Stage.RESUMED);
        }

        private void resumed(final NationsService svc)
        {
            final OutpostRecord rec = record(svc);
            if (OutpostWallWorks.orderedCount() <= orderedBefore || rec.wallOrder == 0)
            {
                waiting("no order after resuming");
                return;
            }
            check(rec.wallOrderCell == secondCell, "resumed order for cell " + rec.wallOrderCell);
            // Part 3b: the builder is stood in for again on the second piece.
            check(OutpostWallWorks.pasteForTest(svc, outpost.id, secondCell), "the second paste did not start");
            pastedCells.add(secondCell);
            next(Stage.SECOND);
        }

        private void second(final NationsService svc)
        {
            if (OutpostWallWorks.pasting())
            {
                waiting("the second paste did not finish");
                return;
            }
            checkPiece(secondCell);
            final OutpostRecord rec = record(svc);
            // Design 7.9: a raider or a player breaks the gate's wall row above the ground (9 of its 14 blocks), then the
            // Sovereign presses "Check wall" while the second piece's order is finished.
            breakRow(firstCell);
            check(OutpostWallWorks.requestCheck(svc, outpost.id, Integer.MAX_VALUE), "the wall check was refused");
            check(!OutpostWallWorks.requestCheck(svc, outpost.id, Integer.MAX_VALUE), "a second check was queued");
            finishedBefore = OutpostWallWorks.finishedCount();
            outpostColony.getWorkManager().removeWorkOrder(rec.wallOrder);
            next(Stage.SURVEY);
        }

        private void survey(final NationsService svc)
        {
            final OutpostRecord rec = record(svc);
            if (OutpostWallWorks.checking(outpost.id) || OutpostWallWorks.finishedCount() <= finishedBefore)
            {
                check(rec.wallStop == null, "work stopped: " + rec.wallStop);
                waiting("the wall check or the second piece did not finish");
                return;
            }
            final WallPlan.Cell gate = rec.wall.loop.get(firstCell);
            final WallPlan.Cell two = rec.wall.loop.get(secondCell);
            check(rec.wallDamaged == 1, "the check found " + rec.wallDamaged + " damaged pieces, not 1");
            check(gate.built == 1 && gate.placed == 0, "damaged gate built " + gate.built + ", placed " + gate.placed);
            check(two.built == 1 && two.placed == 1, "second piece built " + two.built + ", placed " + two.placed);
            note("wall check: the broken gate is damaged, the second piece stands");
            orderedBefore = OutpostWallWorks.orderedCount();
            next(Stage.REPAIR);
        }

        private void repairOrder(final NationsService svc)
        {
            final OutpostRecord rec = record(svc);
            if (OutpostWallWorks.orderedCount() <= orderedBefore || rec.wallOrder == 0)
            {
                check(rec.wallStop == null, "work stopped: " + rec.wallStop);
                waiting("no repair order");
                return;
            }
            check(rec.wallOrderCell == firstCell && rec.wallOrderRepair && rec.wallOrderLevel == 1,
                "order for cell " + rec.wallOrderCell + " (repair " + rec.wallOrderRepair + ", level " + rec.wallOrderLevel + "), expected the gate first");
            final IServerWorkOrder o = outpostColony.getWorkManager().getWorkOrder(rec.wallOrder);
            check(o != null, "repair order " + rec.wallOrder + " is not in the colony");
            final int[] a = WallPlace.anchor(plan, firstCell);
            check(o.getLocation().equals(new BlockPos(a[0], a[1], a[2])), "repair order at " + o.getLocation().toShortString());
            note("repair order " + rec.wallOrder + " for the gate at " + o.getLocation().toShortString());
            check(OutpostWallWorks.pasteForTest(svc, outpost.id, firstCell), "the repair paste did not start");
            next(Stage.REPAIR_PASTE);
        }

        private void repairPaste(final NationsService svc)
        {
            if (OutpostWallWorks.pasting())
            {
                waiting("the repair paste did not finish");
                return;
            }
            checkPiece(firstCell);
            repairedBefore = OutpostWallWorks.repairedCount();
            outpostColony.getWorkManager().removeWorkOrder(record(svc).wallOrder);
            next(Stage.REPAIRED);
        }

        private void repaired(final NationsService svc)
        {
            final OutpostRecord rec = record(svc);
            if (OutpostWallWorks.repairedCount() <= repairedBefore)
            {
                check(rec.wallStop == null, "the repaired piece was not recognised: work stopped (" + rec.wallStop + ")");
                waiting("the repaired piece was not counted");
                return;
            }
            check(rec.wall.loop.get(firstCell).placed == 1, "the gate is not placed again");
            check(WallPlace.toPlace(rec.wall).isEmpty(), "pieces still wait: " + WallPlace.toPlace(rec.wall));
            note("the gate is put back");
            // A piece the simulation built (as for an AI outpost) is pasted by itself.
            final List<Integer> todo = WallBuild.todo(rec.wall, 1);
            autoCell = -1;
            for (int k = todo.size() - 1; k >= 0; k--)
            {
                if (todo.get(k) != rec.wallOrderCell)
                {
                    autoCell = todo.get(k);
                    break;
                }
            }
            check(autoCell >= 0, "no piece left to simulate");
            WallBuild.markBuilt(rec.wall, autoCell, 1);
            pastedCells.add(autoCell);
            pastedBefore = OutpostWallWorks.pastedCount();
            OutpostWallWorks.testPasteFor = outpost.id;
            next(Stage.AUTOPASTE);
        }

        private void autopaste(final NationsService svc)
        {
            final OutpostRecord rec = record(svc);
            if (OutpostWallWorks.pastedCount() <= pastedBefore || rec.wall.loop.get(autoCell).placed < 1)
            {
                waiting("the simulated piece was not pasted");
                return;
            }
            checkPiece(autoCell);
            OutpostWallWorks.testPasteFor = null;
            note("simulated piece " + autoCell + " (" + rec.wall.loop.get(autoCell).piece + ") pasted");
            next(Stage.DAWN);
        }

        private void dawn(final NationsService svc)
        {
            final OutpostRecord rec = record(svc);
            rec.guards = -1;
            OutpostWallWorks.onNewDay(svc);
            check(rec.guards == 0, "guards counted " + rec.guards + " (the outpost has no guard)");
            check(rec.wallLevel == WallBuild.level(rec.wall), "rating not run");
            note("dawn: guards " + rec.guards + ", level " + rec.wallLevel + ", rating " + rec.defense);
            stage = Stage.DONE;
        }

        /**
         * A straight-like piece (gate, straight, slope) stands along its facing: the two ends of its wall row are solid on the
         * first row above the ground; the cell's north-west corner column stays empty. Other pieces: some block of the
         * blueprint row is solid at the anchor.
         */
        private void checkPiece(final int i)
        {
            final WallPlan.Cell c = plan.loop.get(i);
            final int[] a = WallPlace.anchor(plan, i);
            final int nwx = a[0] - WallPlace.OFFSET;
            final int nwz = a[2] - WallPlace.OFFSET;
            final int y = a[1];
            if (c.piece.run())
            {
                final boolean ns = c.facing % 2 == 0;
                final BlockPos e1 = ns ? new BlockPos(nwx, y, nwz + 2) : new BlockPos(nwx + 2, y, nwz);
                final BlockPos e2 = ns ? new BlockPos(nwx + 4, y, nwz + 2) : new BlockPos(nwx + 2, y, nwz + 4);
                check(!level.getBlockState(e1).isAir() && !level.getBlockState(e2).isAir(),
                    "piece " + i + " (" + c.piece + ", facing " + c.facing + "): wall row ends " + level.getBlockState(e1) + " / " + level.getBlockState(e2));
                check(level.getBlockState(new BlockPos(nwx, y, nwz)).isAir(), "piece " + i + ": the cell's corner is not empty");
            }
            else
            {
                check(!level.getBlockState(new BlockPos(a[0], y, a[2])).isAir(), "piece " + i + " (" + c.piece + "): nothing at the anchor");
            }
        }

        /** Breaks the wall row of cell {@code i} above the ground (posts and lintel of a palisade gate). */
        private void breakRow(final int i)
        {
            final WallPlan.Cell c = plan.loop.get(i);
            final int[] a = WallPlace.anchor(plan, i);
            final int nwx = a[0] - WallPlace.OFFSET;
            final int nwz = a[2] - WallPlace.OFFSET;
            final boolean ns = c.facing % 2 == 0;
            for (int k = 0; k < WallPlace.CELL; k++)
            {
                for (int y = a[1]; y < a[1] + 6; y++)
                {
                    level.setBlock(ns ? new BlockPos(nwx + k, y, nwz + 2) : new BlockPos(nwx + 2, y, nwz + k), Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }

        // ------------------------------------------------------------------------------------------- clean up

        private void deleteColony(final IColony colony)
        {
            if (colony == null)
            {
                return;
            }
            try
            {
                for (final ICitizenData c : List.copyOf(colony.getCitizenManager().getCitizens()))
                {
                    c.getEntity().ifPresent(e -> e.remove(Entity.RemovalReason.DISCARDED));
                    colony.getCitizenManager().removeCivilian(c);
                }
                IColonyManager.getInstance().deleteColonyByDimension(colony.getID(), false, level.dimension());
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations-test] outpost wall build: could not delete colony {}: {}", colony.getID(), e.toString());
            }
        }

        private void cleanUp(final NationsService svc)
        {
            final WorldState state = svc.state();
            OutpostWallWorks.testPasteFor = null;
            if (outpostColony != null && outpost != null)
            {
                final OutpostRecord rec = state.outposts.get(outpost.id);
                if (rec != null && rec.wallOrder != 0)
                {
                    outpostColony.getWorkManager().removeWorkOrder(rec.wallOrder);
                    rec.wallOrder = 0;
                }
            }
            if (plan != null)
            {
                for (final int i : pastedCells)
                {
                    final WallPlan.Cell c = plan.loop.get(i);
                    final int nwx = plan.blockX(c);
                    final int nwz = plan.blockZ(c);
                    for (int x = nwx; x < nwx + WallPlace.CELL; x++)
                    {
                        for (int z = nwz; z < nwz + WallPlace.CELL; z++)
                        {
                            for (int y = c.h - 4; y <= c.h + 9; y++)
                            {
                                level.setBlock(new BlockPos(x, y, z), y > c.h ? Blocks.AIR.defaultBlockState()
                                    : y == c.h ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2);
                            }
                        }
                    }
                }
            }
            deleteColony(outpostColony == null && outpost != null ? RealColonies.colony(outpost) : outpostColony);
            deleteColony(parentColony);
            for (final int x : new int[] {X, SITE_X})
            {
                for (final ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(new BlockPos(x, TerrainProbe.baseHeight(level, x, Z), Z)).inflate(90)))
                {
                    e.discard();
                }
            }
            if (nation != null)
            {
                final Nation n = state.nation(nation);
                if (n != null)
                {
                    for (final String id : List.copyOf(n.settlements))
                    {
                        state.settlements.remove(id);
                        state.outposts.remove(id);
                    }
                }
                state.nations.remove(nation);
                state.relations.values().removeIf(r -> nation.equals(r.a) || nation.equals(r.b));
                state.treaties.removeIf(t -> nation.equals(t.a) || nation.equals(t.b));
                state.ledgers.remove(nation);
            }
            if (outpost != null)
            {
                state.settlements.remove(outpost.id);
                state.outposts.remove(outpost.id);
            }
            if (parent != null)
            {
                state.settlements.remove(parent.id);
            }
            if (nextId >= 0)
            {
                state.nextId = nextId;
            }
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
            svc.markDirty();
            NationsGameTests.undrive(this);
        }

        private void forceLoad(final int x, final int z, final int radius)
        {
            final int cx = x >> 4;
            final int cz = z >> 4;
            for (int dx = -radius; dx <= radius; dx++)
            {
                for (int dz = -radius; dz <= radius; dz++)
                {
                    level.setChunkForced(cx + dx, cz + dz, true);
                    level.getChunk(cx + dx, cz + dz);
                    forced.add(new long[] {cx + dx, cz + dz});
                }
            }
        }
    }

    /** Design 7.6 to 7.8: work orders piece by piece, the stop and resume, the paste of a simulated piece, the dawn count. */
    @GameTest(template = "empty", timeoutTicks = 6000, batch = "colonynations_outpostbuild")
    public static void aRaisedWallIsBuiltPieceByPieceThroughWorkOrders(final GameTestHelper helper)
    {
        final Scenario sc = new Scenario(helper.getLevel());
        NationsGameTests.drive(sc);
        helper.succeedWhen(() -> {
            if (sc.stage == Stage.FAILED)
            {
                throw new GameTestAssertException(sc.failure);
            }
            if (sc.stage != Stage.DONE)
            {
                throw new GameTestAssertException("waiting: " + sc.stage);
            }
        });
    }
}
