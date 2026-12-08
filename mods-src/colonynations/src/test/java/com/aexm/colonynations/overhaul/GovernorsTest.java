package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernorOfficeDef;
import com.aexm.colonynations.economy.EconomyDay;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.overhaul.border.Culture;
import com.aexm.colonynations.overhaul.border.OverhaulRecord;
import com.aexm.colonynations.overhaul.order.Allegiance;
import com.aexm.colonynations.overhaul.order.GovernorRecord;
import com.aexm.colonynations.overhaul.order.Governors;
import com.aexm.colonynations.overhaul.order.OrderDay;
import com.aexm.colonynations.overhaul.order.OrderRecord;
import com.aexm.colonynations.overhaul.order.PublicOrder;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.google.gson.Gson;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Governors (spec 10 Phase 3 part 4; docs/overhaul/design.md 6, 6.1 and 6.2): the offices data, who may govern where, the
 * reach of a province's and a settlement's governor, their effects on Allegiance, order, culture and the council seat,
 * the day (pay, ends) and the AI's appointment on its council day.
 */
class GovernorsTest
{
    private static final String DIM = "minecraft:overworld";
    private static final double EPS = 1e-9;

    @AfterEach
    void reset()
    {
        Governors.settings = Governors.Settings.defaults();
        PublicOrder.settings = PublicOrder.Settings.defaults();
        Allegiance.settings = Allegiance.Settings.defaults();
    }

    private static Content content()
    {
        return TestContent.get();
    }

