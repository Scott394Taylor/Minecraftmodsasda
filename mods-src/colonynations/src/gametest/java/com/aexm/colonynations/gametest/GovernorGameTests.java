package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.order.Allegiance;
import com.aexm.colonynations.overhaul.order.GovernorRecord;
import com.aexm.colonynations.overhaul.order.Governors;
import com.aexm.colonynations.overhaul.order.OrderDay;
import com.aexm.colonynations.overhaul.order.OrderRecord;
import com.aexm.colonynations.overhaul.order.PublicOrder;
import com.aexm.colonynations.overhaul.region.CellResult;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.overhaul.server.OrderService;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Spec 10 Phase 3 part 4, governors (docs/overhaul/design.md 6.2 and 6.3) on a real server. An AI monarchy ("cng_ai")
 * holds two simulated towns in one province of a region store made for the test (the GameTest world generates no regions
 * here; {@link OrderService#testStores}): its capital in region A and a town in region B, the province's capital region.
 * <ol>
 *   <li>Its council day ({@link OrderService#run}): the council appoints one of its councillors governor of the province
 *       (an AI appointment, with the holder's name); both towns get the Allegiance governor term (+10) and, with the Order
 *       specialisation, the order term; the councillor's seat counts as vacant at home ({@link Governors#seatsAway}).</li>
 *   <li>The same day again: no second appointment (the province has its governor).</li>
 *   <li>The next day: the governor is paid 1 emerald from the treasury (while the economy is on).</li>
 *   <li>The councillor leaves the council: the next day the governorship ends as vacant.</li>
 * </ol>
 * Everything added is removed again. Lines starting {@code [colonynations-test] governors} tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GovernorGameTests
{
    private static final int X = 880_000;
    private static final int Z = -60_000;
    private static final String AI = "cng_ai";
    private static final String TOWN = "cng_b";
    private static final int WAIT = 3;
    private static final double FUNDS = 100;

    private GovernorGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        AGAIN,
        PAY,
        VACANT,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        Stage stage = Stage.SETUP;
        String failure;
        int wait;
        long nextId = -1;
        long day;
        long orderDay = -1;
        boolean ran;
        String province;
        String target;
        Nation ai;
        Settlement capital;
        Settlement town;
        String dim;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] governors: {}", line);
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
                    case AGAIN -> again(svc);
                    case PAY -> pay(svc);
                    case VACANT -> vacant(svc);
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
                ColonyNations.LOGGER.error("[colonynations-test] governors threw", e);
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
            check(Governors.settings.enabled() && Governors.settings.aiAppoints(), "governors or AI appointments are off (overhaul.governors)");
            check(OverhaulClock.day() >= 0, "the overhaul clock has not started");
            final WorldState state = svc.state();
            final Content content = svc.content();
            check(content.governorOffices.containsKey("monarchy"), "no governor office for the monarchy");
            nextId = state.nextId;
            orderDay = state.overhaul.orderDay;
            dim = level.dimension().location().toString();

            // One cell of 16 x 16 chunks: region A on its west half, region B (the province's capital region) on its east half.
            final int cellX = Math.floorDiv(X >> 4, 16);
            final int cellZ = Math.floorDiv(Z >> 4, 16);
            final int baseX = cellX * 16;
            final int baseZ = cellZ * 16;
            final RegionStore store = new RegionStore(2, 16);
            final int[] parcels = new int[64];
            for (int i = 0; i < parcels.length; i++)
            {
                parcels[i] = (i % 8) < 4 ? 0 : 1;
            }
            store.apply(new CellResult(cellX, cellZ, parcels, List.of(part("cngA", baseX + 3, baseZ + 8), part("cngB", baseX + 12, baseZ + 8)),
                List.of(new CellResult.ProvincePart("cngP", "Governed Shire", List.of("cngA", "cngB"), "cngB", false))), i -> "temperate");
            OrderService.testStores = d -> dim.equals(d) ? store : null;

            ai = ai(state, content);
            capital = town(state, AI + "_s", "Shire Hall", baseX + 3, baseZ + 8, 10, 1);
            town = town(state, TOWN, "Shire Market", baseX + 12, baseZ + 8, 8, 2);
            ai.capital = capital.id;
            province = dim + "|cngP|" + AI;
            target = Governors.PROVINCE + province;

            day = Math.max(OverhaulClock.day(), orderDay + 1);
            while (!Ministries.councilDay(ai, day))
            {
                day++;
            }
            ran = true;
            final OrderDay.Result r = OrderService.run(svc, day);
            final OrderRecord rec = state.overhaul.orders.get(TOWN);
            check(rec != null && province.equals(rec.province) && rec.provinceSeat, "the market town's province is " + (rec == null ? "none" : rec.province
                + ", seat " + rec.provinceSeat));
            final Governors.News appointed = r.governors().stream().filter(g -> g.end() == null).findFirst().orElse(null);
            check(appointed != null, "no governor appointed on the council day " + day + ": " + r.governors());
            final GovernorRecord g = state.overhaul.governors.get(target);
            check(g != null && AI.equals(g.faction) && Council.MINISTRIES.contains(g.seat), "no governor of the province: " + state.overhaul.governors);
            check(g.name.equals(Governors.aiHolder(ai, g.seat)), "the governor is " + g.name + ", not the " + g.seat + " " + Governors.aiHolder(ai, g.seat));
            check(!g.seat.equals(ai.gov.focus), "the council's focus seat " + g.seat + " went to govern");
            for (final Settlement s : List.of(capital, town))
            {
                final Allegiance.Terms t = r.terms().get(s.id);
                check(t != null && t.gov() == Allegiance.GOVERNOR_TERM, s.name + " has the governor term " + (t == null ? "none" : t.gov()));
                final PublicOrder.Terms o = r.order().get(s.id);
                final double want = Governors.Spec.ORDER.id().equals(g.spec) ? PublicOrder.GOVERNOR_ORDER : 0;
                check(o != null && o.gov() == want, s.name + " has the order governor term " + (o == null ? "none" : o.gov()) + ", not " + want);
            }
            Governors.seatsAway(state, ai, 5);
            check(ai.gov.effectiveness.getOrDefault(g.seat, 1.0) == Council.VACANT, "the " + g.seat + " seat is not vacant at home: "
                + ai.gov.effectiveness.get(g.seat));
            note(g.name + " (" + g.seat + ") governs " + OrderService.targetName(state, target).getString() + " for " + AI + " with " + g.spec
                + " from overhaul day " + day + "; Allegiance +10 in both towns, seat vacant at home");
            stage = Stage.AGAIN;
            wait = WAIT;
        }

        private void again(final NationsService svc)
        {
            final WorldState state = svc.state();
            final OrderDay.Result r = OrderService.run(svc, day);
            check(r.governors().isEmpty(), "running the day again changed governors: " + r.governors());
            check(Governors.of(state, AI).size() == 1, "the faction has " + Governors.of(state, AI).size() + " governors, not 1");
            stage = Stage.PAY;
            wait = WAIT;
        }

        private void pay(final NationsService svc)
        {
            final WorldState state = svc.state();
            final double before = ai.treasury.getOrDefault(Treasury.CURRENCY, 0.0);
            final OrderDay.Result r = OrderService.run(svc, day + 1);
            final GovernorRecord g = state.overhaul.governors.get(target);
            check(g != null && g.paid == day + 1, "the governor was not paid on day " + (day + 1) + ": " + (g == null ? "gone " + r.governors() : g.paid));
            final double after = ai.treasury.getOrDefault(Treasury.CURRENCY, 0.0);
            if (EconomySettings.get().enabled())
            {
                check(Math.abs(before - Governors.settings.cost() - after) < 1e-6, "the treasury went " + before + " -> " + after);
            }
            note("paid on day " + (day + 1) + ": treasury " + before + " -> " + after);
            stage = Stage.VACANT;
            wait = WAIT;
        }

        private void vacant(final NationsService svc)
        {
            final WorldState state = svc.state();
            final GovernorRecord g = state.overhaul.governors.get(target);
            check(g != null, "the governor is gone before the seat emptied");
            final String seat = g.seat;
            ai.gov.council.remove(seat);
            final OrderDay.Result r = OrderService.run(svc, day + 2);
            final Governors.News ended = r.governors().stream().filter(n -> n.end() != null).findFirst().orElse(null);
            check(ended != null && ended.end() == Governors.End.VACANT && target.equals(ended.governor().target), "no vacant end: " + r.governors());
            check(!state.overhaul.governors.containsKey(target), "the governorship is still recorded");
            note("the " + seat + " left the council: the governorship ended (vacant) on day " + (day + 2));
            stage = Stage.DONE;
        }

        private static CellResult.RegionPart part(final String id, final int siteX, final int siteZ)
        {
            return new CellResult.RegionPart(id, id, "cngP", false, siteX, siteZ, 0.7, 1L, 0, 32, new double[6]);
        }

        /** An AI monarchy with a council and 100 emeralds (as {@code PublicOrderGameTests}, without a far capital). */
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
            check(n.gov.council.size() == Council.MINISTRIES.size(), "the council has " + n.gov.council.size() + " members");
            n.treasury.put(Treasury.CURRENCY, FUNDS);
            state.nations.put(AI, n);
            return n;
        }

        /** A simulated town of the faction at chunk ({@code cx}, {@code cz}). */
        private Settlement town(final WorldState state, final String id, final String name, final int cx, final int cz, final int people,
                                final long founded)
        {
            final Settlement s = new Settlement();
            s.id = id;
            s.nation = AI;
            s.name = name;
            s.dimension = dim;
            s.x = (cx << 4) + 8;
            s.z = (cz << 4) + 8;
            s.population = people;
            s.foundedDay = founded;
            s.state = SettlementState.ABSTRACT;
            for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack"))
            {
                s.buildings.add(new BuildingRecord(b, 1));
            }
            ai.settlements.add(s.id);
            state.settlements.put(s.id, s);
            return s;
        }

        private void cleanUp(final NationsService svc)
        {
            OrderService.testStores = null;
            final WorldState state = svc.state();
            state.overhaul.governors.values().removeIf(g -> AI.equals(g.faction));
            state.nations.remove(AI);
            state.relations.values().removeIf(r -> AI.equals(r.a) || AI.equals(r.b));
            state.treaties.removeIf(t -> AI.equals(t.a) || AI.equals(t.b));
            state.ledgers.remove(AI);
            state.capitals.remove(AI);
            state.religion.states.remove(AI);
            for (final Nation other : state.nations.values())
            {
                other.knownBy.remove(AI);
            }
            for (final String sid : List.of(TOWN, AI + "_s"))
            {
                state.settlements.remove(sid);
                state.overhaul.orders.remove(sid);
                state.overhaul.borders.remove(sid);
                state.religion.towns.remove(sid);
            }
            if (ran)
            {
                // Hand the daily run back to the clock (this test ran days that may lie ahead of it).
                state.overhaul.orderDay = orderDay;
            }
            if (nextId >= 0)
            {
                state.nextId = nextId;
            }
            svc.markDirty();
            NationsGameTests.undrive(this);
        }
    }

    /** Spec 10 Phase 3 part 4: an AI council appoints, pays and loses a province governor (design 6.2 and 6.3). */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "colonynations_governor")
    public static void anAiCouncilAppointsPaysAndLosesAProvinceGovernor(final GameTestHelper helper)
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
                throw new GameTestAssertException("governor test at stage " + sc.stage);
            }
        });
    }
}
