package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.MineColoniesHooks;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.OutpostColonies;
import com.aexm.colonynations.core.OutpostService;
import com.aexm.colonynations.core.OutpostWindow;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.core.colony.workorders.WorkOrderBuilding;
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
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Outposts Phase 1b part 2 in-game test, the player's charter (docs/outposts/design.md 3.5 and 5.5): a player faction (a
 * {@link QuietPlayer} Sovereign and their real colony with 8 people) founds an outpost 20 chunks away through
 * {@link OutpostService#foundForPlayer}, the call behind the Government bookmark's "Found outpost here" button.
 * <ol>
 *   <li>Without a Town Hall hut item the charter is refused by name ({@code HUB_ITEM}) and nothing is taken.</li>
 *   <li>With it: the outpost's colony exists, its Town Hall stands at level 0 where the build tool would have put it, with
 *       a blueprint path (path (a) of design 3.5 step 3); the emerald items and the hut item are gone; 3 settlers moved
 *       (the parent keeps 5) with their inventory; "move in" is off; the founder is a member.</li>
 *   <li>Level cap (design 5.5, R-O11): an upgrade work order of the hub to level 3 stays, one to level 4 is removed.</li>
 * </ol>
 * Everything added is removed again and the id counter restored. Lines starting with {@code [colonynations-test]
 * outpost charter} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OutpostCharterGameTests
{
    private static final int X = 264_000;
    private static final int Z = -40_000;
    /** The site: 20 chunks east of the parent (design 3.4's straight-line case: 40 + 1.0 x 20 = 60 emeralds). */
    private static final int SITE_X = X + 20 * 16;
    private static final int EMERALDS = 90;
    private static final int PARENT_PEOPLE = 8;

    private OutpostCharterGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        FOUND,
        LEVELS,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        Stage stage = Stage.SETUP;
        String failure;
        int wait;
        long nextId = -1;
        ServerPlayer founder;
        IColony parentColony;
        IColony outpostColony;
        Settlement parent;
        Settlement outpost;
        String nation;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] outpost charter: {}", line);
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
                    case LEVELS -> levels(svc);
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
                ColonyNations.LOGGER.error("[colonynations-test] outpost charter threw", e);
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
            forceLoad(SITE_X, Z, 2);
            founder = QuietPlayer.create(level, "CNCharterer");
            final BlockPos home = new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z);
            parentColony = IColonyManager.getInstance().createColony(level, home, founder, "Charter Home", "Caledonia");
            check(parentColony != null, "the parent colony was not created");
            // createColony posts no "colony created" event (only MineColonies' own UI does), so record it as the hook would.
            MineColoniesHooks.registerPlayerColony(svc, parentColony);
            parent = PlayerNations.find(state, level.dimension().location().toString(), parentColony.getID());
            check(parent != null && parent.playerOwned, "the parent colony was not recorded as a player colony");
            nation = parent.nation;
            final Nation n = state.nation(nation);
            check(n != null && Outposts.mayCharter(n, founder.getUUID().toString()), "the founder is not the faction's Sovereign");
            for (int i = 0; i < PARENT_PEOPLE; i++)
            {
                final ICitizenData c = parentColony.getCitizenManager().spawnOrCreateCivilian((ICitizenData) null, level,
                    new ArrayList<>(List.of(home.above())), true);
                check(c != null, "parent citizen " + i + " was not created");
            }
            check(parentColony.getCitizenManager().getCurrentCitizenCount() == PARENT_PEOPLE, "the parent has "
                + parentColony.getCitizenManager().getCurrentCitizenCount() + " people");
            // The newest citizen leaves first (no one has a job): give it something to carry.
            ICitizenData newest = null;
            for (final ICitizenData c : parentColony.getCitizenManager().getCitizens())
            {
                if (newest == null || c.getId() > newest.getId())
                {
                    newest = c;
                }
            }
            newest.getInventory().insertItem(0, new ItemStack(Items.BREAD, 5), false);

            final int y = TerrainProbe.baseHeight(level, SITE_X, Z);
            founder.moveTo(SITE_X + 0.5, y, Z + 0.5, 0.0f, 0.0f); // facing south: the hub goes 2 blocks ahead
            founder.getInventory().add(new ItemStack(Items.EMERALD, EMERALDS));
            check(founder.getInventory().countItem(Items.EMERALD) == EMERALDS, "the founder does not hold the emeralds");

            final OutpostService.Charter refused = OutpostService.foundForPlayer(svc, founder, n, true);
            check(refused.outpost() == null, "founded without a Town Hall hut");
            check(refused.check().failures().equals(List.of(Outposts.Failure.HUB_ITEM)), "expected only hub_item, got " + refused.check().failures());
            check(founder.getInventory().countItem(Items.EMERALD) == EMERALDS, "emeralds were taken from a refused charter");
            check(Outposts.outposts(state, n).isEmpty(), "a refused charter left an outpost");
            note("refused without a Town Hall hut: " + refused.check().failures() + ", cost " + refused.check().cost());
            founder.getInventory().add(new ItemStack(ModBlocks.blockHutTownHall.asItem()));
            stage = Stage.FOUND;
            wait = 2;
        }

        private void found(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Nation n = state.nation(nation);
            final OutpostService.Charter r = OutpostService.foundForPlayer(svc, founder, n, true);
            check(r.outpost() != null, "not founded: failures " + r.check().failures() + ", problem " + r.problem());
            outpost = r.outpost();
            outpostColony = RealColonies.colony(outpost);
            check(outpostColony != null, "the outpost's colony does not exist");
            check(outpostColony.getID() != parentColony.getID(), "the outpost joined the parent colony");
            check(Outposts.isOutpost(outpost) && outpost.state == SettlementState.REAL && outpost.playerOwned, "the outpost record is wrong");
            check(founder.getUUID().toString().equals(outpost.ownerUuid), "the founder does not own the outpost");
            final OutpostRecord rec = state.outposts.get(outpost.id);
            check(rec != null && parent.id.equals(rec.parent) && "player".equals(rec.purpose), "the outpost record has no parent or purpose");
            check(OutpostColonies.outpostOf(state, outpostColony) == outpost, "the colony is not known as the outpost");

            // The hub: MineColonies' Town Hall, level 0, with a blueprint path (or the builder could not build it).
            check(level.getBlockState(r.hub()).is(ModBlocks.blockHutTownHall), "no Town Hall hut block at " + r.hub().toShortString());
            check(outpostColony.getServerBuildingManager().hasTownHall(), "the Town Hall did not register with the outpost");
            final IBuilding hall = outpostColony.getServerBuildingManager().getTownHall();
            check(hall.getBuildingLevel() == 0, "the Town Hall is level " + hall.getBuildingLevel());
            check(hall.getBlueprintPath() != null && !hall.getBlueprintPath().isEmpty(), "the Town Hall has no blueprint path");

            // The cost: emerald items (rounded up) and the hut item.
            final int paid = Outposts.emeraldItems(r.check().cost());
            check(rec.paid == paid, "recorded " + rec.paid + " paid, expected " + paid);
            check(founder.getInventory().countItem(Items.EMERALD) == EMERALDS - paid, "emeralds left " + founder.getInventory().countItem(Items.EMERALD)
                + ", expected " + (EMERALDS - paid));
            check(founder.getInventory().countItem(ModBlocks.blockHutTownHall.asItem()) == 0, "the Town Hall hut item was not taken");

            // The settlers.
            check(outpostColony.getCitizenManager().getCurrentCitizenCount() == 3, "the outpost has " + outpostColony.getCitizenManager().getCurrentCitizenCount()
                + " people, expected 3");
            check(parentColony.getCitizenManager().getCurrentCitizenCount() == PARENT_PEOPLE - 3, "the parent kept "
                + parentColony.getCitizenManager().getCurrentCitizenCount() + " people, expected " + (PARENT_PEOPLE - 3));
            check(r.settlers().size() == 3 && outpost.population == 3, "settlers " + r.settlers());
            int bread = 0;
            for (final ICitizenData c : outpostColony.getCitizenManager().getCitizens())
            {
                check(r.settlers().contains(c.getName()), c.getName() + " is not one of the settlers");
                for (int i = 0; i < c.getInventory().getSlots(); i++)
                {
                    final ItemStack st = c.getInventory().getStackInSlot(i);
                    if (st.is(Items.BREAD))
                    {
                        bread += st.getCount();
                    }
                }
            }
            check(bread == 5, "the settlers carry " + bread + " bread, expected 5");
            check(OutpostColonies.moveInIsOff(outpostColony), "\"move in\" is on in the outpost");
            check(outpostColony.getPermissions().isColonyMember(founder), "the founder is not a member of the outpost");
            note("founded " + outpost.name + " at " + r.hub().toShortString() + " for " + paid + " emeralds, settlers " + r.settlers());

            // Phase 3c part 2 (design 13): the Outpost bookmark is sent for the founder's own outpost only, and the page builds.
            final String key = outpost.dimension + "|" + outpostColony.getID();
            check(Outposts.colonyKeys(state, founder.getUUID().toString()).contains(key), "the founder's bookmark list lacks " + key + ": "
                + Outposts.colonyKeys(state, founder.getUUID().toString()));
            check(Outposts.colonyKeys(state, java.util.UUID.randomUUID().toString()).isEmpty(), "a stranger was sent outpost bookmarks");
            final NationsViewPayload page = OutpostWindow.view(svc, founder, outpostColony, n, outpost, "out");
            check(page.left().size() >= 3 && !page.right().isEmpty(), "the Outpost page has " + page.left().size() + " left and "
                + page.right().size() + " right rows");
            final NationsViewPayload notHere = OutpostWindow.view(svc, founder, parentColony, n, parent, "out");
            check(notHere.left().size() == 1 && notHere.right().isEmpty(), "the parent colony showed an Outpost page");
            note("Outpost page: " + page.left().size() + " left rows, " + page.right().size() + " right rows; bookmark " + key);
            stage = Stage.LEVELS;
            wait = 2;
        }

        private void levels(final NationsService svc)
        {
            final IBuilding hall = outpostColony.getServerBuildingManager().getTownHall();
            final int before = OutpostColonies.ordersRemovedCount();
            hall.setBuildingLevel(2);
            final WorkOrderBuilding toThree = WorkOrderBuilding.create(WorkOrderType.UPGRADE, hall);
            outpostColony.getWorkManager().addWorkOrder(toThree, false);
            check(toThree.getTargetLevel() == 3, "the upgrade targets level " + toThree.getTargetLevel());
            check(OutpostColonies.levels(svc, outpost, outpostColony) == 0, "an upgrade to level 3 was removed");
            check(outpostColony.getWorkManager().getWorkOrders().containsKey(toThree.getID()), "the upgrade to level 3 is gone");
            outpostColony.getWorkManager().removeWorkOrder(toThree);

            hall.setBuildingLevel(3);
            final WorkOrderBuilding toFour = WorkOrderBuilding.create(WorkOrderType.UPGRADE, hall);
            outpostColony.getWorkManager().addWorkOrder(toFour, false);
            check(toFour.getTargetLevel() == 4, "the upgrade targets level " + toFour.getTargetLevel());
            check(OutpostColonies.levels(svc, outpost, outpostColony) == 1, "the upgrade to level 4 was not removed");
            check(!outpostColony.getWorkManager().getWorkOrders().containsKey(toFour.getID()), "the upgrade to level 4 is still there");
            check(OutpostColonies.ordersRemovedCount() == before + 1, "removed " + (OutpostColonies.ordersRemovedCount() - before));
            note("hub upgrade to 3 kept, to 4 removed");
            stage = Stage.DONE;
        }

        // -------------------------------------------------------------------------------------------- helpers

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
                ColonyNations.LOGGER.warn("[colonynations-test] outpost charter: could not delete colony {}: {}", colony.getID(), e.toString());
            }
        }

        private void cleanUp(final NationsService svc)
        {
            final WorldState state = svc.state();
            deleteColony(outpostColony == null && outpost != null ? RealColonies.colony(outpost) : outpostColony);
            deleteColony(parentColony);
            for (final int x : new int[] {X, SITE_X})
            {
                for (final ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(new BlockPos(x, TerrainProbe.baseHeight(level, x, Z), Z)).inflate(40)))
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

    /** Design 3.5: a player founds an outpost with the charter; design 5.5: the hub stops at level 3. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "colonynations_outpost")
    public static void aPlayerFoundsAnOutpost(final GameTestHelper helper)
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
