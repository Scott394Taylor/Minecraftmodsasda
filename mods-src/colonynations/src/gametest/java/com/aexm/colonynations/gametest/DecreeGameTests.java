package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.OverhaulHooks;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.decree.DecreeRecord;
import com.aexm.colonynations.overhaul.decree.Decrees;
import com.aexm.colonynations.overhaul.order.Governors;
import com.aexm.colonynations.overhaul.order.OrderDay;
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
 * Spec 10 Phase 4 part 1, Provincial Decrees (docs/overhaul/design.md 7.1) on a real server: "decrees unlock only with the
 * whole province" (spec section 9). An AI monarchy ("cnd_ai") holds its capital in region A of a two-region province of a
 * region store made for the test ({@link OrderService#testStores}); region B is neutral.
 * <ol>
 *   <li>With region B neutral, Tax Collection is refused (not the whole province). The faction founds a town in region B:
 *       now it may issue, pays the Influence, and both towns get Tax x 1.25 through the hook the Emerald Economy reads.</li>
 *   <li>The next overhaul day (not a council day): the decree stands and the day's Public Order carries its -10.</li>
 *   <li>Region B falls neutral again: the next day the decree ends as lost, and issuing is refused again.</li>
 * </ol>
 * Everything added is removed again. Lines starting {@code [colonynations-test] decrees} tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DecreeGameTests
{
    private static final int X = 900_000;
    private static final int Z = -60_000;
    private static final String AI = "cnd_ai";
    private static final String TOWN = "cnd_b";
    private static final String DECREE = "tax_collection";
    private static final int WAIT = 3;
    private static final double INFLUENCE = 50;

    private DecreeGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        DAY,
        LOST,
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
        RegionStore store;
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
            ColonyNations.LOGGER.info("[colonynations-test] decrees: {}", line);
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
                    case DAY -> day(svc);
                    case LOST -> lost(svc);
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
                ColonyNations.LOGGER.error("[colonynations-test] decrees threw", e);
                failure = e instanceof IllegalStateException ? e.getMessage() : e.toString();
                note("FAILED " + failure);
                stage = Stage.FAILED;
            }
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                cleanUp(svc);
            }
        }

        /** The next overhaul day after {@code after} that is not the faction's council day (no AI issue or appointment). */
        private long quietDay(final long after)
        {
            long d = after + 1;
            while (Ministries.councilDay(ai, d))
            {
                d++;
            }
            return d;
        }

        private void setup(final NationsService svc)
        {
            check(OverhaulConfig.orderSettings().enabled(), "Public Order is off (overhaul.regions, overhaul.allegiance or overhaul.order)");
            check(Decrees.settings.enabled(), "decrees are off (overhaul.decrees)");
            check(OverhaulClock.day() >= 0, "the overhaul clock has not started");
            final WorldState state = svc.state();
            final Content content = svc.content();
            check(content.decrees.containsKey(DECREE), "no decree " + DECREE);
            nextId = state.nextId;
            orderDay = state.overhaul.orderDay;
            dim = level.dimension().location().toString();

            // One cell of 16 x 16 chunks: region A on its west half, region B (the province's capital region) on its east half.
            final int cellX = Math.floorDiv(X >> 4, 16);
            final int cellZ = Math.floorDiv(Z >> 4, 16);
            final int baseX = cellX * 16;
            final int baseZ = cellZ * 16;
            store = new RegionStore(2, 16);
            final int[] parcels = new int[64];
            for (int i = 0; i < parcels.length; i++)
            {
                parcels[i] = (i % 8) < 4 ? 0 : 1;
            }
            store.apply(new CellResult(cellX, cellZ, parcels, List.of(part("cndA", baseX + 3, baseZ + 8), part("cndB", baseX + 12, baseZ + 8)),
                List.of(new CellResult.ProvincePart("cndP", "Decreed Shire", List.of("cndA", "cndB"), "cndB", false))), i -> "temperate");
            OrderService.testStores = d -> dim.equals(d) ? store : null;

            ai = ai(state, content);
            capital = town(state, AI + "_s", "Edict Hall", baseX + 3, baseZ + 8, 10, 1);
            ai.capital = capital.id;
            check(store.region("cndA") != null && store.region("cndB") != null, "the test regions were not made");
            store.region("cndA").settlement = capital.id;
            province = dim + "|cndP|" + AI;
            day = quietDay(Math.max(OverhaulClock.day(), orderDay));

            final Decrees.Owners owners = OrderService.owners(svc);
            final Decrees.Verdict half = Decrees.check(state, content, owners, ai, province, DECREE, day);
            check(half == Decrees.Verdict.NOT_WHOLE, "with region B neutral the verdict is " + half + ", not NOT_WHOLE");
            check(Decrees.issue(state, content, owners, ai, province, DECREE, day).decree() == null, "a decree was issued for half a province");
            check(ai.gov.influence == INFLUENCE, "a refused issue cost Influence: " + ai.gov.influence);
            note("half the province (region B neutral): " + half);

            town = town(state, TOWN, "Edict Market", baseX + 12, baseZ + 8, 8, 2);
            store.region("cndB").settlement = town.id;
            final Decrees.Verdict whole = Decrees.check(state, content, owners, ai, province, DECREE, day);
            check(whole == Decrees.Verdict.OK, "with the whole province the verdict is " + whole);
            final Decrees.Issued is = Decrees.issue(state, content, owners, ai, province, DECREE, day);
            check(is.verdict() == Decrees.Verdict.OK && is.decree() != null, "the issue failed: " + is.verdict());
            OrderService.decreeNews(svc, new Decrees.News(is.decree(), null, is.dismissed()));
            final double paid = INFLUENCE - Decrees.settings.issueInfluence();
            check(Math.abs(ai.gov.influence - paid) < 1e-6, "Influence went " + INFLUENCE + " -> " + ai.gov.influence + ", not " + paid);
            check(state.overhaul.decrees.containsKey(Decrees.key(province, DECREE)), "the decree is not recorded");
            // The towns' province keys, as the daily run sets them before it reads any term.
            Governors.keys(state, OrderService.testStores);
            for (final Settlement s : List.of(capital, town))
            {
                final double f = OverhaulHooks.taxFactor(state, s);
                check(Math.abs(f - 1.25) < 1e-9, s.name + " has the tax factor " + f + ", not 1.25");
            }
            note("the whole province: issued " + DECREE + " on overhaul day " + day + ", Influence " + INFLUENCE + " -> " + ai.gov.influence
                + ", tax x 1.25 in both towns");
            stage = Stage.DAY;
            wait = WAIT;
        }

        private void day(final NationsService svc)
        {
            final WorldState state = svc.state();
            day = quietDay(day);
            ran = true;
            final OrderDay.Result r = OrderService.run(svc, day);
            check(r.decrees().stream().noneMatch(n -> n.end() != null && AI.equals(n.decree().faction)), "the decree ended: " + r.decrees());
            final DecreeRecord d = state.overhaul.decrees.get(Decrees.key(province, DECREE));
            check(d != null && d.terms.getOrDefault(Decrees.ORDER, 0.0) == -10, "the decree's order term is "
                + (d == null ? "gone" : d.terms.get(Decrees.ORDER)));
            for (final Settlement s : List.of(capital, town))
            {
                final PublicOrder.Terms t = r.order().get(s.id);
                check(t != null && t.dec() == -10, s.name + " has the decree order term " + (t == null ? "none" : t.dec()) + ", not -10");
            }
            note("overhaul day " + day + ": the decree stands, Public Order -10 from it in both towns");
            stage = Stage.LOST;
            wait = WAIT;
        }

        private void lost(final NationsService svc)
        {
            final WorldState state = svc.state();
            store.region("cndB").settlement = null;
            day = quietDay(day);
            final OrderDay.Result r = OrderService.run(svc, day);
            final Decrees.News ended = r.decrees().stream().filter(n -> n.end() != null && AI.equals(n.decree().faction)).findFirst().orElse(null);
            check(ended != null && ended.end() == Decrees.End.LOST && DECREE.equals(ended.decree().decree), "no lost end: " + r.decrees());
            check(!state.overhaul.decrees.containsKey(Decrees.key(province, DECREE)), "the decree is still recorded");
            final Decrees.Verdict again = Decrees.check(state, svc.content(), OrderService.owners(svc), ai, province, DECREE, day);
            check(again == Decrees.Verdict.NOT_WHOLE, "after losing region B the verdict is " + again);
            check(OverhaulHooks.taxFactor(state, capital) == 1.0, "the capital keeps tax factor " + OverhaulHooks.taxFactor(state, capital));
            note("region B fell neutral: the decree ended (lost) on overhaul day " + day + ", issuing refused again (" + again + ")");
            stage = Stage.DONE;
        }

        private static CellResult.RegionPart part(final String id, final int siteX, final int siteZ)
        {
            return new CellResult.RegionPart(id, id, "cndP", false, siteX, siteZ, 0.7, 1L, 0, 32, new double[6]);
        }

        /** An AI monarchy with a council, 100 emeralds and {@link #INFLUENCE} Influence (as {@code GovernorGameTests}). */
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
            n.gov.influence = INFLUENCE;
            n.treasury.put(Treasury.CURRENCY, 100.0);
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
            state.overhaul.decrees.values().removeIf(d -> AI.equals(d.faction));
            state.overhaul.decreeCooldowns.keySet().removeIf(k -> k.contains("|" + AI + "#"));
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

    /** Spec 10 Phase 4 part 1: a decree unlocks only with the whole province and ends when part of it is lost (design 7.1). */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "colonynations_decree")
    public static void decreesUnlockOnlyWithTheWholeProvince(final GameTestHelper helper)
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
                throw new GameTestAssertException("decree test at stage " + sc.stage);
            }
        });
    }
}
