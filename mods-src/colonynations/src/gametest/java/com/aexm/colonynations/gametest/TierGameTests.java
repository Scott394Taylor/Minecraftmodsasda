package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.FakeOwners;
import com.aexm.colonynations.core.MineColoniesHooks;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.OutpostColonies;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.server.TierCapService;
import com.aexm.colonynations.overhaul.tier.SiteTiers;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.colony.permissions.IPermissions;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Spec 10 Phase 3 exit criterion "the building cap is enforced per tier" (docs/overhaul/roadmap.md row 3; design 3.1 and
 * 3.3) on a real server, with the caps of the shipped {@code settlement_tiers/} data. A player's faction (a
 * {@link QuietPlayer} Sovereign) holds two real colonies: its capital, and a second colony owned by the faction's
 * FakePlayer with the Sovereign as Officer, as a captured or chartered town is. Huts are placed the way MineColonies
 * registers a placed hut ({@code Block#setPlacedBy}). The tiers come from {@link SiteTiers#testTiers} (the GameTest world
 * generates no regions here; the tier rule itself is unit-tested in {@code SiteTiersTest}).
 * <ol>
 *   <li>The faction capital takes 16 huts and keeps them all; nothing is switched off there.</li>
 *   <li>The minor settlement takes 14, then a 15th: at 15 of 15 every rank loses {@code PLACE_HUTS} and the ranks are
 *       remembered.</li>
 *   <li>A 16th hut that still gets in is taken down one tick later and its item dropped; still 15.</li>
 *   <li>One hut removed: 14 of 15, exactly the remembered ranks get {@code PLACE_HUTS} back.</li>
 *   <li>As a province capital (no cap) it takes two more huts and keeps 16.</li>
 * </ol>
 * Everything added is removed again and the id counter restored. Lines starting {@code [colonynations-test] tier} in the
 * log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TierGameTests
{
    private static final int X = 830_000;
    private static final int Z = -60_000;
    private static final int MINOR_X = X + 600;
    /** Ticks between stages: the safety net acts one tick after a hut enters. */
    private static final int WAIT = 4;
    private static final Block[] HUTS = {ModBlocks.blockHutGuardTower, ModBlocks.blockHutLumberjack, ModBlocks.blockHutMiner,
        ModBlocks.blockHutBuilder};

    private TierGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        BELOW,
        FULL,
        OVER,
        REMOVED,
        LIFTED,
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
        int undoneBefore;
        int minorCap;
        String nation;
        Settlement capital;
        Settlement minor;
        IColony capitalColony;
        IColony minorColony;
        ServerPlayer sovereign;
        final List<BlockPos> minorHuts = new ArrayList<>();
        int slot;
        BlockPos extra;
        Block extraBlock;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] tier: {}", line);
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
                    case BELOW -> below(svc);
                    case FULL -> full(svc);
                    case OVER -> over(svc);
                    case REMOVED -> removed(svc);
                    case LIFTED -> lifted(svc);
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
                ColonyNations.LOGGER.error("[colonynations-test] tier threw", e);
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
            check(OverhaulConfig.tierSettings().enabled(), "site tiers are off (overhaul.regions or overhaul.tiers.enabled)");
            check(OverhaulConfig.tierSettings().playerCaps(), "overhaul.tiers.playerSettlementCaps is off");
            check(OverhaulConfig.tierUndo(), "overhaul.tiers.undoExtraHuts is off");
            final WorldState state = svc.state();
            nextId = state.nextId;
            undoneBefore = TierCapService.undoneCount();
            minorCap = svc.content().settlementTiers.get("minor").hutCap;
            check(minorCap == 15, "the minor tier's cap is " + minorCap + ", not spec 10's 15");
            forceLoad(X, Z, 3);
            forceLoad(MINOR_X, Z, 3);
            sovereign = QuietPlayer.create(level, "CNTierSovereign");
            final BlockPos home = new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z);
            capitalColony = IColonyManager.getInstance().createColony(level, home, sovereign, "Tier Capital", "Caledonia");
            check(capitalColony != null, "the capital colony was not created");
            // createColony posts no "colony created" event (only MineColonies' own UI does), so record it as the hook would.
            MineColoniesHooks.registerPlayerColony(svc, capitalColony);
            capital = PlayerNations.find(state, level.dimension().location().toString(), capitalColony.getID());
            check(capital != null && capital.playerOwned && capital.nation != null, "the capital colony was not recorded as a player's faction");
            nation = capital.nation;
            final Nation n = state.nation(nation);
            check(n != null && !n.isAi() && capital.id.equals(n.capital), "the first colony is not the faction's capital");

            // The second colony belongs to the faction, owned by its FakePlayer, with the Sovereign as Officer.
            final BlockPos there = new BlockPos(MINOR_X, TerrainProbe.baseHeight(level, MINOR_X, Z), Z);
            minorColony = IColonyManager.getInstance().createColony(level, there, FakeOwners.get(level, n), "Tier Minor", "Caledonia");
            check(minorColony != null, "the second colony was not created");
            minor = new Settlement();
            minor.id = "cnt_tier_minor";
            minor.nation = nation;
            minor.name = "Tier Minor";
            minor.tier = SettlementTier.VILLAGE;
            minor.dimension = level.dimension().location().toString();
            minor.x = minorColony.getCenter().getX();
            minor.y = minorColony.getCenter().getY();
            minor.z = minorColony.getCenter().getZ();
            minor.state = SettlementState.REAL;
            minor.playerOwned = true;
            minor.ownerUuid = sovereign.getUUID().toString();
            minor.colonyId = minorColony.getID();
            minor.buildings.add(new BuildingRecord("townhall", 1));
            state.settlements.put(minor.id, minor);
            n.settlements.add(minor.id);
            final IPermissions p = minorColony.getPermissions();
            p.addPlayer(sovereign.getGameProfile(), p.getRankOfficer());
            check(p.hasPermission(sovereign, Action.PLACE_HUTS), "an Officer may not place huts in a new colony (MineColonies' default)");

            SiteTiers.testTiers = Map.of(capital.id, SiteTiers.Tier.FACTION_CAPITAL, minor.id, SiteTiers.Tier.MINOR);
            check(TierCapService.cap(svc, capital) == -1, "the faction capital has a cap of " + TierCapService.cap(svc, capital));
            check(TierCapService.cap(svc, minor) == minorCap, "the minor settlement's cap is " + TierCapService.cap(svc, minor));

            for (int i = 0; i < 16; i++)
            {
                place(capitalColony, X, i);
            }
            for (int i = 0; i < 14; i++)
            {
                minorHuts.add(place(minorColony, MINOR_X, i));
            }
            slot = 14;
            note("placed 16 huts in the capital and 14 in the minor settlement");
            stage = Stage.BELOW;
            wait = WAIT;
        }

        private void below(final NationsService svc)
        {
            check(OutpostColonies.countedHuts(capitalColony) == 16, "the capital counts " + OutpostColonies.countedHuts(capitalColony) + " huts, not 16");
            check(capitalColony.getPermissions().hasPermission(sovereign, Action.PLACE_HUTS), "the Sovereign lost place huts in the capital");
            check(!svc.state().overhaul.placeHutsOff.containsKey(capital.id), "ranks remembered for the capital");
            check(TierCapService.undoneCount() == undoneBefore, "a hut was taken down in the capital");
            check(OutpostColonies.countedHuts(minorColony) == 14, "the minor settlement counts " + OutpostColonies.countedHuts(minorColony));
            check(minorColony.getPermissions().hasPermission(sovereign, Action.PLACE_HUTS), "the Officer lost place huts at 14 of 15");
            note("capital 16 huts kept; minor 14 of 15, officer may place huts");
            minorHuts.add(place(minorColony, MINOR_X, slot++));
            stage = Stage.FULL;
            wait = WAIT;
        }

        private void full(final NationsService svc)
        {
            final IPermissions p = minorColony.getPermissions();
            check(OutpostColonies.countedHuts(minorColony) == 15, "15 of 15 expected, counted " + OutpostColonies.countedHuts(minorColony));
            check(TierCapService.undoneCount() == undoneBefore, "the fifteenth hut was taken down");
            check(!p.hasPermission(sovereign, Action.PLACE_HUTS), "the Officer may still place huts at 15 of 15");
            check(!p.hasPermission(p.getRankOfficer(), Action.PLACE_HUTS), "the Officer rank still has place huts");
            final List<Integer> remembered = svc.state().overhaul.placeHutsOff.get(minor.id);
            check(remembered != null && remembered.contains(p.getRankOfficer().getId()), "the Officer rank is not remembered: " + remembered);
            note("15 of 15: place huts off for ranks " + remembered);
            // A hut that still gets in (the owner switching the permission back on, an op in creative mode).
            extraBlock = HUTS[slot % HUTS.length];
            extra = place(minorColony, MINOR_X, slot++);
            check(minorColony.getServerBuildingManager().getBuilding(extra) != null, "the 16th hut did not register with the colony");
            stage = Stage.OVER;
            wait = WAIT;
        }

        private void over(final NationsService svc)
        {
            check(minorColony.getServerBuildingManager().getBuilding(extra) == null, "the 16th hut was not taken down");
            check(!level.getBlockState(extra).is(extraBlock), "the 16th hut's block is still there");
            check(dropped(extra, extraBlock.asItem()), "the 16th hut's item was not given back");
            check(TierCapService.undoneCount() == undoneBefore + 1, "undone " + (TierCapService.undoneCount() - undoneBefore) + ", expected 1");
            check(OutpostColonies.countedHuts(minorColony) == 15, "15 of 15 expected after the undo");
            note("16th hut taken down, still 15 of 15");
            final BlockPos gone = minorHuts.remove(minorHuts.size() - 1);
            final IBuilding b = minorColony.getServerBuildingManager().getBuilding(gone);
            check(b != null, "the hut to remove is gone");
            b.destroy();
            level.removeBlock(gone, false);
            stage = Stage.REMOVED;
            wait = WAIT;
        }

        private void removed(final NationsService svc)
        {
            final IPermissions p = minorColony.getPermissions();
            check(OutpostColonies.countedHuts(minorColony) == 14, "14 of 15 expected after a removal");
            check(p.hasPermission(sovereign, Action.PLACE_HUTS), "the Officer did not get place huts back at 14 of 15");
            check(p.hasPermission(p.getRankOwner(), Action.PLACE_HUTS), "the Owner rank did not get place huts back");
            check(!svc.state().overhaul.placeHutsOff.containsKey(minor.id), "ranks still remembered: " + svc.state().overhaul.placeHutsOff.get(minor.id));
            note("a hut removed, 14 of 15, place huts back");
            // The same town as a province capital: no cap.
            SiteTiers.testTiers = Map.of(capital.id, SiteTiers.Tier.FACTION_CAPITAL, minor.id, SiteTiers.Tier.PROVINCE_CAPITAL);
            minorHuts.add(place(minorColony, MINOR_X, slot++));
            minorHuts.add(place(minorColony, MINOR_X, slot++));
            stage = Stage.LIFTED;
            wait = WAIT;
        }

        private void lifted(final NationsService svc)
        {
            check(OutpostColonies.countedHuts(minorColony) == 16, "a province capital keeps 16 huts, counted " + OutpostColonies.countedHuts(minorColony));
            check(TierCapService.undoneCount() == undoneBefore + 1, "a hut was taken down in a province capital");
            check(minorColony.getPermissions().hasPermission(sovereign, Action.PLACE_HUTS), "the Officer lost place huts in a province capital");
            note("as a province capital: 16 huts kept, place huts on");
            stage = Stage.DONE;
        }

        // -------------------------------------------------------------------------------------------- helpers

        /**
         * Places hut number {@code i} on a grid 5 wide, 12 blocks apart, around (x, Z + 6) and registers it the way MineColonies
         * does for a placed hut ({@code setPlacedBy}).
         */
        private BlockPos place(final IColony colony, final int x, final int i)
        {
            final int gx = x + (i % 5 - 2) * 12;
            final int gz = Z + (i / 5 - 2) * 12 + 6;
            final Block hut = HUTS[i % HUTS.length];
            final BlockPos pos = new BlockPos(gx, level.getHeight(Heightmap.Types.WORLD_SURFACE, gx, gz), gz);
            final BlockState st = hut.defaultBlockState();
            level.setBlock(pos, st, 3);
            hut.setPlacedBy(level, pos, st, null, new ItemStack(hut));
            check(colony.getServerBuildingManager().getBuilding(pos) != null, "hut " + i + " at " + pos.toShortString() + " did not register");
            return pos;
        }

        private boolean dropped(final BlockPos pos, final Item item)
        {
            return !level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2), e -> e.getItem().is(item)).isEmpty();
        }

        private void cleanUp(final NationsService svc)
        {
            SiteTiers.testTiers = null;
            final WorldState state = svc.state();
            deleteColony(minorColony);
            deleteColony(capitalColony);
            for (final int x : new int[] {X, MINOR_X})
            {
                for (final ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(new BlockPos(x, TerrainProbe.baseHeight(level, x, Z), Z)).inflate(48)))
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
                        state.overhaul.placeHutsOff.remove(id);
                    }
                }
                state.nations.remove(nation);
                state.relations.values().removeIf(r -> nation.equals(r.a) || nation.equals(r.b));
                state.treaties.removeIf(t -> nation.equals(t.a) || nation.equals(t.b));
                state.ledgers.remove(nation);
            }
            if (minor != null)
            {
                state.settlements.remove(minor.id);
                state.overhaul.placeHutsOff.remove(minor.id);
            }
            if (capital != null)
            {
                state.settlements.remove(capital.id);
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

        private void deleteColony(final IColony colony)
        {
            if (colony == null)
            {
                return;
            }
            try
            {
                IColonyManager.getInstance().deleteColonyByDimension(colony.getID(), false, level.dimension());
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations-test] tier: could not delete colony {}: {}", colony.getID(), e.toString());
            }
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

    /** Spec 10 Phase 3: "the building cap is enforced per tier" (roadmap row 3; design 3.3). */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "colonynations_tier")
    public static void theBuildingCapIsEnforcedPerTier(final GameTestHelper helper)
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
