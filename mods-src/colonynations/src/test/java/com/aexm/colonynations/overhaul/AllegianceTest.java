package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.capital.CapitalKit;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.AiSites;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.overhaul.border.OverhaulRecord;
import com.aexm.colonynations.overhaul.order.Allegiance;
import com.aexm.colonynations.overhaul.order.FreeCities;
import com.aexm.colonynations.overhaul.order.MinorFactions;
import com.aexm.colonynations.overhaul.order.MinorRecord;
import com.aexm.colonynations.overhaul.order.OrderDay;
import com.aexm.colonynations.overhaul.order.OrderRecord;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Allegiance and Free Cities (spec 10 Phase 3 part 2; docs/overhaul/design.md 4.1 to 4.3): the formula and its worked
 * example, the capital's floor, a collapse into a Free City, a player's colony rebelling instead, the join rule, the
 * minor-faction checks of other modules and the save.
 */
class AllegianceTest
{
    private static final String DIM = "minecraft:overworld";
    private static final Allegiance.Settings SET = Allegiance.Settings.defaults();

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
        st.nations.put(id, n);
        return n;
    }

    private static Settlement town(final WorldState st, final Nation n, final String id, final int x, final int z, final int people)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.dimension = DIM;
        s.x = x;
        s.z = z;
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

    @Test
    void theWorkedExampleOfDesignFourOne()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "n_own", NationKind.AI);
        final Nation f = faction(st, "n_far", NationKind.AI);
        town(st, n, "t_capital", 640, 0, 80);           // 40 chunks east
        town(st, n, "t_village", 0, 384, 20);           // 24 chunks south
        final Settlement s = town(st, n, "t_minor", 0, 0, 30);
        town(st, f, "t_foreign", -320, 0, 120);         // 20 chunks west
        s.connectivity = 70;
        final ReligionRecord.State rs = new ReligionRecord.State();
        rs.religion = "faith_a";
        st.religion.states.put(n.id, rs);
        final ReligionRecord.Town rt = new ReligionRecord.Town();
        rt.counts.put("faith_a", 24);
        rt.counts.put("faith_b", 6);
        st.religion.towns.put(s.id, rt);

        final Allegiance.Terms t = Allegiance.terms(st, s, null, new Allegiance.Inputs(6.2, 2, false), new OrderRecord(), 10);
        assertFalse(t.capital());
        assertEquals(4.63, t.same(), 1e-9);
        assertEquals(8.75, t.cap(), 1e-9);
        assertEquals(0, t.gov(), 1e-9);
        assertEquals(2.4, t.hap(), 1e-9);
        assertEquals(4, t.gar(), 1e-9);
        assertEquals(6, t.rel(), 1e-9);
        assertEquals(3.5, t.conn(), 1e-9);
        assertEquals(8.0, t.foreign(), 1e-9);
        assertEquals(0, t.conq(), 1e-9);
        assertEquals(71.28, t.target(), 1e-9);
        assertEquals(57.44, Allegiance.step(55, t.target(), false), 1e-9);
        // The step is limited to 4 a day either way.
        assertEquals(74, Allegiance.step(70, 100, false), 1e-9);
        assertEquals(26, Allegiance.step(30, 0, false), 1e-9);
    }

    @Test
    void theApiReadsAllegianceAndPublicOrder()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "n_own", NationKind.AI);
        final Nation f = faction(st, "n_far", NationKind.AI);
        town(st, n, "t_capital", 640, 0, 80);
        final Settlement s = town(st, n, "t_minor", 0, 0, 30);
        town(st, f, "t_foreign", -320, 0, 120);         // 20 chunks west

        // Before its first day: the starting Allegiance, no target, no order yet.
        com.aexm.colonynations.api.OverhaulOrders.AllegianceInfo a = com.aexm.colonynations.api.OverhaulOrders.allegiance(st, s.id).orElseThrow();
        assertEquals(Allegiance.START, a.allegiance(), 1e-9);
        assertEquals(-1, a.target(), 1e-9);
        assertEquals("n_own", a.factionId());
        assertEquals(Allegiance.pressureByFaction(st, s), a.pressure());
        assertTrue(a.pressure().containsKey("n_far"), a.pressure().toString());
        assertFalse(a.pressure().containsKey("n_own"));
        assertTrue(com.aexm.colonynations.api.OverhaulOrders.publicOrder(st, s.id).isEmpty());

        OrderDay.run(st, content(), null, null, SET, 7, 5);
        final OrderRecord rec = st.overhaul.orders.get(s.id);
        a = com.aexm.colonynations.api.OverhaulOrders.allegiance(st, s.id).orElseThrow();
        assertEquals(rec.allegiance, a.allegiance(), 1e-9);
        assertEquals(rec.target, a.target(), 1e-9);
        final com.aexm.colonynations.api.OverhaulOrders.OrderInfo o = com.aexm.colonynations.api.OverhaulOrders.publicOrder(st, s.id).orElseThrow();
        assertEquals(rec.order, o.order(), 1e-9);
        assertEquals(rec.orderTarget, o.target(), 1e-9);
        assertEquals(rec.po, o.provincePublicOrder(), 1e-9);
        assertNull(o.provinceKey(), "no region store: no province");
        assertEquals(com.aexm.colonynations.overhaul.order.PublicOrder.outputFactor(st, s), o.outputFactor(), 1e-9);

        // Unknown settlement, no world, or the rule off: empty.
        assertTrue(com.aexm.colonynations.api.OverhaulOrders.allegiance(st, "t_nowhere").isEmpty());
        assertTrue(com.aexm.colonynations.api.OverhaulOrders.allegiance(null, s.id).isEmpty());
        final Allegiance.Settings before = Allegiance.settings;
        try
        {
            Allegiance.settings = new Allegiance.Settings(false, false, 20, 3, 20);
            assertTrue(com.aexm.colonynations.api.OverhaulOrders.allegiance(st, s.id).isEmpty());
        }
        finally
        {
            Allegiance.settings = before;
        }
    }

    @Test
    void theCapitalSkipsItsOwnTermsAndNeverFallsBelowThirty()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "n_own", NationKind.AI);
        final Settlement cap = town(st, n, "t_capital", 0, 0, 80);
        town(st, n, "t_village", 160, 0, 40);
        final Allegiance.Terms t = Allegiance.terms(st, cap, null, Allegiance.Inputs.SIMULATED, new OrderRecord(), 1);
        assertTrue(t.capital());
        assertEquals(0, t.same(), 1e-9);
        assertEquals(0, t.cap(), 1e-9);
        assertEquals(30, Allegiance.step(31, 0, true), 1e-9);
        assertEquals(30, Allegiance.step(10, 0, true), 1e-9);
    }

    @Test
    void aCaptureStartsAtFortyAndWeighsLessEachDayForThirtyDays()
    {
        final WorldState st = new WorldState();
        OrderDay.captured(st, "t_taken", 10);
        final OrderRecord r = st.overhaul.orders.get("t_taken");
        assertEquals(40, r.allegiance, 1e-9);
        assertEquals(25, Allegiance.conquest(r, 10), 1e-9);
        assertEquals(16.666, Allegiance.conquest(r, 20), 1e-3);
        assertEquals(0, Allegiance.conquest(r, 40), 1e-9);
        assertEquals(0, Allegiance.conquest(new OrderRecord(), 40), 1e-9);
    }

    /** A far, unhappy, cut-off town with a large foreign city next door and a fresh capture: A* is 0. */
    private static Settlement doomed(final WorldState st, final Nation n, final String id, final int x)
    {
        final Settlement s = town(st, n, id, x, 0, 30);
        s.morale = 0;
        s.cutOff = true;
        final Nation enemy = st.nations.containsKey("n_enemy") ? st.nation("n_enemy") : faction(st, "n_enemy", NationKind.AI);
        town(st, enemy, "t_enemy_" + id, x + 32, 0, 400);
        return s;
    }

    @Test
    void anAiTownAtZeroBecomesAFreeCity()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "n_own", NationKind.AI);
        n.knownBy.add("player-uuid");
        n.insight.put("player-uuid", 1);
        town(st, n, "t_capital", 0, 0, 80);
        final Settlement s = doomed(st, n, "t_rebel", 4000);
        s.leaderName = "Aldo";
        final OrderRecord rec = new OrderRecord(0);
        rec.captured = 5;
        st.overhaul.orders.put(s.id, rec);

        final OrderDay.Result r = OrderDay.run(st, content(), null, null, SET, 7, 5);
        assertEquals(1, r.events().size(), r.events().toString());
        final OrderDay.Event e = r.events().get(0);
        assertEquals(OrderDay.Kind.FREE_CITY, e.kind());
        final Nation free = st.nation(s.nation);
        assertNotEquals("n_own", s.nation);
        assertEquals(e.to(), free.id);
        assertTrue(free.minor);
        assertTrue(free.isAi());
        assertEquals(s.id, free.capital);
        assertEquals(n.culture, free.culture);
        assertEquals("Aldo", free.leaderName);
        assertTrue(MinorFactions.governments(content()).contains(free.government), free.government);
        assertNotNull(free.gov);
        assertTrue(free.settlements.contains(s.id));
        assertFalse(n.settlements.contains(s.id));
        assertEquals(60, st.overhaul.orders.get(s.id).allegiance, 1e-9);
        final MinorRecord m = st.overhaul.minors.get(free.id);
        assertNotNull(m);
        assertEquals("n_own", m.fromNation);
        assertEquals(5, m.formedDay);
        assertTrue(n.history.stream().anyMatch(h -> FactionEvent.FREE_CITY.equals(h.type)));
        assertTrue(r.changes().stream().anyMatch(c -> c.type() == Factions.Type.FOUNDED && c.faction().equals(free.id)));
        // Those who knew the old faction know the new one; the old faction and the Free City have met.
        assertTrue(free.knownBy.contains("player-uuid"));
        assertTrue(free.knownBy.contains("n_own") && n.knownBy.contains(free.id));
        // The capital stays at 30 or more and never breaks away.
        assertTrue(st.overhaul.orders.get("t_capital").allegiance >= 30);
        assertEquals("n_own", st.settlement("t_capital").nation);
    }

    @Test
    void aPlayersOwnColonyRebelsInsteadOnceInTwentyDays()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "n_player", NationKind.PLAYER);
        town(st, n, "t_home", 0, 0, 30).playerOwned = true;
        final Settlement s = doomed(st, n, "t_second", 4000);
        s.playerOwned = true;
        st.overhaul.orders.put(s.id, new OrderRecord(0));

        final OrderDay.Result r = OrderDay.run(st, content(), null, null, SET, 1, 3);
        assertEquals(1, r.events().size());
        assertEquals(OrderDay.Kind.REBELLION, r.events().get(0).kind());
        assertEquals("n_player", s.nation);
        assertTrue(OrderDay.rebelling(st, s.id, 3));
        assertTrue(OrderDay.rebelling(st, s.id, 5));
        assertFalse(OrderDay.rebelling(st, s.id, 6));
        assertTrue(OrderDay.run(st, content(), null, null, SET, 2, 4).events().isEmpty(), "the cooldown holds");
        // playerFreeCities on: a settlement the faction's FakePlayer holds (a simulated one here) may leave instead; one of
        // the player's own colonies (a REAL colony the server finds owned by the player's account) never does.
        final Allegiance.Settings free = new Allegiance.Settings(true, true, 20, 3, 20);
        assertTrue(FreeCities.mayBreakAway(st, s, free));
        assertFalse(FreeCities.mayBreakAway(st, s, SET));
        s.state = com.aexm.colonynations.settlement.SettlementState.REAL;
        assertFalse(FreeCities.mayBreakAway(st, s, free), "a REAL colony counts as the player's own unless the server says otherwise");
        FreeCities.factionHeld = x -> true;
        try
        {
            assertTrue(FreeCities.mayBreakAway(st, s, free));
        }
        finally
        {
            FreeCities.factionHeld = FreeCities::simulated;
        }
    }

    @Test
    void aFreeCityJoinsTheAiFactionPressingHardestAfterTwentyDays()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "n_own", NationKind.AI);
        town(st, n, "t_capital", 0, 0, 80);
        final Settlement s = doomed(st, n, "t_rebel", 4000);
        st.overhaul.orders.put(s.id, new OrderRecord(0));
        OrderDay.run(st, content(), null, null, SET, 1, 1);
        final Nation free = st.nation(s.nation);
        assertTrue(free.minor);
        // n_enemy's city of 400 people two chunks away presses with 0.15 x 400 / 1.125 = 53.33 and nobody else does.
        assertEquals("n_enemy", FreeCities.candidate(st, s));
        // Running a day again (a GameTest, a restart) counts it once.
        assertEquals(1, st.overhaul.minors.get(free.id).joinDays);
        OrderDay.run(st, content(), null, null, SET, 1, 1);
        assertEquals(1, st.overhaul.minors.get(free.id).joinDays);
        long day = 2;
        while (st.overhaul.minors.containsKey(free.id) && day < 40)
        {
            OrderDay.run(st, content(), null, null, SET, day, day);
            day++;
        }
        assertEquals("n_enemy", s.nation);
        assertTrue(free.ended(), "the Free City's minor faction ends when its only town joins");
        assertEquals(20, day - 1, "joined on day 20, the 20th day in a row (it formed on day 1)");
        assertEquals(Allegiance.START, st.overhaul.orders.get(s.id).allegiance, 1e-9);

        // A player's faction pressing hardest never takes a Free City in this way (D-V41).
        final WorldState st2 = new WorldState();
        final Nation own = faction(st2, "n_own", NationKind.AI);
        town(st2, own, "t_capital", 0, 0, 80);
        final Settlement s2 = town(st2, own, "t_rebel", 4000, 0, 30);
        s2.morale = 0;
        s2.cutOff = true;
        final Nation player = faction(st2, "n_player", NationKind.PLAYER);
        town(st2, player, "t_player", 4032, 0, 400);
        st2.overhaul.orders.put(s2.id, new OrderRecord(0));
        OrderDay.run(st2, content(), null, null, SET, 1, 1);
        assertTrue(st2.nation(s2.nation).minor);
        for (long d = 2; d < 40; d++)
        {
            OrderDay.run(st2, content(), null, null, SET, d, d);
        }
        assertTrue(st2.nation(s2.nation).minor);
        assertEquals("n_player", st2.overhaul.minors.get(s2.nation).joinCandidate);
    }

    @Test
    void minorFactionsFoundNothingAndTakeNoCapitalKit()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "n_free", NationKind.AI);
        n.minor = true;
        final Settlement s = town(st, n, "t_free", 0, 0, 30);
        assertFalse(CapitalKit.applies(s, n));
        n.minor = false;
        assertEquals(CapitalKit.enabled, CapitalKit.applies(s, n));
        n.minor = true;
        assertEquals(AiSites.Skip.MINOR, AiSites.gate(st, content(), n, Outposts.Settings.defaults(), 1));
        // Outposts have no Allegiance (05 keeps its own rules).
        final Settlement o = town(st, n, "t_outpost", 320, 0, 3);
        o.kind = "outpost";
        o.role = "outpost";
        assertFalse(OrderDay.counts(st, o));
        assertTrue(OrderDay.counts(st, s));
    }

    @Test
    void ordersAndMinorFactionsSurviveASaveRoundTrip()
    {
        final OverhaulRecord rec = new OverhaulRecord();
        final OrderRecord o = new OrderRecord(57.44);
        o.target = 71.28;
        o.captured = 3;
        rec.orders.put("t_a", o);
        rec.orders.put("t_bad", null);
        final MinorRecord m = new MinorRecord(null, "t_a", "n_old", 4);
        m.joinCandidate = "n_x";
        m.joinDays = 7;
        rec.minors.put("n_free", m);
        rec.orderDay = 9;
        final Gson gson = new Gson();
        final OverhaulRecord back = gson.fromJson(gson.toJson(rec), OverhaulRecord.class);
        back.repair();
        assertNull(back.orders.get("t_bad"));
        assertEquals(57.44, back.orders.get("t_a").allegiance, 1e-9);
        assertEquals(3, back.orders.get("t_a").captured);
        assertEquals("n_free", back.minors.get("n_free").nation);
        assertEquals(7, back.minors.get("n_free").joinDays);
        assertEquals(9, back.orderDay);
        // An older save without the fields.
        final OverhaulRecord old = gson.fromJson("{\"version\":1}", OverhaulRecord.class);
        old.repair();
        assertTrue(old.orders.isEmpty() && old.minors.isEmpty());
        assertEquals(-1, old.orderDay);
        final Nation n = gson.fromJson("{\"id\":\"n1\",\"kind\":\"AI\"}", Nation.class);
        assertFalse(n.minor);
    }
}
