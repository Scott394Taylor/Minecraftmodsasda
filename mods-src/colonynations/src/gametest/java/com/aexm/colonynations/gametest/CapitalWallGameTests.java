package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.FakeOwners;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.wall.WallBuild;
import com.aexm.colonynations.outpost.wall.WallPlace;
import com.aexm.colonynations.outpost.wall.WallPlan;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.server.CapitalWallWorks;
import com.aexm.colonynations.overhaul.tier.CapitalWallRecord;
import com.aexm.colonynations.overhaul.tier.CapitalWalls;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Tuple;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Spec 10 Phase 3 part 5b (docs/overhaul/design.md 3.5): the wall of an AI capital that is a real colony is planned again
 * on real ground and its simulated pieces are pasted, on a real server. An AI faction ("cnw_ai", its faction capital an
 * abstract town 800 blocks due east) holds a REAL colony owned by its FakePlayer with four huts; the town's wall was
 * planned and its palisade built in simulation ({@link CapitalWalls#plan}, 05's {@code WallBuild.markBuilt}), as
 * {@code CapitalWalls.day} leaves it.
 * <ol>
 *   <li>{@link CapitalWallWorks} plans it again around the colony's buildings on the loaded ground: the plan is real and
 *       closed, every hut is inside, the palisade (level 1) is carried over, and the gate faces east towards the faction
 *       capital.</li>
 *   <li>The pieces the simulation built are pasted with Structurize, one at a time; four pasted pieces stand in the
 *       world.</li>
 *   <li>Stopped between pastes, nothing is left half done.</li>
 * </ol>
 * Only this town is checked, every tick ({@link CapitalWallWorks#testOnly}); the test sleeps 25 ms a tick while it waits
 * ({@link RegionGameTests#pace}), so its tick limits are wall-time limits. Everything added is removed again (blocks put
 * back as superflat ground) and the id counter restored. Lines starting {@code [colonynations-test] capital wall} in the
 * log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CapitalWallGameTests
{
    private static final int X = 890_000;
    private static final int Z = -60_000;
    private static final int CAPITAL_X = X + 800;
    private static final String AI = "cnw_ai";
    private static final String TOWN = "cnw_town";
    /** Huts at (X +- HUT, Z +- HUT). */
    private static final int HUT = 12;
    private static final Block[] HUTS = {ModBlocks.blockHutLumberjack, ModBlocks.blockHutMiner, ModBlocks.blockHutBuilder,
        ModBlocks.blockHutFarmer};
    /** Pieces to see pasted. */
    private static final int PASTES = 4;
    /** Ticks to wait for each step before failing (25 ms each). */
    private static final int STEP_WAIT = 1200;

    private CapitalWallGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        PLAN,
        PASTE,
        STOP,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        final List<BlockPos> huts = new ArrayList<>();
        Stage stage = Stage.SETUP;
        String failure;
        int waited;
        long nextId = -1;
        int plannedBefore;
        int pastedBefore;
        IColony colony;
        Settlement town;
        WallPlan plan;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        static void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] capital wall: {}", line);
        }

        static void check(final boolean ok, final String what)
        {
            if (!ok)
            {
                throw new IllegalStateException(what);
            }
        }

        @Override
        public void run()
        {
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                return;
            }
            final NationsService svc = NationsService.of(level.getServer());
            try
            {
                switch (stage)
                {
                    case SETUP -> setup(svc);
                    case PLAN -> plan(svc);
                    case PASTE -> paste(svc);
                    case STOP -> stop(svc);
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
                ColonyNations.LOGGER.error("[colonynations-test] capital wall threw", e);
                failure = e instanceof IllegalStateException ? e.getMessage() : e.toString();
                note("FAILED " + failure);
                stage = Stage.FAILED;
            }
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                cleanUp(svc);
            }
            else if (stage != Stage.SETUP)
            {
                RegionGameTests.pace();
            }
        }

        private void next(final Stage s)
        {
            stage = s;
            waited = 0;
        }

        private void waiting(final String what)
        {
            check(++waited < STEP_WAIT, what + " after " + waited + " ticks");
        }

        // -------------------------------------------------------------------------------------------- stages

        private void setup(final NationsService svc)
        {
            check(OverhaulConfig.tierSettings().enabled(), "site tiers are off (overhaul.regions or overhaul.tiers.enabled): no wall works run");
            check(OverhaulConfig.capitalWalls(), "overhaul.tiers.capitalWalls is off");
            final WorldState state = svc.state();
            final Content content = svc.content();
            nextId = state.nextId;
            plannedBefore = CapitalWallWorks.plannedCount();
            pastedBefore = CapitalWallWorks.pastedCount();
            forceLoad(X, Z, 4);

            final Nation n = ai(state, content);
            check(n.isAi() && !n.minor, "cnw_ai is not a plain AI faction");
            final BlockPos home = new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z);
            colony = IColonyManager.getInstance().createColony(level, home, FakeOwners.get(level, n), "Wall Capital", "Caledonia");
            check(colony != null, "the colony was not created");
            town = new Settlement();
            town.id = TOWN;
            town.nation = AI;
            town.name = "Wall Capital";
            town.tier = SettlementTier.TOWN;
            town.dimension = level.dimension().location().toString();
            town.x = colony.getCenter().getX();
            town.y = colony.getCenter().getY();
            town.z = colony.getCenter().getZ();
            town.state = SettlementState.REAL;
            town.colonyId = colony.getID();
            town.population = 30;
            town.radius = 30;
            town.buildings.add(new BuildingRecord("townhall", 1));
            state.settlements.put(town.id, town);
            n.settlements.add(town.id);
            int i = 0;
            for (final int dx : new int[] {-HUT, HUT})
            {
                for (final int dz : new int[] {-HUT, HUT})
                {
                    huts.add(place(X + dx, Z + dz, HUTS[i++]));
                }
            }

            // The wall as the simulation leaves it: nominal plan, palisade built, nothing in the world.
            final CapitalWallRecord r = new CapitalWallRecord();
            r.wall = CapitalWalls.plan(town, content.outpostRules(), CAPITAL_X, Z);
            check(r.wall.ok() && !r.wall.real, "the simulated plan is " + r.wall.status);
            for (final int c : WallBuild.todo(r.wall, 1))
            {
                WallBuild.markBuilt(r.wall, c, 1);
            }
            check(WallBuild.level(r.wall) == 1, "the simulated palisade is at level " + WallBuild.level(r.wall));
            r.target = 1;
            r.level = 1;
            r.radius = town.radius;
            r.planned = Math.max(0, OverhaulClock.day());
            state.overhaul.walls.put(town.id, r);
            svc.markDirty();
            note("AI town " + town.id + " (colony " + colony.getID() + ", " + huts.size() + " huts) with a simulated palisade of "
                + r.wall.loop.size() + " loop cells");
            CapitalWallWorks.testOnly = town.id;
            next(Stage.PLAN);
        }

        private void plan(final NationsService svc)
        {
            final CapitalWallRecord r = svc.state().overhaul.walls.get(TOWN);
            check(r != null && r.wall != null, "the wall record is gone");
            check(!WallPlace.KEPT.equals(r.wall.reason), "no plan on real ground: the simulated plan was kept");
            if (CapitalWallWorks.plannedCount() <= plannedBefore || !r.wall.real)
            {
                waiting("no wall plan on real ground");
                return;
            }
            final WallPlan p = r.wall;
            note("plan after " + waited + " ticks: " + p.status + ", " + p.loop.size() + " loop cells, grid " + p.size + ", gates " + p.gates.size()
                + " toward " + p.gateTarget + ", towers " + p.towers.size() + ", " + WallPlace.toPlace(p).size() + " pieces to paste");
            check(p.ok(), "the plan is blocked: " + p.reason);
            check(p.loop.size() >= 8 && p.region > 0, "an empty plan");
            check(WallBuild.level(p) == 1, "the palisade was not carried over: level " + WallBuild.level(p));
            check("capital".equals(p.gateTarget), "the gate was aimed at " + p.gateTarget + ", not the faction capital");
            check(!p.gates.isEmpty(), "no gate");
            final WallPlan.Cell g = p.loop.get(p.gates.get(0));
            check(g.facing == 1, "the gate faces " + g.facing + ", not east towards the faction capital");
            // Every hut inside, and the town's centre.
            for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
            {
                for (final BlockPos q : points(b))
                {
                    check(p.inside(q.getX(), q.getZ()), b.getBuildingDisplayName() + " corner " + q.toShortString() + " is not inside the wall");
                }
            }
            check(colony.getServerBuildingManager().getBuildings().size() == huts.size(), "the colony has "
                + colony.getServerBuildingManager().getBuildings().size() + " buildings, not " + huts.size());
            check(p.inside(town.x, town.z), "the town's centre is not inside the wall");
            // The loop is closed: each loop cell has two loop cells next to it.
            for (final WallPlan.Cell a : p.loop)
            {
                int next = 0;
                for (final WallPlan.Cell b : p.loop)
                {
                    if (Math.abs(a.x - b.x) + Math.abs(a.z - b.z) == 1)
                    {
                        next++;
                    }
                }
                check(next >= 2, "the loop is open at cell " + a.x + "," + a.z);
            }
            check(!WallPlace.toPlace(p).isEmpty(), "nothing to paste");
            plan = p;
            note("planned on real ground around every hut, palisade carried, gate facing east");
            next(Stage.PASTE);
        }

        private void paste(final NationsService svc)
        {
            final CapitalWallRecord r = svc.state().overhaul.walls.get(TOWN);
            check(r != null && r.wall == plan, "the plan changed while pasting");
            if (CapitalWallWorks.pastedCount() - pastedBefore < PASTES)
            {
                waiting((CapitalWallWorks.pastedCount() - pastedBefore) + " of " + PASTES + " pieces pasted");
                return;
            }
            int checked = 0;
            for (int i = 0; i < plan.loop.size(); i++)
            {
                if (plan.loop.get(i).placed >= 1)
                {
                    checkPiece(i);
                    checked++;
                }
            }
            check(checked >= PASTES, "only " + checked + " pieces are marked placed");
            note(checked + " pieces pasted and standing, " + WallPlace.toPlace(plan).size() + " still to paste");
            // No new piece is started (only a settlement that does not exist is checked); the one being pasted finishes.
            CapitalWallWorks.testOnly = "cnw_none";
            next(Stage.STOP);
        }

        private void stop(final NationsService svc)
        {
            if (CapitalWallWorks.busy())
            {
                waiting("the last paste did not finish");
                return;
            }
            svc.state().overhaul.walls.remove(TOWN);
            note("stopped between pastes");
            stage = Stage.DONE;
        }

        // -------------------------------------------------------------------------------------------- helpers

        /** An AI monarchy with an abstract faction capital of 40 people at (CAPITAL_X, Z) (as {@code AllegianceGameTests}). */
        private Nation ai(final WorldState state, final Content content)
        {
            final Nation n = new Nation();
            n.id = AI;
            n.name = AI;
            n.culture = "northfolk";
            n.government = "monarchy";
            n.leaderName = "Ruler of " + AI;
            final CultureDef c = content.cultures.get(n.culture);
            Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 7L, state.day, true);
            n.personalities = new ArrayList<>();
            n.gov.traits.clear();
            n.gov.leaderTraits.clear();
            final Settlement s = new Settlement();
            s.id = AI + "_s";
            s.nation = AI;
            s.name = AI + " Hall";
            s.dimension = level.dimension().location().toString();
            s.x = CAPITAL_X;
            s.z = Z;
            s.population = 40;
            s.state = SettlementState.ABSTRACT;
            for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack"))
            {
                s.buildings.add(new BuildingRecord(b, 1));
            }
            n.settlements.add(s.id);
            n.capital = s.id;
            state.nations.put(AI, n);
            state.settlements.put(s.id, s);
            return n;
        }

        /** Places a hut at (x, z) and registers it the way MineColonies does for a placed hut ({@code setPlacedBy}). */
        private BlockPos place(final int x, final int z, final Block hut)
        {
            final BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), z);
            final BlockState st = hut.defaultBlockState();
            level.setBlock(pos, st, 3);
            hut.setPlacedBy(level, pos, st, null, new ItemStack(hut));
            check(colony.getServerBuildingManager().getBuilding(pos) != null, "the hut at " + pos.toShortString() + " did not register");
            return pos;
        }

        /** A building's corners, or its position 7 blocks each way when they are unknown (05's D-O42). */
        private static List<BlockPos> points(final IBuilding b)
        {
            final BlockPos p = b.getPosition();
            final Tuple<BlockPos, BlockPos> c = b.getCorners();
            if (c == null || c.getA() == null || c.getB() == null || (c.getA().getX() == c.getB().getX() && c.getA().getZ() == c.getB().getZ()))
            {
                final int h = 7;
                return List.of(p.offset(-h, 0, -h), p.offset(h, 0, -h), p.offset(-h, 0, h), p.offset(h, 0, h));
            }
            return List.of(p, c.getA(), c.getB(), new BlockPos(c.getA().getX(), 0, c.getB().getZ()), new BlockPos(c.getB().getX(), 0, c.getA().getZ()));
        }

        /**
         * As {@code OutpostWallBuildGameTests}: a straight-like piece stands along its facing (the two ends of its wall row are
         * solid on the first row above the ground, the cell's north-west corner column is empty); other pieces have a solid
         * block at the anchor.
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

        private void cleanUp(final NationsService svc)
        {
            CapitalWallWorks.testOnly = null;
            final WorldState state = svc.state();
            final CapitalWallRecord r = state.overhaul.walls.remove(TOWN);
            final WallPlan p = plan != null ? plan : r == null ? null : r.wall;
            if (p != null && p.real)
            {
                // Every loop cell back to superflat ground (pasted or not; a paste may still be queued after a failure).
                for (final WallPlan.Cell c : p.loop)
                {
                    final int nwx = p.blockX(c);
                    final int nwz = p.blockZ(c);
                    for (int x = nwx; x < nwx + WallPlace.CELL; x++)
                    {
                        for (int z = nwz; z < nwz + WallPlace.CELL; z++)
                        {
                            for (int y = c.h - 4; y <= c.h + 12; y++)
                            {
                                level.setBlock(new BlockPos(x, y, z), y > c.h ? Blocks.AIR.defaultBlockState()
                                    : y == c.h ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2);
                            }
                        }
                    }
                }
            }
            if (colony != null)
            {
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
                    ColonyNations.LOGGER.warn("[colonynations-test] capital wall: could not delete colony {}: {}", colony.getID(), e.toString());
                }
            }
            for (final BlockPos h : huts)
            {
                level.setBlock(h, Blocks.AIR.defaultBlockState(), 3);
            }
            for (final ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z)).inflate(90)))
            {
                e.discard();
            }
            final Nation n = state.nation(AI);
            if (n != null)
            {
                for (final String sid : List.copyOf(n.settlements))
                {
                    forget(state, sid);
                }
            }
            for (final String sid : List.of(TOWN, AI + "_s"))
            {
                forget(state, sid);
            }
            state.nations.remove(AI);
            state.relations.values().removeIf(x -> AI.equals(x.a) || AI.equals(x.b));
            state.treaties.removeIf(t -> AI.equals(t.a) || AI.equals(t.b));
            state.ledgers.remove(AI);
            state.capitals.remove(AI);
            state.religion.states.remove(AI);
            for (final Nation other : state.nations.values())
            {
                other.knownBy.remove(AI);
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

        private static void forget(final WorldState state, final String sid)
        {
            state.settlements.remove(sid);
            state.overhaul.walls.remove(sid);
            state.overhaul.orders.remove(sid);
            state.overhaul.borders.remove(sid);
            state.overhaul.governors.remove(sid);
            state.religion.towns.remove(sid);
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

    /** Design 3.5: an AI capital's wall planned again on real ground, its simulated pieces pasted. */
    @GameTest(template = "empty", timeoutTicks = 3000, batch = "colonynations_capitalwall")
    public static void anAiCapitalsWallIsPlannedOnRealGroundAndPasted(final GameTestHelper helper)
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
