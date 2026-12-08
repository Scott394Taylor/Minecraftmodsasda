package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.overhaul.border.OverhaulRecord;
import com.aexm.colonynations.overhaul.order.Allegiance;
import com.aexm.colonynations.overhaul.order.OrderDay;
import com.aexm.colonynations.overhaul.order.OrderRecord;
import com.aexm.colonynations.overhaul.order.PublicOrder;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.sim.Economy;
import com.google.gson.Gson;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Public Order (spec 10 Phase 3 part 3; docs/overhaul/design.md 5.1 to 5.3): the terms and the worked example of 5.1, the
 * daily step, the province mean per faction, the output factor, rebel bands and the rebellion at -100 with its cooldown.
 */
class PublicOrderTest
{
    private static final String DIM = "minecraft:overworld";
    private static final Allegiance.Settings SET = Allegiance.Settings.defaults();

    @AfterEach
    void reset()
    {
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
        st.nations.put(id, n);
        return n;
    }

    /** A town at chunk {@code chunkX}, chunk z 4 (SiteTiersTest's strip: chunks 0..15 are province p1, 16..39 p2). */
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

    /** A record updated on {@code day} with order {@code o} and Allegiance {@code a}. */
    private static OrderRecord rec(final WorldState st, final String id, final double o, final double a, final long day)
    {
        final OrderRecord r = new OrderRecord(a);
        r.order = o;
        r.day = day;
        st.overhaul.orders.put(id, r);
        return r;
    }

    private static RegionRules.Stores stores()
    {
        final RegionStore store = SiteTiersTest.store();
        return dim -> DIM.equals(dim) ? store : null;
    }

    @Test
    void theWorkedExampleOfDesignFiveOne()
    {
        // s1, 30 people: H 6.2, 12 days of food, tau 0.12, 2 guards, Keep the Peace +20, captive ratio 0.1.
        final double s1 = PublicOrder.target(PublicOrder.hap(6.2), PublicOrder.food(Math.min(1, 12 / 10.0)), PublicOrder.tax(0.12),
            PublicOrder.gar(2, 30), 20, 0, PublicOrder.capt(0.1), 0, 0);
        assertEquals(9.6, PublicOrder.hap(6.2), 1e-9);
        assertEquals(10, PublicOrder.food(1.2), 1e-9);
        assertEquals(-12, PublicOrder.tax(0.12), 1e-9);
        assertEquals(2.67, PublicOrder.gar(2, 30), 0.005);
        assertEquals(-8, PublicOrder.capt(0.1), 1e-9);
        assertEquals(22.27, s1, 1e-9);
        // s2, 90 people, taken 10 days ago: H 4.0, 3 days of food, tau 0.15, 6 guards, the decree.
        final OrderRecord taken = new OrderRecord(40);
        taken.captured = 5;
        assertEquals(-20, PublicOrder.conq(taken, 15), 1e-9);
        final double s2 = PublicOrder.target(PublicOrder.hap(4.0), PublicOrder.food(0.3), PublicOrder.tax(0.15), PublicOrder.gar(6, 90), 20,
            PublicOrder.conq(taken, 15), 0, 0, 0);
        assertEquals(-38.33, s2, 1e-9);

        // Both in province p1, same faction: PO = (30 x 22.27 + 90 x -38.33) / 120 = -23.18, output x 0.8841.
        final WorldState st = new WorldState();
        final Nation n = faction(st, "n_own", NationKind.AI);
        town(st, n, "t_one", 2, 30);
        town(st, n, "t_two", 10, 90);
        rec(st, "t_one", s1, 70, 15);
        rec(st, "t_two", s2, 70, 15);
        final Map<String, Double> po = OrderDay.province(st, content(), stores(), SET, 100, 15, new ArrayList<>(), new ArrayList<>());
        assertEquals(Map.of(DIM + "|p1|n_own", -23.18), po);
        assertEquals(-23.18, st.overhaul.orders.get("t_one").po, 1e-9);
        assertEquals(-23.18, st.overhaul.orders.get("t_two").po, 1e-9);
        assertEquals(0.8841, PublicOrder.factor(-23.18), 1e-9);
        assertEquals(0.8841, PublicOrder.outputFactor(st, st.settlement("t_two")), 1e-9);
    }

