package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.MineColoniesHooks;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.OutpostService;
import com.aexm.colonynations.core.OutpostWalls;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.outpost.wall.Piece;
import com.aexm.colonynations.outpost.wall.WallPlan;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Tuple;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Outposts Phase 2a in-game test, the wall plan (docs/outposts/design.md 7.1 to 7.4), on the real server with real
 * heightmaps. A player faction founds an outpost through the charter (as {@link OutpostCharterGameTests} does), then:
 * <ol>
 *   <li>"The wall closes around all buildings on rough terrain": the footprint is made rough (stepped hills to the north,
 *       a mesa 6 blocks high to the east, a pond 3 blocks deep to the west, chests to the south, all placed from the
 *       buildings' bounding box); the plan is made on real
 *       terrain and every building's corners lie inside the wall, no loop cell holds deep water or a chest, and the loop
 *       is closed.</li>
 *   <li>"The gate aligns with the road": a {@code minecraft:dirt_path} road comes in from the west; after a re-plan the
 *       gate faces west, aimed at the road, on the row the road's line meets.</li>
 * </ol>
 * Everything added is removed again (blocks put back as superflat grass) and the id counter restored. Lines starting
 * with {@code [colonynations-test] outpost wall} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OutpostWallGameTests
{
    private static final int X = 272_000;
    private static final int Z = 40_000;
    private static final int SITE_X = X + 20 * 16;
    private static final int EMERALDS = 90;
    private static final int PARENT_PEOPLE = 8;
    /** Ticks to wait for a plan before failing (reading 11 x 11 chunks takes 121 ticks). */
    private static final int PLAN_WAIT = 600;
    /** Chests this many blocks south of the buildings. */
    private static final int[] CHESTS = {7, 10, 14};

    private OutpostWallGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        FOUND,
        TERRAIN,
        PLAN,
        ROAD,
        GATE,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        /** Blocks changed, to put back: x, y, z. */
        final List<int[]> changed = new ArrayList<>();
        Stage stage = Stage.SETUP;
        String failure;
        int wait;
        int waited;
        long nextId = -1;
        int plannedBefore;
        ServerPlayer founder;
        IColony parentColony;
        IColony outpostColony;
        Settlement parent;
        Settlement outpost;
        String nation;
        BlockPos centre;
        int ground;
        int roadZ;
        /** The buildings' bounding box (min x, min z, max x, max z) and the pond (same order). */
        int[] box;
        int[] pond;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] outpost wall: {}", line);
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
                    case TERRAIN -> terrain(svc);
                    case PLAN -> plan(svc);
                    case ROAD -> road(svc);
                    case GATE -> gate(svc);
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
                ColonyNations.LOGGER.error("[colonynations-test] outpost wall threw", e);
                failure = e instanceof IllegalStateException ? e.getMessage() : e.toString();
                note("FAILED " + failure);
                stage = Stage.FAILED;
            }
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                cleanUp(svc);
            }
        }

        // -------------------------------------------------------------------------------------------- stages

        private void setup(final NationsService svc)
        {
            check(Outposts.settings.enabled(), "outposts.enabled is off");
            final WorldState state = svc.state();
            nextId = state.nextId;
            forceLoad(X, Z, 2);
            forceLoad(SITE_X, Z, 2 + OutpostWalls.ROAD_RING_CHUNKS);
            founder = QuietPlayer.create(level, "CNWaller");
            final BlockPos home = new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z);
            parentColony = IColonyManager.getInstance().createColony(level, home, founder, "Wall Home", "Caledonia");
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
            stage = Stage.FOUND;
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
            centre = outpostColony.getCenter();
            ground = TerrainProbe.groundTop(level, centre.getX() + 30, centre.getZ() + 30);
            note("founded " + outpost.name + " (" + outpost.id + "), centre " + centre.toShortString() + ", ground y " + ground);
            stage = Stage.TERRAIN;
            wait = 2;
        }

        /**
         * Rough terrain inside the footprint, placed from the buildings' bounding box (the Town Hall blueprint's size is not
         * known in advance): hills to the north, a mesa to the east, a pond to the west where the first loop would stand,
         * and chests to the south.
         */
        private void terrain(final NationsService svc)
        {
            box = new int[] {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            for (final IBuilding b : outpostColony.getServerBuildingManager().getBuildings().values())
            {
                final Tuple<BlockPos, BlockPos> c = b.getCorners();
                for (final BlockPos q : c == null ? List.of(b.getPosition()) : List.of(c.getA(), c.getB(), b.getPosition()))
                {
                    box[0] = Math.min(box[0], q.getX());
                    box[1] = Math.min(box[1], q.getZ());
                    box[2] = Math.max(box[2], q.getX());
                    box[3] = Math.max(box[3], q.getZ());
                }
            }
            final int edgeW = (centre.getX() >> 4) * 16 - 32;
            final int edgeN = (centre.getZ() >> 4) * 16 - 32;
            final int edgeE = edgeW + 79;
            final int edgeS = edgeN + 79;
            note("buildings span x " + box[0] + ".." + box[2] + ", z " + box[1] + ".." + box[3] + "; footprint x " + edgeW + ".." + edgeE + ", z "
                + edgeN + ".." + edgeS);
            final int cz = (box[1] + box[3]) / 2;
            // North: stepped hills from 8 blocks beyond the buildings, +1 in the west half, +2 in the east half.
            for (int x = edgeW; x <= edgeE; x++)
            {
                for (int z = edgeN; z <= box[1] - 8; z++)
                {
                    raise(x, z, x < (box[0] + box[2]) / 2 ? 1 : 2);
                }
            }
            // East: a mesa 6 blocks high from 18 blocks beyond the buildings (a step no loop may climb).
            for (int x = box[2] + 18; x <= edgeE; x++)
            {
                for (int z = box[1] - 7; z <= edgeS; z++)
                {
                    raise(x, z, 6);
                }
            }
            // West: a pond 3 blocks deep (superflat: grass and two dirt over bedrock), 6 to 14 blocks from the buildings.
            pond = new int[] {box[0] - 14, cz - 4, box[0] - 6, cz + 4};
            for (int x = pond[0]; x <= pond[2]; x++)
            {
                for (int z = pond[1]; z <= pond[3]; z++)
                {
                    for (int y = ground; y > ground - 3; y--)
                    {
                        set(x, y, z, Blocks.WATER.defaultBlockState());
                    }
                }
            }
            // South: chests 7, 10 and 14 blocks beyond the buildings.
            for (final int d : CHESTS)
            {
                set((box[0] + box[2]) / 2, ground + 1, box[3] + d, Blocks.CHEST.defaultBlockState());
            }
            plannedBefore = OutpostWalls.plannedCount();
            check(OutpostWalls.request(svc, outpost.id), "the re-plan was refused");
            waited = 0;
            stage = Stage.PLAN;
        }

        private void plan(final NationsService svc)
        {
            final OutpostRecord rec = svc.state().outposts.get(outpost.id);
            if (OutpostWalls.plannedCount() <= plannedBefore || rec.wall == null || OutpostWalls.busy(outpost.id))
            {
                check(++waited < PLAN_WAIT, "no wall plan after " + waited + " ticks");
                return;
            }
            final WallPlan p = rec.wall;
            note("plan after " + waited + " ticks: " + p.status + (p.reason == null ? "" : " " + p.reason) + ", " + p.loop.size() + " loop cells, "
                + OutpostWalls.summary(p) + ", cost " + p.cost + ", " + p.changes + " changes, gates " + p.gates.size() + " toward " + p.gateTarget
                + ", towers " + p.towers.size() + ", inside " + p.region + " cells");
            check(p.real, "planned on estimates, not real terrain");
            check(p.ok(), "the plan is blocked: " + p.reason);
            check(p.region > 0 && p.loop.size() >= 8, "an empty plan");
            check(!p.gates.isEmpty(), "no gate");
            // Every building inside.
            for (final IBuilding b : outpostColony.getServerBuildingManager().getBuildings().values())
            {
                final Tuple<BlockPos, BlockPos> c = b.getCorners();
                final List<BlockPos> points = new ArrayList<>(List.of(b.getPosition()));
                if (c != null && c.getA() != null && c.getB() != null)
                {
                    points.add(c.getA());
                    points.add(c.getB());
                    points.add(new BlockPos(c.getA().getX(), 0, c.getB().getZ()));
                    points.add(new BlockPos(c.getB().getX(), 0, c.getA().getZ()));
                }
                for (final BlockPos q : points)
                {
                    check(p.inside(q.getX(), q.getZ()), b.getBuildingDisplayName() + " corner " + q.toShortString() + " is not inside the wall");
                }
            }
            // No loop cell on deep water or a chest.
            for (int x = pond[0]; x <= pond[2]; x++)
            {
                for (int z = pond[1]; z <= pond[3]; z++)
                {
                    check(p.cellAt(x, z) == null, "the loop stands in the pond at " + x + " " + z);
                }
            }
            for (final int d : CHESTS)
            {
                check(p.cellAt((box[0] + box[2]) / 2, box[3] + d) == null, "the loop stands on the chest " + d + " blocks south");
            }
            // No step of 4 or more between pieces, and the loop is closed (each loop cell has 2 loop cells next to it).
            for (final WallPlan.Cell a : p.loop)
            {
                int next = 0;
                for (final WallPlan.Cell b : p.loop)
                {
                    if (Math.abs(a.x - b.x) + Math.abs(a.z - b.z) == 1)
                    {
                        next++;
                        check(a.piece == Piece.NONE || b.piece == Piece.NONE || Math.abs(a.h - b.h) < 4, "a step of " + Math.abs(a.h - b.h) + " blocks");
                    }
                }
                check(next >= 2, "the loop is open at cell " + a.x + "," + a.z);
            }
            note("the wall closes around all buildings on rough terrain");
            stage = Stage.ROAD;
        }

        /** A dirt path from the west, 20 to 44 blocks beyond the footprint's west edge, on the centre's row. */
        private void road(final NationsService svc)
        {
            final WallPlan p = svc.state().outposts.get(outpost.id).wall;
            roadZ = (box[1] + box[3]) / 2;
            for (int x = p.originX - 44; x <= p.originX - 20; x++)
            {
                set(x, ground, roadZ, Blocks.DIRT_PATH.defaultBlockState());
            }
            plannedBefore = OutpostWalls.plannedCount();
            check(OutpostWalls.request(svc, outpost.id), "the re-plan was refused");
            waited = 0;
            stage = Stage.GATE;
        }

        private void gate(final NationsService svc)
        {
            final OutpostRecord rec = svc.state().outposts.get(outpost.id);
            if (OutpostWalls.plannedCount() <= plannedBefore || OutpostWalls.busy(outpost.id))
            {
                check(++waited < PLAN_WAIT, "no new wall plan after " + waited + " ticks");
                return;
            }
            final WallPlan p = rec.wall;
            check("road".equals(p.gateTarget), "the gate was aimed at " + p.gateTarget + ", not the road");
            final WallPlan.Cell g = p.loop.get(p.gates.get(0));
            final int gz = p.blockZ(g);
            note("gate at cell " + g.x + "," + g.z + " (blocks z " + gz + " to " + (gz + p.cell - 1) + "), facing " + g.facing + "; road z " + roadZ);
            check(g.facing == 3, "the gate faces " + g.facing + ", not west");
            check(Math.abs(gz + p.cell / 2 - roadZ) <= 2 * p.cell, "the gate's row (z " + gz + ") is far from the road (z " + roadZ + ")");
            note("the gate aligns with the road");
            stage = Stage.DONE;
        }

        // -------------------------------------------------------------------------------------------- helpers

        private void raise(final int x, final int z, final int by)
        {
            for (int y = ground + 1; y <= ground + by; y++)
            {
                set(x, y, z, Blocks.STONE.defaultBlockState());
            }
        }

        private void set(final int x, final int y, final int z, final net.minecraft.world.level.block.state.BlockState state)
        {
            final BlockPos pos = new BlockPos(x, y, z);
            if (!level.getBlockState(pos).isAir() && y > ground)
            {
                return; // never overwrite a building
            }
            changed.add(new int[] {x, y, z});
            level.setBlock(pos, state, 2);
        }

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
                ColonyNations.LOGGER.warn("[colonynations-test] outpost wall: could not delete colony {}: {}", colony.getID(), e.toString());
            }
        }

        private void cleanUp(final NationsService svc)
        {
            final WorldState state = svc.state();
            for (int i = changed.size() - 1; i >= 0; i--)
            {
                final int[] c = changed.get(i);
                level.setBlock(new BlockPos(c[0], c[1], c[2]), c[1] > ground ? Blocks.AIR.defaultBlockState()
                    : c[1] == ground ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2);
            }
            changed.clear();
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

    /** Design 7.1 to 7.4: the wall plan on real, rough terrain, then its gate toward a road. */
    @GameTest(template = "empty", timeoutTicks = 1600, batch = "colonynations_outpostwall")
    public static void theWallClosesAroundAllBuildingsAndTheGateAlignsWithTheRoad(final GameTestHelper helper)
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