    private static Nation faction(final WorldState st, final String id, final NationKind kind)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = kind;
        n.culture = content().cultures.keySet().iterator().next();
        n.government = "monarchy";
        n.gov = new GovState();
        n.gov.seed = 42;
        n.gov.council.put(Council.STEWARD, "Ada");
        n.gov.council.put(Council.MARSHAL, "Bors");
        n.gov.council.put(Council.ENVOY, "Cyn");
        st.nations.put(id, n);
        return n;
    }

    /** A town at chunk {@code chunkX}, chunk z 4 (SiteTiersTest's strip: chunks 0..15 province p1 (capital rB), 16..39 p2 (capital rC)). */
    private static Settlement town(final WorldState st, final Nation n, final String id, final int chunkX, final int people)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.dimension = DIM;
        s.x = chunkX * 16 + 8;
        s.z = 72;
        s.population = people;
        s.morale = 50;
        s.state = SettlementState.ABSTRACT;
        s.tier = SettlementTier.VILLAGE;
        s.buildings.add(new BuildingRecord("townhall", 2));
        st.settlements.put(id, s);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    private static RegionRules.Stores stores()
    {
        final RegionStore store = SiteTiersTest.store();
        return dim -> DIM.equals(dim) ? store : null;
    }

    /**
     * Faction a: capital in rA (p1), towns in rB (p1's capital region), rC (p2's capital region) and rD (p2); faction b: its
     * capital outside every region (chunk 60) and a town in rD.
     */
    private static WorldState world()
    {
        final WorldState st = new WorldState();
        final Nation a = faction(st, "a", NationKind.AI);
        town(st, a, "ga_cap", 2, 40);
        town(st, a, "ga_b", 12, 20);
        town(st, a, "ga_c", 20, 30);
        town(st, a, "ga_d", 34, 10);
        final Nation b = faction(st, "b", NationKind.AI);
        town(st, b, "gb_cap", 60, 10);
        town(st, b, "gb_d", 33, 10);
        Governors.keys(st, stores());
        return st;
    }

    private static String province(final WorldState st, final String settlement)
    {
        return Governors.PROVINCE + st.overhaul.orders.get(settlement).province;
    }

    @Test
    void everyGovernmentHasADocumentedOfficeWithTwoSpecialisations()
    {
        final Content c = content();
        assertEquals(c.governments.keySet(), c.governorOffices.keySet());
        for (final GovernorOfficeDef d : c.governorOffices.values())
        {
            assertEquals(2, d.specialisations.size(), d.id);
            for (final String spec : d.specialisations)
            {
                assertNotNull(Governors.Spec.byId(spec), d.id + " " + spec);
            }
            assertFalse(d.sources.isEmpty(), d.id);
        }
        assertEquals("sheriff", c.governorOffices.get("monarchy").office);
        assertEquals("sancakbeyi", c.governorOffices.get("sultanate").office);
        assertTrue(c.governorOffices.get("polis").departure);
        assertTrue(c.governorOffices.get("clan_chiefdom").departure);
        assertTrue(c.governorOffices.get("mining_free_town").departure);
        assertFalse(c.governorOffices.get("pharaonic_throne").departure);
    }

    @Test
    void provinceKeysAndSeatsComeFromTheRegions()
    {
        final WorldState st = world();
        final OrderRecord cap = st.overhaul.orders.get("ga_cap");
        assertEquals(DIM + "|p1|a", cap.province);
        assertTrue(cap.provinceSeat, "the faction capital is a seat");
        assertTrue(st.overhaul.orders.get("ga_b").provinceSeat, "the holder of p1's capital region");
        assertNull(st.overhaul.orders.get("gb_cap").province, "outside every region");
        assertEquals(DIM + "|p2|a", st.overhaul.orders.get("ga_c").province);
        assertTrue(st.overhaul.orders.get("ga_c").provinceSeat, "the holder of the province capital region is a seat");
        assertEquals(DIM + "|p2|b", st.overhaul.orders.get("gb_d").province);
        assertFalse(st.overhaul.orders.get("gb_d").provinceSeat);
        Governors.keys(st, null);
        assertNull(st.overhaul.orders.get("ga_cap").province, "no stores, no province");
    }

    @Test
    void whoMayGovernWhere()
    {
        final WorldState st = world();
        final Nation a = st.nation("a");
        final Nation b = st.nation("b");
        final String p1 = province(st, "ga_cap");
        assertEquals(Governors.Verdict.BAD_SPEC, Governors.appoint(st, a, p1, Council.STEWARD, "Ada", "piety", 1));
        assertEquals(Governors.Verdict.BAD_SEAT, Governors.appoint(st, a, p1, "regent", "Ada", "order", 1));
        assertEquals(Governors.Verdict.SEAT_EMPTY, Governors.appoint(st, a, p1, Council.WORKS, null, "order", 1));
        assertEquals(Governors.Verdict.NOT_HELD, Governors.appoint(st, a, Governors.SETTLEMENT + "gb_d", Council.STEWARD, "Ada", "order", 1));
        assertEquals(Governors.Verdict.NO_SEAT, Governors.appoint(st, b, province(st, "gb_d"), Council.STEWARD, "Ada", "order", 1),
            "b holds part of p2 but not its capital");
        assertEquals(Governors.Verdict.OK, Governors.appoint(st, a, p1, Council.STEWARD, "Ada", "order", 1));
        assertEquals(Governors.Verdict.SEAT_BUSY, Governors.appoint(st, a, province(st, "ga_c"), Council.STEWARD, "Ada", "economy", 1));
        assertEquals(Governors.Verdict.TAKEN, Governors.appoint(st, a, p1, Council.MARSHAL, "Bors", "military", 1));
        assertEquals(Governors.Verdict.OK, Governors.appoint(st, a, Governors.SETTLEMENT + "ga_d", Council.MARSHAL, "Bors", "economy", 1));
        assertEquals(2, Governors.of(st, "a").size());
        assertNull(Governors.dismiss(st, b, p1), "only its own faction dismisses");
        assertNotNull(Governors.dismiss(st, a, p1));
        assertEquals(1, Governors.of(st, "a").size());
        Governors.settings = new Governors.Settings(false, true, 2, 1);
        assertEquals(Governors.Verdict.OFF, Governors.appoint(st, a, p1, Council.STEWARD, "Ada", "order", 1));
    }

    @Test
    void aProvinceGovernorReachesTheWholeProvinceAndASettlementGovernorHalfItsTown()
    {
        final WorldState st = world();
        final Nation a = st.nation("a");
        assertEquals(Governors.Verdict.OK, Governors.appoint(st, a, province(st, "ga_cap"), Council.STEWARD, "Ada", "order", 1));
        assertEquals(Governors.Verdict.OK, Governors.appoint(st, a, Governors.SETTLEMENT + "ga_d", Council.MARSHAL, "Bors", "order", 1));
        assertEquals(1, Governors.share(st, st.settlement("ga_cap"), Governors.Spec.ORDER), EPS);
        assertEquals(1, Governors.share(st, st.settlement("ga_b"), Governors.Spec.ORDER), EPS);
        assertEquals(0, Governors.share(st, st.settlement("ga_b"), Governors.Spec.ECONOMY), EPS);
        assertEquals(0, Governors.share(st, st.settlement("ga_c"), Governors.Spec.ORDER), EPS, "p2 has no province governor");
        assertEquals(0.5, Governors.share(st, st.settlement("ga_d"), Governors.Spec.ORDER), EPS);
        assertEquals(0, Governors.share(st, st.settlement("gb_d"), Governors.Spec.ORDER), EPS, "another faction's town is not reached");
        assertTrue(Governors.governed(st, st.settlement("ga_b")));
        assertFalse(Governors.governed(st, st.settlement("ga_c")));
        assertEquals(1.10, Governors.factor(st, st.settlement("ga_b"), Governors.Spec.ORDER, 0.10), EPS);

        // Allegiance +10 where governed; order +15 from the province's governor, +7.5 from the settlement's.
        final Allegiance.Terms governed = Allegiance.terms(st, st.settlement("ga_b"), stores().store(DIM), Allegiance.Inputs.SIMULATED,
            new OrderRecord(), 1);
        final Allegiance.Terms not = Allegiance.terms(st, st.settlement("ga_c"), stores().store(DIM), Allegiance.Inputs.SIMULATED,
            new OrderRecord(), 1);
        assertEquals(Allegiance.GOVERNOR_TERM, governed.gov(), EPS);
        assertEquals(0, not.gov(), EPS);
        assertEquals(15, PublicOrder.terms(st, content(), st.settlement("ga_b"), Allegiance.Inputs.SIMULATED, new OrderRecord(), 1, 1).gov(), EPS);
        assertEquals(7.5, PublicOrder.terms(st, content(), st.settlement("ga_d"), Allegiance.Inputs.SIMULATED, new OrderRecord(), 1, 1).gov(), EPS);

        // Off: no effect, appointments kept.
        Governors.settings = new Governors.Settings(false, true, 2, 1);
        assertEquals(0, Governors.share(st, st.settlement("ga_b"), Governors.Spec.ORDER), EPS);
        assertFalse(Governors.governed(st, st.settlement("ga_b")));
        assertEquals(2, st.overhaul.governors.size());
    }

    @Test
    void cultureAndFaithGovernorsScaleCulture()
    {
        final Culture.Params p = Culture.Params.defaults();
        // 1 + 2 x 1 (temple levels) + 2 x 1 (core) + 2 (monument) + 2 x (7.4 - 5) / 5 + 3 (capital) = 10.96 (BorderTest).
        final double base = Culture.perDay(p, new Culture.Inputs(2, false, 1, true, 0, 7.4, true, 0, 0));
        assertEquals(10.96, base, EPS);
        assertEquals(base, Culture.perDay(p, new Culture.Inputs(2, false, 1, true, 0, 7.4, true, false)), EPS);
        assertEquals(base * 1.25, Culture.perDay(p, new Culture.Inputs(2, false, 1, true, 0, 7.4, true, 1, 0)), EPS);
        assertEquals(base * 1.125, Culture.perDay(p, new Culture.Inputs(2, false, 1, true, 0, 7.4, true, 0.5, 0)), EPS);
        // Faith: the temples' 2 becomes 3 (x 1.5), half 2.5.
        assertEquals(base + 1, Culture.perDay(p, new Culture.Inputs(2, false, 1, true, 0, 7.4, true, 0, 1)), EPS);
        assertEquals(base + 0.5, Culture.perDay(p, new Culture.Inputs(2, false, 1, true, 0, 7.4, true, 0, 0.5)), EPS);
    }

    @Test
    void aCouncillorAwayGoverningLeavesItsSeatVacant()
    {
        final WorldState st = world();
        final Nation a = st.nation("a");
        Ministries.updateAi(content(), a, 5);
        final double before = a.gov.effectiveness.get(Council.STEWARD);
        assertTrue(before > Council.VACANT);
        assertEquals(Governors.Verdict.OK, Governors.appoint(st, a, province(st, "ga_cap"), Council.STEWARD, "Ada", "order", 1));
        Governors.seatsAway(st, a, 5);
        assertEquals(Council.VACANT, a.gov.effectiveness.get(Council.STEWARD), EPS);
        assertEquals(Ministries.aiEffectiveness(content(), a, Council.MARSHAL, 5), a.gov.effectiveness.get(Council.MARSHAL), 0.005,
            "other seats untouched");
        Governors.seatsAway(st, a, -1);
        Ministries.updateAi(content(), a, 5);
        Governors.seatsAway(st, a, -1);
        assertEquals(before, a.gov.effectiveness.get(Council.STEWARD), EPS, "an unknown Town Hall changes nothing");
    }

    @Test
    void theDayPaysEndsGovernorsAndTheAiAppointsOnItsCouncilDay()
    {
        final WorldState st = world();
        final Nation a = st.nation("a");
        a.treasury.put(Treasury.CURRENCY, 100.0);
        st.nation("b").gov.council.clear();
        EconomyDay.dawn(st, 1);
        // An Order governor where the province's order is below 0 (monarchy's office supports Economy and Order).
        st.overhaul.orders.get("ga_c").po = -30;
        st.overhaul.orders.get("ga_d").po = -30;
        long day = 1;
        while (!Ministries.councilDay(a, day))
        {
            day++;
        }
        final List<Governors.News> first = Governors.day(st, content(), null, 1, day);
        assertEquals(1, first.size());
        final GovernorRecord g = first.get(0).governor();
        assertNull(first.get(0).end());
        assertEquals(province(st, "ga_c"), g.target, "the province with the lowest order");
        assertEquals("order", g.spec);
        assertEquals(day, g.since);
        assertTrue(Council.MINISTRIES.contains(g.seat));
        assertEquals(a.gov.council.get(g.seat), g.name);
        // The most skilled councillor of the three.
        for (final String m : a.gov.council.keySet())
        {
            assertTrue(Governors.skill(content(), a, g.seat, g.name) >= Governors.skill(content(), a, m, a.gov.council.get(m)) - EPS);
        }

        // The next day it is paid 1 emerald; the AI appoints only on council days.
        final double funds = a.treasury.get(Treasury.CURRENCY);
        assertTrue(Governors.day(st, content(), null, 2, day + 1).isEmpty());
        assertEquals(funds - 1, a.treasury.get(Treasury.CURRENCY), 1e-6);
        assertEquals(day + 1, g.paid);
        Governors.day(st, content(), null, 2, day + 1);
        assertEquals(funds - 1, a.treasury.get(Treasury.CURRENCY), 1e-6, "paid once a day");

        // Next council day: the second governor goes to p1 with the economy (its order is not below 0).
        final GovernorRecord second = Governors.day(st, content(), null, 3, day + 10).get(0).governor();
        assertEquals(province(st, "ga_cap"), second.target);
        assertEquals("economy", second.spec);
        assertTrue(Governors.day(st, content(), null, 4, day + 20).isEmpty(), "at most aiMax 2");

        // The seat empties: the governorship ends; the province is lost (both its seats in ruins): it ends too.
        a.gov.council.remove(g.seat);
        st.settlement("ga_cap").state = SettlementState.RUIN;
        st.settlement("ga_b").state = SettlementState.RUIN;
        Governors.keys(st, stores());
        final List<Governors.News> ends = Governors.day(st, content(), null, 5, day + 21);
        assertEquals(2, ends.size());
        assertEquals(Governors.End.LOST, ends.get(0).end());
        assertEquals(Governors.End.VACANT, ends.get(1).end());
        assertTrue(st.overhaul.governors.isEmpty());
    }

    @Test
    void orderDayRunsGovernorsFirstSoTheirTermsCountTheSameDay()
    {
        final WorldState st = world();
        final Nation a = st.nation("a");
        st.nation("b").gov.council.clear();
        long day = 1;
        while (!Ministries.councilDay(a, day))
        {
            day++;
        }
        final OrderDay.Result r = OrderDay.run(st, content(), stores(), null, Allegiance.Settings.defaults(), 1, day);
        assertEquals(1, r.governors().size());
        final String target = r.governors().get(0).governor().target;
        for (final String id : List.of("ga_cap", "ga_b", "ga_c", "ga_d"))
        {
            final boolean reached = target.equals(province(st, id));
            assertEquals(reached ? Allegiance.GOVERNOR_TERM : 0, r.terms().get(id).gov(), EPS, id);
        }
        assertTrue(OrderDay.run(st, content(), stores(), null, Allegiance.Settings.defaults(), 1, day).governors().isEmpty(),
            "a day run twice appoints once");
    }

    @Test
    void governorsSurviveASaveAndBrokenOnesAreDropped()
    {
        final WorldState st = world();
        assertEquals(Governors.Verdict.OK, Governors.appoint(st, st.nation("a"), province(st, "ga_cap"), Council.STEWARD, "Ada", "faith", 3));
        final GovernorRecord broken = new GovernorRecord();
        broken.faction = "a";
        broken.target = "settlement:x";
        broken.seat = Council.MARSHAL;
        broken.spec = "piety";
        st.overhaul.governors.put(broken.target, broken);
        final Gson gson = new Gson();
        final OverhaulRecord back = gson.fromJson(gson.toJson(st.overhaul), OverhaulRecord.class);
        back.repair();
        assertEquals(1, back.governors.size());
        final GovernorRecord g = back.governors.get(province(st, "ga_cap"));
        assertEquals("faith", g.spec);
        assertEquals("Ada", g.name);
        assertEquals(3, g.since);
        assertEquals(DIM + "|p1|a", back.orders.get("ga_cap").province);
    }
}
