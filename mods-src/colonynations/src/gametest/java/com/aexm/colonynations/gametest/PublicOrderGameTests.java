package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.FakeOwners;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.order.Allegiance;
import com.aexm.colonynations.overhaul.order.OrderDay;
import com.aexm.colonynations.overhaul.order.OrderRecord;
import com.aexm.colonynations.overhaul.order.PublicOrder;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.server.OrderService;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Spec 10 Phase 3 part 3, Public Order (docs/overhaul/design.md 5.2 and 5.3) on a real server. An AI faction
 * ("cno_ai", capital far away) holds a REAL colony owned by its FakePlayer whose order is pinned at -100: unhappy, no
 * food, no guards, taken today. Its province is the town alone.
 * <ol>
 *   <li>One overhaul day ({@link OrderService#run}), on a day whose draw sends a band: Public Order -100, a rebel band
 *       strikes the town (raids switched off through {@link OrderService#testNoRaid}, so it is settled abstractly:
 *       defence -10%, food -2%), and the province rebels: the town, the faction's least loyal one that is not its
 *       capital, becomes a Free City and its colony goes to the Free City's FakePlayer; its order starts again at 0.</li>
 *   <li>The same day run again: no band, no rebellion, defence unchanged.</li>
 * </ol>
 * Everything added is removed again. Lines starting {@code [colonynations-test] public order} tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PublicOrderGameTests
{
    private static final int X = 870_000;
    private static final int Z = -60_000;
    private static final String AI = "cno_ai";
    private static final String TOWN = "cno_town";
    private static final int WAIT = 3;

    private PublicOrderGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        AFTER,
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
        long day;
        long orderDay = -1;
        boolean ran;
        String key;
        Settlement town;
        IColony colony;
        String free;
        double defenseAfter;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] public order: {}", line);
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
                    case AFTER -> after(svc);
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
                ColonyNations.LOGGER.error("[colonynations-test] public order threw", e);
                failure = e instanceof IllegalStateException ? e.getMessage() : e.toString();
                note("FAILED " + failure);
                stage = Stage.FAILED;
            }
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                cleanUp(svc);
            }
        }

        private void setup(final NationsService svc)
        {
            check(OverhaulConfig.orderSettings().enabled(), "Public Order is off (overhaul.regions, overhaul.allegiance or overhaul.order)");
            check(OverhaulClock.day() >= 0, "the overhaul clock has not started");
            final WorldState state = svc.state();
            final Content content = svc.content();
            nextId = state.nextId;
            orderDay = state.overhaul.orderDay;
            forceLoad(X, Z, 3);
            final String dim = level.dimension().location().toString();
            final Nation ai = ai(state, content, AI, X + 40_000, 10);

            final BlockPos home = new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z);
            colony = IColonyManager.getInstance().createColony(level, home, FakeOwners.get(level, ai), "Order Town", "Caledonia");
            check(colony != null, "the colony was not created");
            town = new Settlement();
            town.id = TOWN;
            town.nation = AI;
            town.name = "Order Town";
            town.leaderName = "Ada Order";
            town.tier = SettlementTier.VILLAGE;
            town.dimension = dim;
            town.x = colony.getCenter().getX();
            town.y = colony.getCenter().getY();
            town.z = colony.getCenter().getZ();
            town.state = SettlementState.REAL;
            town.colonyId = colony.getID();
            town.population = 10;
            town.morale = 0;
            town.defense = 40;
            town.setStock(Resource.FOOD, 50);
            town.buildings.add(new BuildingRecord("townhall", 1));
            state.settlements.put(town.id, town);
            ai.settlements.add(town.id);

            // A day whose draw for this province sends a band at PO -100 (chance 0.5); draws are stable per key and day.
            key = PublicOrder.provinceKey(town, RegionRules.stores == null ? null : RegionRules.stores.store(dim));
            day = Math.max(OverhaulClock.day(), orderDay + 1);
            while (PublicOrder.roll(key, day) >= PublicOrder.bandChance(-100))
            {
                day++;
            }
            // Hap -40 (happiness 0), Food -30 (none), Gar 0, Conq -30 (taken today): O* = -100, and O already there.
            final OrderRecord rec = new OrderRecord(50);
            rec.order = -100;
            rec.captured = day;
            state.overhaul.orders.put(town.id, rec);
            OrderService.testInputs = Map.of(town.id, new Allegiance.Inputs(0, 0, false, 0));
            OrderService.testNoRaid = true;

            ran = true;
            final OrderDay.Result r = OrderService.run(svc, day);
            final PublicOrder.Terms t = r.order().get(town.id);
            check(t != null, "the town got no order terms");
            note("province " + key + " on overhaul day " + day + ": terms happiness " + t.hap() + ", food " + t.food() + ", tax " + t.tax()
                + ", conquest " + t.conq() + ", target " + t.target() + "; PO " + r.provinces().get(key) + "; events " + r.events());
            check(t.target() == -100, "O* is " + t.target() + ", not -100");
            final Double po = r.provinces().get(key);
            check(po != null && po == -100, "Public Order of " + key + " is " + po + ", not -100");
            final OrderDay.Event band = r.events().stream().filter(e -> e.kind() == OrderDay.Kind.BAND).findFirst().orElse(null);
            check(band != null && town.id.equals(band.settlement()) && band.order(), "no rebel band on the town: " + r.events());
            check(Math.abs(town.defense - 36) < 1e-6, "defence after the band is " + town.defense + ", not 36");
            check(Math.abs(town.stock(Resource.FOOD) - 49) < 1e-6, "food after the band is " + town.stock(Resource.FOOD) + ", not 49");
            final OrderDay.Event rising = r.events().stream().filter(e -> e.kind() == OrderDay.Kind.FREE_CITY).findFirst().orElse(null);
            check(rising != null && town.id.equals(rising.settlement()) && rising.order() && AI.equals(rising.from()),
                "no Free City from the rebellion: " + r.events());
            free = rising.to();
            check(state.overhaul.orderRebellions.get(key) != null && state.overhaul.orderRebellions.get(key) == day,
                "the province's rebellion day is not recorded");
            defenseAfter = town.defense;
            stage = Stage.AFTER;
            wait = WAIT;
        }

        private void after(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Nation n = state.nation(free);
            check(n != null && n.minor && free.equals(town.nation), "the town is in " + town.nation + ", not the Free City " + free);
            check(FakeOwners.uuid(free).equals(colony.getPermissions().getOwner()), "the colony is not owned by the Free City's FakePlayer");
            final OrderRecord rec = state.overhaul.orders.get(town.id);
            check(rec != null && rec.order == 0 && rec.allegiance == Allegiance.START_FREE_CITY,
                "the Free City's order " + (rec == null ? "none" : rec.order + ", Allegiance " + rec.allegiance));
            check(PublicOrder.outputFactor(state, town) == 1, "output factor " + PublicOrder.outputFactor(state, town) + " for the new Free City");
            // The same day again: nothing more (D-V42).
            final int events = OrderService.eventCount();
            final OrderDay.Result again = OrderService.run(svc, day);
            check(again.events().isEmpty() && OrderService.eventCount() == events, "running the day again did something: " + again.events());
            check(town.defense == defenseAfter, "defence changed on the second run: " + town.defense);
            note("band settled abstractly (defence 40 -> 36, food 50 -> 49), " + town.name + " rose as the Free City " + n.name
                + " and its colony went to its FakePlayer; the same day again did nothing");
            stage = Stage.DONE;
        }

        /** An AI monarchy with an abstract capital of {@code people} at ({@code x}, Z) (as {@code AllegianceGameTests}). */
        private Nation ai(final WorldState state, final Content content, final String id, final int x, final int people)
        {
            final Nation n = new Nation();
            n.id = id;
            n.name = id;
            n.culture = "northfolk";
            n.government = "monarchy";
            n.leaderName = "Ruler of " + id;
            final CultureDef c = content.cultures.get(n.culture);
            Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 7L, state.day, true);
            n.personalities = new ArrayList<>();
            n.gov.traits.clear();
            n.gov.leaderTraits.clear();
            final Settlement s = new Settlement();
            s.id = id + "_s";
            s.nation = id;
            s.name = id + " Hall";
            s.dimension = level.dimension().location().toString();
            s.x = x;
            s.z = Z;
            s.population = people;
            s.state = SettlementState.ABSTRACT;
            for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack"))
            {
                s.buildings.add(new BuildingRecord(b, 1));
            }
            n.settlements.add(s.id);
            n.capital = s.id;
            state.nations.put(id, n);
            state.settlements.put(s.id, s);
            return n;
        }

        private void cleanUp(final NationsService svc)
        {
            OrderService.testInputs = null;
            OrderService.testNoRaid = null;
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
                    ColonyNations.LOGGER.warn("[colonynations-test] public order: could not delete colony {}: {}", colony.getID(), e.toString());
                }
            }
            final List<String> nations = new ArrayList<>(List.of(AI));
            if (free != null)
            {
                nations.add(free);
            }
            for (final String id : nations)
            {
                final Nation n = state.nation(id);
                if (n != null)
                {
                    for (final String sid : List.copyOf(n.settlements))
                    {
                        forget(state, sid);
                    }
                }
                state.nations.remove(id);
                state.relations.values().removeIf(r -> id.equals(r.a) || id.equals(r.b));
                state.treaties.removeIf(t -> id.equals(t.a) || id.equals(t.b));
                state.ledgers.remove(id);
                state.capitals.remove(id);
                state.religion.states.remove(id);
                state.overhaul.minors.remove(id);
                for (final Nation other : state.nations.values())
                {
                    other.knownBy.remove(id);
                }
            }
            for (final String sid : List.of(TOWN, AI + "_s"))
            {
                forget(state, sid);
            }
            if (key != null)
            {
                state.overhaul.orderRebellions.remove(key);
            }
            if (ran)
            {
                // Hand the daily run back to the clock (this test ran a day that may lie ahead of it).
                state.overhaul.orderDay = orderDay;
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
            state.overhaul.orders.remove(sid);
            state.overhaul.borders.remove(sid);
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

    /** Spec 10 Phase 3 part 3: Public Order at -100 sends a band and frees the town (design 5.2 and 5.3). */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "colonynations_order")
    public static void publicOrderAtMinusHundredSendsABandAndFreesTheTown(final GameTestHelper helper)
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
                throw new GameTestAssertException("public order test at stage " + sc.stage);
            }
        });
    }
}
