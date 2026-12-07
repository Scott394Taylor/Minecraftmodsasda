package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.CoreBuildings;
import com.aexm.colonynations.capital.CoreHuts;
import com.aexm.colonynations.capitalhut.BlockHutCore;
import com.aexm.colonynations.capitalhut.BuildingCore;
import com.aexm.colonynations.capitalhut.BuildingGreatTemple;
import com.aexm.colonynations.capitalhut.CoreHutBuildings;
import com.aexm.colonynations.clergy.BuildingTemple;
import com.aexm.colonynations.core.CapitalHutKeeper;
import com.aexm.colonynations.core.CoreHutKeeper;
import com.aexm.colonynations.core.CoreViews;
import com.aexm.colonynations.core.MineColoniesHooks;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.FactionDetailViewPayload;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.util.BlockInfo;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Capitals Phase 5 part 2 (docs/capitals/design.md 7.1, 7.5, 15.14), GameTest 7 of the roadmap: in a player faction's
 * capital (a real colony, government Monarchy) three core huts placed by hand take slots 0, 1 and 2; the fourth is refused
 * by {@code canPlaceAt} ({@code NO_SLOT}), and a creative placement of it is taken down by the net; removing a hut that
 * never reached level 1 frees its slot at once, and the fourth then fits. The Great Temple's building is the Religion
 * module's temple class. Phase 5 part 3: the capital page of the Faction panel and the huts' Core Buildings tab show the
 * view, and the Sovereign's "Demolish" then "Confirm" takes a built hut down (slot shut for the cooldown, the replacement
 * cost owed). Area X 400000, Z -20000.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CoreHutGameTests
{
    private static final int X = 400_000;
    private static final int Z = -20_000;
    private static final String[] FIRST = {"grand_market", "treasury_mint", "garrison"};
    private static final String FOURTH = CoreHuts.GREAT_TEMPLE;

    private CoreHutGameTests()
    {
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] core huts: {}", line);
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new IllegalStateException(what);
        }
    }

    private enum Stage
    {
        SETUP, PLACE, BOUND, FOURTH, NET_CHECK, REMOVE, REMOVED, PAGE, DEMOLISHED, DONE, FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        Stage stage = Stage.SETUP;
        String failure;
        int wait;
        long nextId = -1;
        boolean coreWas;
        ServerPlayer founder;
        IColony colony;
        Settlement capital;
        String nation;
        BlockPos home;
        final BlockPos[] pos = new BlockPos[3];
        BlockPos fourthPos;
        int takenBefore;
        double duesBefore;

        Scenario(final ServerLevel level)
        {
            this.level = level;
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
                    case PLACE -> place(svc);
                    case BOUND -> bound(svc);
                    case FOURTH -> fourth(svc);
                    case NET_CHECK -> netCheck(svc);
                    case REMOVE -> remove(svc);
                    case REMOVED -> removed(svc);
                    case PAGE -> page(svc);
                    case DEMOLISHED -> demolished(svc);
                    default -> { }
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] core huts threw", e);
                failure = e instanceof IllegalStateException ? e.getMessage() : e.toString();
                note("FAILED " + failure);
                stage = Stage.FAILED;
            }
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                cleanUp(svc);
            }
        }

        private BlockHutCore block(final String core)
        {
            return CoreHutBuildings.BLOCK.get(core).get();
        }

        private CapitalRecord record(final NationsService svc)
        {
            return svc.state().capitals.get(nation);
        }

        /** Hand placement after {@code canPlaceAt} said yes: the block, then {@code setPlacedBy} registers the building. */
        private void put(final String core, final BlockPos p)
        {
            final BlockHutCore b = block(core);
            final BlockState st = b.defaultBlockState();
            level.setBlock(p, st, 3);
            b.setPlacedBy(level, p, st, founder, new ItemStack(b));
            check(colony.getServerBuildingManager().getBuilding(p) != null, core + " did not register at " + p.toShortString());
        }

        private void setup(final NationsService svc)
        {
            coreWas = CoreBuildings.settings.enabled();
            check(coreWas, "capitals.coreBuildings is off");
            final WorldState state = svc.state();
            nextId = state.nextId;
            forceLoad(X, Z, 3);
            founder = QuietPlayer.create(level, "CNCoreHuts");
            home = new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z);
            colony = IColonyManager.getInstance().createColony(level, home, founder, "Core Huts Home", "Caledonia");
            check(colony != null, "the colony was not created");
            MineColoniesHooks.registerPlayerColony(svc, colony);
            capital = PlayerNations.find(state, level.dimension().location().toString(), colony.getID());
            check(capital != null && capital.playerOwned, "the colony was not recorded as a player colony");
            nation = capital.nation;
            final Nation n = state.nation(nation);
            check(n != null && capital.id.equals(n.capital), "the colony is not its faction's capital");
            // Monarchy unlocks the Grand Market, Treasury and Mint, Garrison Fortress and Great Temple (design 7.2)
            n.government = "monarchy";
            for (int i = 0; i < 3; i++)
            {
                pos[i] = home.offset(12 + 8 * i, 0, 12);
            }
            fourthPos = home.offset(12, 0, -12);
            note("colony " + colony.getID() + " (" + capital.id + ") of faction " + nation + " at " + home.toShortString());
            stage = Stage.PLACE;
        }

        private void place(final NationsService svc)
        {
            for (int i = 0; i < 3; i++)
            {
                check(block(FIRST[i]).canPlaceAt(pos[i], founder), FIRST[i] + " refused: " + CoreHutKeeper.placeCheck(FIRST[i], level, pos[i], founder));
                put(FIRST[i], pos[i]);
                check(colony.getServerBuildingManager().getBuilding(pos[i]) instanceof BuildingCore c && FIRST[i].equals(c.core()),
                    "no " + FIRST[i] + " building");
            }
            wait = 3;
            stage = Stage.BOUND;
        }

        private void bound(final NationsService svc)
        {
            final CapitalRecord rec = record(svc);
            check(rec != null, "no capital record");
            for (int i = 0; i < 3; i++)
            {
                final CapitalRecord.Core c = CoreHuts.at(rec, capital.id, FIRST[i], pos[i].asLong());
                check(c != null, FIRST[i] + " was not bound to a slot");
                check(c.slot == i, FIRST[i] + " in slot " + c.slot + ", expected " + i);
            }
            note("three core huts bound to slots 0, 1, 2");
            stage = Stage.FOURTH;
        }

        /** GameTest 7: the fourth is refused by {@code canPlaceAt}, and a creative placement of it is taken down. */
        private void fourth(final NationsService svc)
        {
            final CoreBuildings.Check r = CoreHutKeeper.placeCheck(FOURTH, level, fourthPos, founder);
            check(r == CoreBuildings.Check.NO_SLOT, "the fourth core building got " + r + ", expected NO_SLOT");
            check(!block(FOURTH).canPlaceAt(fourthPos, founder), "canPlaceAt let a fourth core building in");
            check(CoreHutKeeper.placeCheck(FIRST[0], level, fourthPos, founder) == CoreBuildings.Check.BUILT, "a second Grand Market was not BUILT");
            takenBefore = CapitalHutKeeper.takenDownCount();
            put(FOURTH, fourthPos);
            check(colony.getServerBuildingManager().getBuilding(fourthPos) instanceof BuildingGreatTemple,
                "the Great Temple's building is not BuildingGreatTemple");
            check(colony.getServerBuildingManager().getBuilding(fourthPos) instanceof BuildingTemple, "the Great Temple is not a temple");
            wait = 3;
            stage = Stage.NET_CHECK;
        }

        private void netCheck(final NationsService svc)
        {
            check(colony.getServerBuildingManager().getBuilding(fourthPos) == null, "the net left the fourth core building standing");
            check(!level.getBlockState(fourthPos).is(block(FOURTH)), "the fourth hut block is still there");
            check(CapitalHutKeeper.takenDownCount() == takenBefore + 1, "taken down " + (CapitalHutKeeper.takenDownCount() - takenBefore) + ", expected 1");
            check(CoreHuts.at(record(svc), capital.id, FOURTH, fourthPos.asLong()) == null, "the taken-down hut holds a slot");
            check(record(svc).core.size() == 3, record(svc).core.size() + " core buildings recorded, expected 3");
            note("fourth refused (NO_SLOT), creative fourth taken down, three kept");
            stage = Stage.REMOVE;
        }

        /** Removing a hut that never reached level 1 frees its slot at once (D-C65). */
        private void remove(final NationsService svc)
        {
            final IBuilding b = colony.getServerBuildingManager().getBuilding(pos[1]);
            check(b != null && b.getBuildingLevel() == 0, "the Treasury and Mint is missing or built: " + b);
            b.destroy();
            level.removeBlock(pos[1], false);
            wait = 2;
            stage = Stage.REMOVED;
        }

        private void removed(final NationsService svc)
        {
            check(CoreHuts.at(record(svc), capital.id, FIRST[1], pos[1].asLong()) == null, "the removed hut still holds its slot");
            final CoreBuildings.Check r = CoreHutKeeper.placeCheck(FOURTH, level, fourthPos, founder);
            check(r == CoreBuildings.Check.OK, "after the removal the Great Temple got " + r);
            check(record(svc).slotFree.stream().noneMatch(d -> d > svc.state().day), "an unbuilt hut's removal started a cooldown");
            note("an unbuilt hut removed: slot free at once, the fourth now fits");
            stage = Stage.PAGE;
        }

        private static boolean hasAction(final FactionDetailViewPayload p, final String action)
        {
            return p.rows().stream().anyMatch(r -> action.equals(r.action()));
        }

        /**
         * Phase 5 part 3 (design 9.2, 15.15): the capital's row opens the capital page; the hut tab shows the faction's
         * view; "Demolish" asks, "Confirm" takes the built Grand Market down through the panel as a player would.
         */
        private void page(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Nation n = state.nation(nation);
            final String uuid = founder.getStringUUID();
            check(uuid.equals(Factions.sovereign(n)), "the founder is not the faction's Sovereign");
            final FactionDetailViewPayload settlements = svc.panel().detail(uuid, founder, nation, "settlements");
            check(hasAction(settlements, CoreViews.TAB), "the capital's row has no button to the capital page");
            final FactionDetailViewPayload page = svc.panel().detail(uuid, founder, nation, CoreViews.TAB);
            check(CoreViews.TAB.equals(page.tab()), "the capital page came back as tab " + page.tab());
            check(hasAction(page, "cap:core:ask:0:grand_market") && hasAction(page, "cap:core:ask:2:garrison"),
                "the capital page has no Demolish for slots 1 and 3");
            final CoreViews.Hut hut = CoreViews.hut(colony.getServerBuildingManager().getBuilding(pos[2]));
            check(nation.equals(hut.faction()) && hut.rows().size() > 3, "the Garrison's Core Buildings tab: " + hut.faction() + ", " + hut.rows().size() + " rows");
            // the builder is stood in for: the Grand Market reaches level 1 (the dawn sync would read it)
            final IBuilding market = colony.getServerBuildingManager().getBuilding(pos[0]);
            market.setBuildingLevel(1);
            CoreHuts.at(record(svc), capital.id, FIRST[0], pos[0].asLong()).level = 1;
            final FactionDetailViewPayload notAsked = svc.panel().detail(uuid, founder, nation, "cap:core:demolish:0:grand_market");
            check(colony.getServerBuildingManager().getBuilding(pos[0]) != null, "Confirm without Demolish took the hut down");
            final FactionDetailViewPayload asked = svc.panel().detail(uuid, founder, nation, "cap:core:ask:0:grand_market");
            check(CoreViews.TAB.equals(asked.tab()) && hasAction(asked, "cap:core:demolish:0:grand_market"), "Demolish showed no Confirm");
            duesBefore = com.aexm.colonynations.economy.treasury.Dues.total(state, nation);
            final FactionDetailViewPayload done = svc.panel().detail(uuid, founder, nation, "cap:core:demolish:0:grand_market");
            note("not asked: '" + notAsked.status().getString() + "', asked: '" + asked.status().getString() + "', confirmed: '"
                + done.status().getString() + "'");
            wait = 2;
            stage = Stage.DEMOLISHED;
        }

        private void demolished(final NationsService svc)
        {
            final WorldState state = svc.state();
            check(colony.getServerBuildingManager().getBuilding(pos[0]) == null, "the demolished Grand Market's building is still there");
            check(!level.getBlockState(pos[0]).is(block(FIRST[0])), "the demolished Grand Market's hut block is still there");
            check(CoreHuts.at(record(svc), capital.id, FIRST[0], pos[0].asLong()) == null, "the demolished Grand Market still holds slot 1");
            final long until = state.day + CoreBuildings.settings.replaceCooldownDays();
            check(record(svc).slotFree.size() > 0 && record(svc).slotFree.get(0) == until, "slot 1 is not shut until day " + until + ": "
                + record(svc).slotFree);
            check(CoreBuildings.freeSlot(record(svc), capital.id, CoreBuildings.settings.slots(), state.day) == 1, "the next free slot is not slot 2");
            final double owed = com.aexm.colonynations.economy.treasury.Dues.total(state, nation) - duesBefore;
            final double cost = com.aexm.colonynations.economy.EconomySettings.get().enabled() ? CoreBuildings.settings.replaceCost() : 0;
            check(Math.abs(owed - cost) < 1e-6, "demolishing booked " + owed + " emeralds of dues, expected " + cost);
            note("Grand Market demolished from the capital page: slot 1 shut until day " + until + ", " + owed + " owed; PASSED");
            stage = Stage.DONE;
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
                    note("could not delete colony " + colony.getID() + ": " + e);
                }
            }
            if (home != null)
            {
                for (final ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(home).inflate(48)))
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
                    }
                }
                state.nations.remove(nation);
                state.capitals.remove(nation);
                state.relations.values().removeIf(r -> nation.equals(r.a) || nation.equals(r.b));
                state.treaties.removeIf(t -> nation.equals(t.a) || nation.equals(t.b));
                state.ledgers.remove(nation);
                if (state.economy != null)
                {
                    state.economy.dues.removeIf(d -> nation.equals(d.faction));
                    state.economy.books.remove(nation);
                    state.economy.counts.remove(nation);
                }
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

    /**
     * Phase 6 (design 15.17, 15.19): every core building blueprint (default plans and documented forms) loads from the jar's packs with its own hut block and
     * the block-entity data at the primary offset, so a builder has something to build at each of the five levels (R-C61).
     */
    @GameTest(template = "empty", timeoutTicks = 2400, batch = "colonynations_coreblueprints")
    public static void theCoreBlueprintsLoadFromTheJar(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Map<String, CompletableFuture<Blueprint>> futures = new LinkedHashMap<>();
        final Map<String, String> coreOf = new LinkedHashMap<>();
        final String[] failure = {null};
        helper.succeedWhen(() -> {
            if (failure[0] != null)
            {
                throw new GameTestAssertException(failure[0]);
            }
            if (futures.isEmpty())
            {
                for (final String pack : CapitalHuts.PACKS.values())
                {
                    if (!StructurePacks.hasPack(pack))
                    {
                        throw new GameTestAssertException("waiting for pack " + pack);
                    }
                }
                for (final Map.Entry<String, String> p : CapitalHuts.PACKS.entrySet())
                {
                    for (final String core : CoreHuts.TYPES)
                    {
                        for (final String form : CoreHuts.FORMS.get(core))
                        {
                            for (int l = 1; l <= CoreHuts.MAX_LEVEL; l++)
                            {
                                final String path = CoreHuts.path(core, form, l);
                                final String key = p.getValue() + " | " + path;
                                futures.put(key, StructurePacks.getBlueprintFuture(p.getValue(), path, level.registryAccess()));
                                coreOf.put(key, core);
                            }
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
                if (bp == null)
                {
                    failure[0] = e.getKey() + " did not load";
                    note("FAILED " + failure[0]);
                    throw new GameTestAssertException(failure[0]);
                }
                final BlockInfo info = bp.getBlockInfoAsMap().get(bp.getPrimaryBlockOffset());
                final BlockHutCore expected = CoreHutBuildings.BLOCK.get(coreOf.get(e.getKey())).get();
                if (info == null || info.getState().getBlock() != expected || !info.hasTileEntityData())
                {
                    failure[0] = e.getKey() + ": primary block " + (info == null ? null : info.getState()) + ", block entity data "
                        + (info != null && info.hasTileEntityData());
                    note("FAILED " + failure[0]);
                    throw new GameTestAssertException(failure[0]);
                }
            }
            if (futures.size() != 540)
            {
                failure[0] = futures.size() + " core building blueprints, 540 expected";
                throw new GameTestAssertException(failure[0]);
            }
            note(futures.size() + " core building blueprints loaded from " + CapitalHuts.PACKS.size() + " packs, hut at each primary offset; PASSED");
        });
    }

    /** GameTest 7 (roadmap Phase 5): a fourth core building is refused. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "colonynations_corehut")
    public static void aFourthCoreBuildingIsRefused(final GameTestHelper helper)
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