    @Test
    void theTermsHaveTheirRanges()
    {
        assertEquals(-40, PublicOrder.hap(0), 1e-9);
        assertEquals(40, PublicOrder.hap(12), 1e-9);
        assertEquals(-30, PublicOrder.food(0), 1e-9);
        assertEquals(-50, PublicOrder.tax(0.9), 1e-9);
        assertEquals(20, PublicOrder.gar(10, 10), 1e-9);
        assertEquals(0, PublicOrder.gar(0, 0), 1e-9);
        assertEquals(-30, PublicOrder.capt(0.9), 1e-9);
        assertEquals(-20, PublicOrder.rel(1), 1e-9);
        assertEquals(0, PublicOrder.conq(new OrderRecord(), 5), 1e-9);
        final OrderRecord r = new OrderRecord(40);
        r.captured = 10;
        assertEquals(-30, PublicOrder.conq(r, 10), 1e-9);
        assertEquals(0, PublicOrder.conq(r, 40), 1e-9);
        assertEquals(100, PublicOrder.target(40, 10, 0, 20, 30, 0, 0, 0, 15), 1e-9);
        assertEquals(-100, PublicOrder.target(-40, -30, -50, 0, -20, -60, -30, -20, 0), 1e-9);
        // Food of a REAL colony: mean saturation / 10 (MineColonies' AVERAGE_SATURATION).
        assertEquals(0.5, PublicOrder.saturationShare(5), 1e-9);
        assertEquals(1, PublicOrder.saturationShare(20), 1e-9);
    }

    @Test
    void foodOfASimulatedTownIsItsFoodDaysOverTen()
    {
        final WorldState st = new WorldState();
        final Settlement s = town(st, faction(st, "n_own", NationKind.AI), "t_one", 2, 30);
        final double need = Economy.consumption(s).getOrDefault(Resource.FOOD, 0.0);
        assertTrue(need > 0);
        s.setStock(Resource.FOOD, need * 3);
        assertEquals(0.3, PublicOrder.foodShare(s), 1e-6);
        s.setStock(Resource.FOOD, need * 12);
        assertEquals(1, PublicOrder.foodShare(s), 1e-9);
    }

    @Test
    void orderMovesAFifthOfTheWayAtMostTenADay()
    {
        assertEquals(4.45, PublicOrder.step(0, 22.27), 1e-9);
        assertEquals(-10, PublicOrder.step(0, -100), 1e-9);
        assertEquals(-96, PublicOrder.step(-95, -100), 1e-9);
        assertEquals(100, PublicOrder.step(100, 100), 1e-9);
    }

    @Test
    void outputFallsWithNegativeOrderOnlyAndStopsInARebellion()
    {
        assertEquals(0.5, PublicOrder.factor(-100), 1e-9);
        assertEquals(1, PublicOrder.factor(60), 1e-9);
        final WorldState st = new WorldState();
        final Settlement s = town(st, faction(st, "n_own", NationKind.AI), "t_one", 2, 30);
        assertEquals(1, PublicOrder.outputFactor(st, s), 1e-9);
        final OrderRecord r = rec(st, "t_one", -100, 50, 4);
        r.po = -100;
        st.overhaul.orderDay = 4;
        assertEquals(0.5, PublicOrder.outputFactor(st, s), 1e-9);
        r.rebelUntil = 7;
        assertEquals(0, PublicOrder.outputFactor(st, s), 1e-9);
        st.overhaul.orderDay = 7;
        assertEquals(0.5, PublicOrder.outputFactor(st, s), 1e-9);
        PublicOrder.settings = new PublicOrder.Settings(false, true, true);
        assertEquals(1, PublicOrder.outputFactor(st, s), 1e-9);
    }

    @Test
    void provincesAreCountedPerFactionAndSettlementsWithoutAProvinceStandAlone()
    {
        final WorldState st = new WorldState();
        final Nation a = faction(st, "n_a", NationKind.AI);
        final Nation b = faction(st, "n_b", NationKind.AI);
        town(st, a, "t_a1", 2, 10);
        town(st, a, "t_a2", 20, 10);   // province p2
        town(st, b, "t_b1", 10, 10);   // p1, other faction
        rec(st, "t_a1", 10, 70, 3);
        rec(st, "t_a2", -20, 70, 3);
        rec(st, "t_b1", -40, 70, 3);
        final Map<String, Double> po = OrderDay.province(st, content(), stores(), SET, 50, 3, new ArrayList<>(), new ArrayList<>());
        assertEquals(10, po.get(DIM + "|p1|n_a"), 1e-9);
        assertEquals(-20, po.get(DIM + "|p2|n_a"), 1e-9);
        assertEquals(-40, po.get(DIM + "|p1|n_b"), 1e-9);
        // No region store: each settlement is a province of its own.
        final Map<String, Double> alone = OrderDay.province(st, content(), null, SET, 50, 3, new ArrayList<>(), new ArrayList<>());
        assertEquals(3, alone.size());
        assertEquals(10, alone.get("s|t_a1"), 1e-9);
    }

