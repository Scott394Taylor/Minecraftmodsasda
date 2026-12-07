package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.FakeOwners;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.OutpostColonies;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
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

/**
 * Outposts Phase 1b in-game test, spec 05's "a fourth hut is refused" (docs/outposts/design.md 5.2, 5.3, 5.4, 6 and 18): an AI
 * faction's real outpost colony (owned by the faction's FakePlayer, as the {@code Materializer} makes it) with a
 * {@link QuietPlayer} Officer. Huts are placed the way MineColonies registers a placed hut ({@code Block#setPlacedBy},
 * which Structurize's paste and the build tool also end in).
 * <ol>
 *   <li>After the paste ({@code OutpostColonies.afterSettle}) "move in" is off and the Officer may place huts.</li>
 *   <li>A Guard Tower, a Lumberjack and a Tavern: the Tavern is not on the outpost list, so one tick later it is taken
 *       down and its hut item drops at the hut (no member is in the world); 2 of 3, the Officer may still place huts.</li>
 *   <li>A Builder's Hut: 3 of 3, every rank loses {@code PLACE_HUTS}, so a player's fourth hut is refused before it is
 *       placed.</li>
 *   <li>A Miner's Hut that still gets in (as an op in creative mode could) is taken down one tick later and its item
 *       returned; still 3 of 3.</li>
 *   <li>The Lumberjack is removed: 2 of 3, the Officer gets {@code PLACE_HUTS} back.</li>
 *   <li>Nine citizens join: the newest goes back to the simulated parent, 8 stay.</li>
 * </ol>
 * Everything added is removed again and the id counter restored. Lines starting with {@code [colonynations-test] outpost}
 * in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OutpostGameTests
{
    private static final int X = 248_000;
    private static final int Z = 30_000;
    private static final String AI = "cno_ai";
    private static final String OUTPOST = AI + "_o";
    private static final String CAPITAL = AI + "_s";
    /** Ticks between stages: the safety net acts one tick after a hut or citizen enters. */
    private static final int WAIT = 4;

    private OutpostGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        BELOW,
        FULL,
        FOURTH,
        REMOVED,
        PEOPLE,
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
        int sentBefore;
        int parentPopulation;
        IColony colony;
        ServerPlayer officer;
        BlockPos centre;
        BlockPos tavern;
        BlockPos lumber;
        BlockPos miner;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] outpost: {}", line);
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
                    case FOURTH -> fourth(svc);
                    case REMOVED -> removed(svc);
                    case PEOPLE -> people(svc);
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
                ColonyNations.LOGGER.error("[colonynations-test] outpost threw", e);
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
            check(NationsConfig.OUTPOST_CAP_ENFORCEMENT.get() && NationsConfig.OUTPOST_UNDO_EXTRA_HUTS.get(), "outposts.capEnforcement or undoExtraHuts is off");
            final WorldState state = svc.state();
            final Content content = svc.content();
            nextId = state.nextId;
            undoneBefore = OutpostColonies.undoneCount();
            sentBefore = OutpostColonies.sentBackCount();
            final Nation ai = ai(state, content);
            forceLoad(X, Z, 2);
            centre = new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z);
            // The faction exists before the colony, so MineColonies' "colony created" event does not make it a player colony.
            colony = IColonyManager.getInstance().createColony(level, centre, FakeOwners.get(level, ai), "Test Outpost", "Caledonia");
            check(colony != null, "the outpost colony was not created");
            final Settlement o = new Settlement();
            o.id = OUTPOST;
            o.nation = ai.id;
            o.name = "Test Outpost";
            o.kind = Outposts.KIND;
            o.role = Outposts.ROLE;
            o.tier = SettlementTier.HAMLET;
            o.dimension = level.dimension().location().toString();
            o.x = colony.getCenter().getX();
            o.y = colony.getCenter().getY();
            o.z = colony.getCenter().getZ();
            o.population = 3;
            o.state = SettlementState.REAL;
            o.colonyId = colony.getID();
            o.buildings.add(new BuildingRecord("townhall", 1));
            state.settlements.put(o.id, o);
            ai.settlements.add(o.id);
            final OutpostRecord r = new OutpostRecord();
            r.parent = CAPITAL;
            r.foundedDay = state.day;
            r.heldSince = state.day;
            r.purpose = "defense";
            state.outposts.put(o.id, r);

            officer = QuietPlayer.create(level, "CNOutposter");
            final IPermissions p = colony.getPermissions();
            p.addPlayer(officer.getGameProfile(), p.getRankOfficer());
            check(p.isColonyMember(officer), "the Officer is not a member");
            check(p.hasPermission(officer, Action.PLACE_HUTS), "an Officer may not place huts in a new colony (MineColonies' default)");

            OutpostColonies.afterSettle(svc, o, colony);
            check(OutpostColonies.moveInIsOff(colony), "\"move in\" is still on after the paste");
            check(r.realHuts == 0, "an empty outpost counts " + r.realHuts + " huts");
            check(p.hasPermission(officer, Action.PLACE_HUTS), "the Officer lost place huts at 0 of 3");

            place(ModBlocks.blockHutGuardTower, X + 10, Z + 10);
            lumber = place(ModBlocks.blockHutLumberjack, X - 10, Z + 10);
            tavern = place(ModBlocks.blockHutTavern, X + 10, Z - 10);
            check(colony.getServerBuildingManager().getBuilding(tavern) != null, "the placed Tavern did not register with the colony");
            note("placed a Guard Tower, a Lumberjack and a Tavern");
            stage = Stage.BELOW;
            wait = WAIT;
        }

        private void below(final NationsService svc)
        {
            final OutpostRecord r = record(svc);
            check(colony.getServerBuildingManager().getBuilding(tavern) == null, "the Tavern (not on the outpost list) was not taken down");
            check(!level.getBlockState(tavern).is(ModBlocks.blockHutTavern), "the Tavern's hut block is still there");
            check(dropped(tavern, ModBlocks.blockHutTavern.asItem()), "no Tavern hut item dropped at the hut");
            check(OutpostColonies.undoneCount() == undoneBefore + 1, "undone " + (OutpostColonies.undoneCount() - undoneBefore) + ", expected 1");
            check(r.realHuts == 2, "2 of 3 expected, counted " + r.realHuts);
            check(colony.getPermissions().hasPermission(officer, Action.PLACE_HUTS), "the Officer lost place huts at 2 of 3");
            note("tavern taken down, 2 of 3, officer may place huts");
            place(ModBlocks.blockHutBuilder, X - 10, Z - 10);
            stage = Stage.FULL;
            wait = WAIT;
        }

        private void full(final NationsService svc)
        {
            final OutpostRecord r = record(svc);
            final IPermissions p = colony.getPermissions();
            check(r.realHuts == 3, "3 of 3 expected, counted " + r.realHuts);
            check(!p.hasPermission(officer, Action.PLACE_HUTS), "the Officer may still place huts at 3 of 3");
            check(!p.hasPermission(p.getRankOfficer(), Action.PLACE_HUTS), "the Officer rank still has place huts");
            check(!p.hasPermission(p.getRankOwner(), Action.PLACE_HUTS), "the Owner rank still has place huts");
            check(r.placeHutsOff.contains(p.getRankOfficer().getId()), "the Officer rank is not remembered as switched off");
            note("3 of 3: place huts off for ranks " + r.placeHutsOff);
            // A hut that still gets in (an op in creative mode, a reactivated hut block, another mod).
            miner = place(ModBlocks.blockHutMiner, X + 18, Z);
            check(colony.getServerBuildingManager().getBuilding(miner) != null, "the placed Miner's Hut did not register with the colony");
            stage = Stage.FOURTH;
            wait = WAIT;
        }

        private void fourth(final NationsService svc)
        {
            final OutpostRecord r = record(svc);
            check(colony.getServerBuildingManager().getBuilding(miner) == null, "the fourth hut was not taken down");
            check(!level.getBlockState(miner).is(ModBlocks.blockHutMiner), "the fourth hut's block is still there");
            check(dropped(miner, ModBlocks.blockHutMiner.asItem()), "the fourth hut's item was not given back");
            check(OutpostColonies.undoneCount() == undoneBefore + 2, "undone " + (OutpostColonies.undoneCount() - undoneBefore) + ", expected 2");
            check(r.realHuts == 3, "3 of 3 expected after the undo, counted " + r.realHuts);
            check(!colony.getPermissions().hasPermission(officer, Action.PLACE_HUTS), "the Officer got place huts back at 3 of 3");
            note("fourth hut taken down, still 3 of 3");
            final IBuilding b = colony.getServerBuildingManager().getBuilding(lumber);
            check(b != null, "the Lumberjack is gone");
            b.destroy();
            level.removeBlock(lumber, false);
            stage = Stage.REMOVED;
            wait = WAIT;
        }

        private void removed(final NationsService svc)
        {
            final OutpostRecord r = record(svc);
            check(r.realHuts == 2, "2 of 3 expected after a removal, counted " + r.realHuts);
            check(colony.getPermissions().hasPermission(officer, Action.PLACE_HUTS), "the Officer did not get place huts back at 2 of 3");
            check(colony.getPermissions().hasPermission(colony.getPermissions().getRankOwner(), Action.PLACE_HUTS), "the Owner rank did not get place huts back");
            check(r.placeHutsOff.isEmpty(), "ranks still remembered: " + r.placeHutsOff);
            note("lumberjack removed, 2 of 3, place huts back");
            final Settlement parent = svc.state().settlement(CAPITAL);
            parentPopulation = parent.population;
            for (int i = 0; i < 9; i++)
            {
                final ICitizenData c = colony.getCitizenManager().spawnOrCreateCivilian((ICitizenData) null, level, new ArrayList<>(List.of(centre.above())), true);
                check(c != null, "citizen " + i + " was not created");
                // As MineColonies' own spawn command announces a new citizen (CommandCitizenSpawnNew).
                IMinecoloniesAPI.getInstance().getEventBus().post(new CitizenAddedModEvent(c, CitizenAddedModEvent.CitizenAddedSource.COMMANDS));
            }
            check(colony.getCitizenManager().getCurrentCitizenCount() == 9, "9 citizens expected, have " + colony.getCitizenManager().getCurrentCitizenCount());
            stage = Stage.PEOPLE;
            wait = WAIT;
        }

        private void people(final NationsService svc)
        {
            final int now = colony.getCitizenManager().getCurrentCitizenCount();
            check(now == Outposts.populationCap(svc.state().settlement(OUTPOST)), "the population cap holds " + now + " people");
            check(OutpostColonies.sentBackCount() == sentBefore + 1, "sent back " + (OutpostColonies.sentBackCount() - sentBefore) + ", expected 1");
            check(svc.state().settlement(CAPITAL).population == parentPopulation + 1, "the simulated parent did not get the person back");
            note(now + " people stay, 1 went back to the parent");
            stage = Stage.DONE;
        }

        // -------------------------------------------------------------------------------------------- helpers

        private OutpostRecord record(final NationsService svc)
        {
            final OutpostRecord r = svc.state().outposts.get(OUTPOST);
            check(r != null, "the outpost record is gone");
            return r;
        }

        /** An AI monarchy with a simulated capital (the outpost's parent). */
        private Nation ai(final WorldState state, final Content content)
        {
            final Nation n = new Nation();
            n.id = AI;
            n.name = "Outpost Test Realm";
            n.culture = "northfolk";
            n.government = "monarchy";
            n.leaderName = "Ruler of " + AI;
            final CultureDef c = content.cultures.get(n.culture);
            Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 11L, state.day, true);
            n.personalities = new ArrayList<>();
            n.gov.traits.clear();
            n.gov.leaderTraits.clear();
            final Settlement s = new Settlement();
            s.id = CAPITAL;
            s.nation = AI;
            s.name = "Outpost Test Hall";
            s.dimension = level.dimension().location().toString();
            s.x = X + 400;
            s.z = Z;
            s.population = 20;
            s.state = SettlementState.ABSTRACT;
            for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack"))
            {
                s.buildings.add(new BuildingRecord(b, 1));
            }
            n.settlements.add(s.id);
            n.capital = s.id;
            state.nations.put(n.id, n);
            state.settlements.put(s.id, s);
            return n;
        }

        /** Places a hut block and registers it the way MineColonies does for a placed hut ({@code setPlacedBy}). */
        private BlockPos place(final Block hut, final int x, final int z)
        {
            final BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), z);
            final BlockState st = hut.defaultBlockState();
            level.setBlock(pos, st, 3);
            hut.setPlacedBy(level, pos, st, null, new ItemStack(hut));
            return pos;
        }

        private boolean dropped(final BlockPos pos, final Item item)
        {
            return !level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2), e -> e.getItem().is(item)).isEmpty();
        }

        private void cleanUp(final NationsService svc)
        {
            final WorldState state = svc.state();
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
                    ColonyNations.LOGGER.warn("[colonynations-test] outpost: could not delete colony {}: {}", colony.getID(), e.toString());
                }
            }
            if (centre != null)
            {
                for (final ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(40)))
                {
                    e.discard();
                }
            }
            state.outposts.remove(OUTPOST);
            state.settlements.remove(OUTPOST);
            state.settlements.remove(CAPITAL);
            state.nations.remove(AI);
            state.relations.values().removeIf(r -> AI.equals(r.a) || AI.equals(r.b));
            state.treaties.removeIf(t -> AI.equals(t.a) || AI.equals(t.b));
            state.ledgers.remove(AI);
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

    /** Spec 05 deliverable 6: "a fourth hut is refused" (design 18), with the safety net and the population cap. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "colonynations_outpost")
    public static void aFourthHutIsRefused(final GameTestHelper helper)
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
