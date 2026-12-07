package com.aexm.colonynations.capital;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Capitals Phase 5 part 1 (docs/capitals/design.md 7, 15.13): the core buildings' day. */
class CoreDayTest
{
    private static final Content C = TestContent.get();
    private static final CoreBuildings.Settings SET = CoreBuildings.Settings.defaults();
    private static final CoreDay.Inputs ECONOMY = new CoreDay.Inputs(Set.of(), true, 7);

    @AfterEach
    void reset()
    {
        Capitals.reset();
    }

    private static Nation faction(final WorldState st, final String id, final String government, final String goal)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = NationKind.AI;
        n.government = government;
        n.goal = goal;
        n.gov = new GovState();
        st.nations.put(id, n);
        return n;
    }

    private static Settlement town(final WorldState st, final Nation n, final String id)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.population = 40;
        s.state = SettlementState.ABSTRACT;
        st.settlements.put(id, s);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    private static List<CoreDay.Change> day(final WorldState st, final long day, final CoreDay.Inputs in)
    {
        st.day = day;
        st.nations.values().forEach(n -> n.gov.capital.clear());
        return CoreDay.run(st, C, day, SET, in);
    }

    @Test
    void anAiFactionBuildsItsBestTypeEveryReviewThenRaisesThem()
    {
        final WorldState st = new WorldState();
        final Nation venice = faction(st, "venice", "merchant_republic", "maritime_commerce");
        town(st, venice, "rialto");
        Treasury.income(st, venice, 500, 0, Category.ADMIN);
        final String best = CoreDay.scores(st, C, venice, 0).get(0).type();
        final double before = Treasury.funds(st, venice, 0);
        final List<CoreDay.Change> first = day(st, 0, ECONOMY);
        assertEquals(1, first.size());
        assertEquals(new CoreDay.Change("venice", "rialto", best, 0, CoreDay.BUILT), first.get(0));
        final CapitalRecord rec = st.capitals.get("venice");
        final CapitalRecord.Core c = rec.core.get(0);
        assertEquals(CoreBuildings.SLOT, c.use);
        assertEquals(1.0, c.k, 1e-9);
        // fee 1 x f and the first day's upkeep u x 1 are paid
        final double fee = C.coreBuildings.get(best).fee;
        final double upkeep = C.coreBuildings.get(best).upkeep;
        assertEquals(before - fee - upkeep, Treasury.funds(st, venice, 0), 1e-6);
        // no review before day 10; three buildings by day 20, then raises
        assertTrue(day(st, 5, ECONOMY).isEmpty());
        assertEquals(CoreDay.BUILT, day(st, 10, ECONOMY).get(0).action());
        assertEquals(CoreDay.BUILT, day(st, 20, ECONOMY).get(0).action());
        assertEquals(3, rec.core.size());
        assertEquals(3, rec.core.stream().map(x -> x.type).distinct().count());
        final List<CoreDay.Change> raise = day(st, 30, ECONOMY);
        assertEquals(CoreDay.UPGRADED, raise.get(0).action());
        assertEquals(0, raise.get(0).slot());
        assertEquals(2, rec.core.get(0).level);
        assertEquals(2.0, rec.core.get(0).k, 1e-9);
        // the faction effects are in GovState.capital, the town ones are not
        final Map<String, Double> all = CoreDay.effects(st, C, "venice");
        for (final Map.Entry<String, Double> e : all.entrySet())
        {
            final boolean town = CoreBuildings.TOWN.contains(e.getKey()) || e.getKey().startsWith("out.");
            assertEquals(!town, venice.gov.capital.containsKey(e.getKey()), e.getKey());
        }
        // design 7.6: the pillar input of the first building = p x k
        assertEquals(C.coreBuildings.get(best).power * 2, CoreDay.pillar(st, C, "venice", best), 1e-9);
    }

    @Test
    void anUnpaidAiFactionsBuildingsWorkAtZero()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "kingdom", "monarchy", "homeland_defense");
        final Settlement london = town(st, n, "london");
        // an empty purse that has not refilled today
        london.purse = 0;
        london.purseDay = 2;
        final CapitalRecord rec = st.capitals.computeIfAbsent("kingdom", k -> new CapitalRecord());
        rec.coreReview = 0;
        CoreBuildings.build(rec, "london", "ritual_site", 3, 0);
        rec.core.get(0).use = "";
        // monarchy does not unlock the ritual site: disabled, nobody pays, k 0
        day(st, 1, ECONOMY);
        assertEquals(CoreBuildings.DISABLED, rec.core.get(0).use);
        assertEquals(0.0, rec.core.get(0).k, 1e-9);
        rec.core.clear();
        CoreBuildings.build(rec, "london", "garrison", 3, 0);
        // no emeralds: the upkeep is not paid in full, so k = 0 today
        day(st, 2, ECONOMY);
        assertEquals(CoreBuildings.SLOT, rec.core.get(0).use);
        assertEquals(0.0, rec.core.get(0).k, 1e-9);
        assertFalse(n.gov.capital.containsKey("warStrength"));
        // with emeralds the next day it works; with the economy off nothing is charged and it works
        Treasury.income(st, n, 10, 3, Category.ADMIN);
        day(st, 3, ECONOMY);
        assertEquals(1.0, rec.core.get(0).k, 1e-9);
        assertEquals(0.04, n.gov.capital.get("warStrength"), 1e-9);
        day(st, 4, new CoreDay.Inputs(Set.of(), false, 7));
        assertEquals(1.0, rec.core.get(0).k, 1e-9);
    }

    /** Design 7.7 and 4.5: held by a captor that unlocks the type, disabled otherwise, idle in a former capital. */
    @Test
    void aCapturedBuildingIsHeldOrDisabledAndAMovedCapitalLeavesItIdle()
    {
        final WorldState st = new WorldState();
        final Nation a = faction(st, "a", "monarchy", "homeland_defense");
        final Nation b = faction(st, "b", "sultanate", "hegemony");
        final Nation p = faction(st, "p", "polis", "civic_prestige");
        final Settlement capA = town(st, a, "capA");
        final Settlement other = town(st, a, "otherA");
        town(st, b, "capB");
        town(st, p, "capP");
        final CapitalRecord rec = st.capitals.computeIfAbsent("a", k -> new CapitalRecord());
        rec.coreReview = 0;
        // the other two build nothing of their own in this test
        st.capitals.computeIfAbsent("b", k -> new CapitalRecord()).coreReview = 1000;
        st.capitals.computeIfAbsent("p", k -> new CapitalRecord()).coreReview = 1000;
        CoreBuildings.build(rec, "capA", "garrison", 3, 0);
        final CoreDay.Inputs free = new CoreDay.Inputs(Set.of(), false, 7);
        day(st, 1, free);
        assertEquals("a", rec.core.get(0).usedBy);
        // the capital moves: the building stays and idles, its slot is free in the new capital
        a.capital = "otherA";
        day(st, 2, free);
        assertEquals(CoreBuildings.IDLE, rec.core.get(0).use);
        assertNull(rec.core.get(0).usedBy);
        assertEquals(0, CoreBuildings.freeSlot(rec, "otherA", 3, 2));
        // ceded to the sultanate, which unlocks a garrison: held
        a.capital = "otherA";
        capA.nation = "b";
        final List<CoreDay.Change> held = day(st, 3, free);
        assertEquals(CoreBuildings.HELD, rec.core.get(0).use);
        assertEquals("b", rec.core.get(0).usedBy);
        assertEquals(CoreDay.HELD, held.get(0).action());
        assertEquals(0.04, b.gov.capital.get("warStrength"), 1e-9);
        // then to the polis, which does not: disabled, nobody gains
        capA.nation = "p";
        day(st, 4, free);
        assertEquals(CoreBuildings.DISABLED, rec.core.get(0).use);
        assertFalse(p.gov.capital.containsKey("warStrength"));
        assertFalse(b.gov.capital.containsKey("warStrength"));
    }

    /** Design 7.3: outputs, defence and the calendar go to the simulated town the building stands in. */
    @Test
    void townEffectsReachTheSimulatedTown()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "inca", "sapa_empire", "mineral_wealth");
        final Settlement cuzco = town(st, n, "cuzco");
        final CapitalRecord rec = st.capitals.computeIfAbsent("inca", k -> new CapitalRecord());
        rec.coreReview = 0;
        CoreBuildings.build(rec, "cuzco", "great_mine", 3, 0).level = 2;
        day(st, 1, new CoreDay.Inputs(Set.of(), false, 7));
        final Map<String, Double> town = CoreDay.town(st, C, "cuzco");
        assertEquals(8.0, town.get("out.ore"), 1e-9);
        final double ore = cuzco.stock(Resource.ORE);
        com.aexm.colonynations.sim.WorldSim.coreDay(cuzco, C, null, town);
        assertEquals(ore + 8.0, cuzco.stock(Resource.ORE), 1e-9);
        assertTrue(CoreDay.town(st, C, "elsewhere").isEmpty());
        // a Great Temple at work is a pilgrimage destination of its user, weight 2
        CoreBuildings.build(rec, "cuzco", "great_temple", 3, 1);
        day(st, 2, new CoreDay.Inputs(Set.of(), false, 7));
        assertEquals(List.of(new com.aexm.colonynations.religion.Pilgrimages.Destination("cuzco", "inca", 2)), CoreDay.greatTemples(st));
    }
}