    @Test
    void bandsComeBelowMinusFiftyAndAnAbstractBandTakesDefenceAndStock()
    {
        assertEquals(0, PublicOrder.bandChance(-50), 1e-9);
        assertEquals(0, PublicOrder.bandChance(20), 1e-9);
        assertEquals(0.2, PublicOrder.bandChance(-70), 1e-9);
        assertEquals(0.5, PublicOrder.bandChance(-100), 1e-9);
        // Find a day the province's draw falls under 0.5 (draws are stable for a key and a day).
        final String key = DIM + "|p1|n_own";
        long day = -1;
        for (long d = 1; d < 200 && day < 0; d++)
        {
            if (PublicOrder.roll(key, d) < 0.2)
            {
                day = d;
            }
        }
        assertTrue(day > 0);
        assertEquals(PublicOrder.roll(key, day), PublicOrder.roll(key, day), 0);
        PublicOrder.settings = new PublicOrder.Settings(true, true, false);
        final WorldState st = new WorldState();
        final Nation n = faction(st, "n_own", NationKind.AI);
        final Settlement cap = town(st, n, "t_cap", 2, 40);
        final Settlement low = town(st, n, "t_low", 10, 40);
        cap.defense = 50;
        low.defense = 50;
        low.setStock(Resource.FOOD, 100);
        rec(st, "t_cap", -60, 80, day);
        rec(st, "t_low", -80, 30, day);
        final List<OrderDay.Event> events = new ArrayList<>();
        final Map<String, Double> po = OrderDay.province(st, content(), stores(), SET, 50, day, events, new ArrayList<>());
        assertEquals(-70, po.get(key), 1e-9);
        assertEquals(1, events.size());
        assertEquals(OrderDay.Kind.BAND, events.get(0).kind());
        assertEquals("t_low", events.get(0).settlement());
        assertTrue(events.get(0).order());
        assertEquals(45, low.defense, 1e-9);
        assertEquals(98, low.stock(Resource.FOOD), 1e-9);
        assertEquals(50, cap.defense, 1e-9);
        // Bands off: nothing.
        PublicOrder.settings = new PublicOrder.Settings(true, false, false);
        final List<OrderDay.Event> none = new ArrayList<>();
        OrderDay.province(st, content(), stores(), SET, 50, day, none, new ArrayList<>());
        assertTrue(none.isEmpty());
    }

    @Test
    void atMinusHundredTheLeastLoyalTownBreaksAwayOncePerCooldown()
    {
        PublicOrder.settings = new PublicOrder.Settings(true, false, true);
        final WorldState st = new WorldState();
        final Nation n = faction(st, "n_own", NationKind.AI);
        town(st, n, "t_cap", 2, 40);
        town(st, n, "t_one", 6, 40);
        town(st, n, "t_two", 10, 40);
        // The capital is the least loyal, but a capital never breaks away: t_two (Allegiance 20) goes.
        rec(st, "t_cap", -100, 10, 5);
        rec(st, "t_one", -100, 50, 5);
        rec(st, "t_two", -100, 20, 5);
        final List<OrderDay.Event> events = new ArrayList<>();
        final List<Factions.Change> changes = new ArrayList<>();
        OrderDay.province(st, content(), stores(), SET, 100, 5, events, changes);
        assertEquals(1, events.size());
        final OrderDay.Event e = events.get(0);
        assertEquals(OrderDay.Kind.FREE_CITY, e.kind());
        assertEquals("t_two", e.settlement());
        assertTrue(e.order());
        final Nation free = st.nation(e.to());
        assertNotNull(free);
        assertTrue(free.minor);
        assertEquals(free.id, st.settlement("t_two").nation);
        assertEquals(0, st.overhaul.orders.get("t_two").order, 1e-9);
        assertEquals(5L, st.overhaul.orderRebellions.get(DIM + "|p1|n_own"));
        // Still at -100 the next day: the province waits out rebellionCooldown (20 days).
        rec(st, "t_cap", -100, 10, 6);
        rec(st, "t_one", -100, 20, 6);
        final List<OrderDay.Event> next = new ArrayList<>();
        OrderDay.province(st, content(), stores(), SET, 101, 6, next, new ArrayList<>());
        assertTrue(next.isEmpty());
        rec(st, "t_cap", -100, 10, 25);
        rec(st, "t_one", -100, 20, 25);
        final List<OrderDay.Event> later = new ArrayList<>();
        OrderDay.province(st, content(), stores(), SET, 120, 25, later, new ArrayList<>());
        assertEquals(1, later.size());
        assertEquals("t_one", later.get(0).settlement());
    }

    @Test
    void aPlayersOwnColonyRebelsInsteadAndAnAiCapitalAloneDoesNothing()
    {
        PublicOrder.settings = new PublicOrder.Settings(true, false, true);
        final WorldState st = new WorldState();
        final Nation p = faction(st, "n_player", NationKind.PLAYER);
        final Settlement home = town(st, p, "t_home", 2, 30);
        home.playerOwned = true;
        home.state = SettlementState.REAL;
        rec(st, "t_home", -100, 40, 8);
        final List<OrderDay.Event> events = new ArrayList<>();
        OrderDay.province(st, content(), stores(), SET, 100, 8, events, new ArrayList<>());
        assertEquals(1, events.size());
        assertEquals(OrderDay.Kind.REBELLION, events.get(0).kind());
        final OrderRecord r = st.overhaul.orders.get("t_home");
        assertEquals(11, r.rebelUntil);
        assertEquals(20, r.allegiance, 1e-9);
        assertEquals("n_player", home.nation);

        final WorldState ai = new WorldState();
        final Nation n = faction(ai, "n_ai", NationKind.AI);
        town(ai, n, "t_cap", 2, 30);
        rec(ai, "t_cap", -100, 30, 8);
        final List<OrderDay.Event> none = new ArrayList<>();
        OrderDay.province(ai, content(), stores(), SET, 100, 8, none, new ArrayList<>());
        assertTrue(none.isEmpty());
        assertTrue(ai.overhaul.orderRebellions.isEmpty());
    }

    @Test
    void theDailyRunMovesOrderWithAllegianceAndOffLeavesItStill()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "n_own", NationKind.AI);
        final Settlement s = town(st, n, "t_one", 2, 30);
        s.morale = 100;
        s.setStock(Resource.FOOD, 1e6);
        final OrderDay.Result r = OrderDay.run(st, content(), stores(), null, SET, 100, 1);
        final PublicOrder.Terms t = r.order().get("t_one");
        assertNotNull(t);
        assertEquals(40, t.hap(), 1e-9);
        assertEquals(10, t.food(), 1e-9);
        final OrderRecord rec = st.overhaul.orders.get("t_one");
        assertEquals(t.target(), rec.orderTarget, 1e-9);
        assertEquals(PublicOrder.step(0, t.target()), rec.order, 1e-9);
        assertEquals(rec.order, rec.po, 1e-9);
        assertEquals(rec.po, r.provinces().get(DIM + "|p1|n_own"), 1e-9);
        PublicOrder.settings = new PublicOrder.Settings(false, true, true);
        final double before = rec.order;
        final OrderDay.Result off = OrderDay.run(st, content(), stores(), null, SET, 101, 2);
        assertTrue(off.order().isEmpty());
        assertEquals(before, rec.order, 1e-9);
    }

    @Test
    void orderAndRebellionDaysSurviveASave()
    {
        final OverhaulRecord rec = new OverhaulRecord();
        final OrderRecord o = new OrderRecord(55);
        o.order = -42.5;
        o.orderTarget = -60;
        o.po = -48.25;
        rec.orders.put("t_one", o);
        rec.orderRebellions.put(DIM + "|p1|n_own", 12L);
        final Gson gson = new Gson();
        final OverhaulRecord back = gson.fromJson(gson.toJson(rec), OverhaulRecord.class);
        back.repair();
        assertEquals(-42.5, back.orders.get("t_one").order, 1e-9);
        assertEquals(-60, back.orders.get("t_one").orderTarget, 1e-9);
        assertEquals(-48.25, back.orders.get("t_one").po, 1e-9);
        assertEquals(12L, back.orderRebellions.get(DIM + "|p1|n_own"));
        // A save from before this part has no order: 0, and an empty rebellion map.
        final OverhaulRecord old = gson.fromJson("{\"version\":1,\"orders\":{\"t\":{\"allegiance\":50}}}", OverhaulRecord.class);
        old.repair();
        assertEquals(0, old.orders.get("t").order, 1e-9);
        assertNotNull(old.orderRebellions);
        // A damaged value is repaired.
        final OrderRecord bad = new OrderRecord(50);
        bad.order = Double.NaN;
        bad.po = -400;
        bad.repair();
        assertEquals(0, bad.order, 1e-9);
        assertEquals(-100, bad.po, 1e-9);
        assertNotEquals(Double.NaN, bad.po);
    }
}
