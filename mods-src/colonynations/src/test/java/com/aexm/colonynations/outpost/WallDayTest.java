package com.aexm.colonynations.outpost;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.wall.WallBuild;
import com.aexm.colonynations.outpost.wall.WallPlan;
import com.aexm.colonynations.outpost.wall.WallPlanner;
import com.aexm.colonynations.outpost.wall.WallPlannerTest;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.sim.WorldSim;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** An AI outpost raises, builds and rates its wall day by day (docs/outposts/design.md 7.6 to 7.8; Phase 2b part 2). */
public class WallDayTest
{
    private static final Content CONTENT = TestContent.get();

    private static Nation faction(final WorldState st, final NationKind kind, final double funds)
    {
        final Nation n = new Nation();
        n.id = "f1";
        n.name = "f1";
        n.kind = kind;
        n.culture = "valeborn";
        n.government = "monarchy";
        st.nations.put(n.id, n);
        if (funds > 0)
        {
            Treasury.income(st, n, funds, 0, Category.ADMIN);
        }
        return n;
    }

    private static Settlement settlement(final WorldState st, final Nation n, final String id, final int people)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.dimension = "minecraft:overworld";
        s.state = SettlementState.ABSTRACT;
        s.tier = SettlementTier.VILLAGE;
        s.population = people;
        s.buildings.add(new BuildingRecord("townhall", 2));
        s.setStock(Resource.FOOD, 200);
        st.settlements.put(id, s);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    /** Parent s1 (wood 100, stone 400) and outpost o1 (wood 30, stone 20) with design 7.5's plan. */
    private static OutpostRecord outpost(final WorldState st, final Nation n, final String purpose)
    {
        final Settlement parent = settlement(st, n, "s1", 20);
        parent.setStock(Resource.WOOD, 100);
        parent.setStock(Resource.STONE, 400);
        final Settlement o = settlement(st, n, "o1", 3);
        o.kind = Outposts.KIND;
        o.role = Outposts.ROLE;
        o.tier = SettlementTier.HAMLET;
        o.buildings.clear();
        o.buildings.add(new BuildingRecord("townhall", 1));
        o.setStock(Resource.WOOD, 30);
        o.setStock(Resource.STONE, 20);
        o.morale = 80;
        final OutpostRecord r = new OutpostRecord();
        r.parent = "s1";
        r.purpose = purpose;
        r.wall = plan();
        st.outposts.put("o1", r);
        n.capital = "none"; // no capital purse: funds are the treasury alone
        return r;
    }

    private static WallPlan plan()
    {
        final WallPlanner w = new WallPlanner(WallPlannerTest.example());
        w.run();
        return w.plan(0, 0, 5, WallPlannerTest.bearing(200), 8);
    }

    private static void finish(final WallPlan p, final int level)
    {
        for (final int i : WallBuild.todo(p, level))
        {
            WallBuild.markBuilt(p, i, level);
        }
    }

    @Test
    void theAiStartsThePalisadeOnceItCanPayTheFee()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, NationKind.AI, 9);
        final OutpostRecord r = outpost(st, n, "resource");
        assertFalse(WallDay.decide(st, CONTENT, n, r, 1), "9 emeralds do not pay a fee of 10");
        Treasury.income(st, n, 1, 1, Category.ADMIN);
        assertTrue(WallDay.decide(st, CONTENT, n, r, 1));
        assertEquals(1, r.wallTarget);
        assertEquals(0, Treasury.funds(st, n, 1), 1e-9, "the fee is paid");
        assertFalse(WallDay.decide(st, CONTENT, n, r, 2), "nothing new while the palisade is being built");
    }

    @Test
    void laterLevelsKeepAReserveAndStopAtThePurposesHighest()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, NationKind.AI, 49);
        final OutpostRecord r = outpost(st, n, "resource");
        finish(r.wall, 1);
        assertFalse(WallDay.decide(st, CONTENT, n, r, 1), "stone needs 2 x 25 on hand");
        Treasury.income(st, n, 1, 1, Category.ADMIN);
        assertTrue(WallDay.decide(st, CONTENT, n, r, 1));
        assertEquals(25, Treasury.funds(st, n, 1), 1e-9);
        finish(r.wall, 2);
        Treasury.income(st, n, 1000, 1, Category.ADMIN);
        assertFalse(WallDay.decide(st, CONTENT, n, r, 2), "a resource outpost stops at the stone wall");
        r.purpose = "defense";
        assertTrue(WallDay.decide(st, CONTENT, n, r, 2), "a defense outpost adds towers");
        assertEquals(3, r.wallTarget);
    }

    @Test
    void aPlayersOrABlockedOutpostDecidesNothing()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, NationKind.PLAYER, 100);
        final OutpostRecord r = outpost(st, n, "player");
        assertFalse(WallDay.decide(st, CONTENT, n, r, 1));
        n.kind = NationKind.AI;
        r.wall.status = "blocked";
        assertFalse(WallDay.decide(st, CONTENT, n, r, 1));
        r.wall = null;
        assertFalse(WallDay.decide(st, CONTENT, n, r, 1));
    }

    @Test
    void theBuilderTakesTheOutpostsWoodThenTheParents()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, NationKind.AI, 10);
        final OutpostRecord r = outpost(st, n, "resource");
        final Settlement o = st.settlement("o1");
        final Settlement parent = st.settlement("s1");
        assertTrue(WallDay.decide(st, CONTENT, n, r, 1));
        int built = 0;
        for (int d = 0; d < 10; d++)
        {
            built += WallDay.build(st, CONTENT, n, o, r);
        }
        assertEquals(20, built, "2 pieces a day");
        assertEquals(0, o.stock(Resource.WOOD), 1e-9, "the outpost's 30 wood first");
        assertEquals(10, parent.stock(Resource.WOOD), 1e-9, "then 90 of the parent's 100");
        assertEquals(1, WallDay.build(st, CONTENT, n, o, r), "10 wood pay for one more");
        assertEquals(0, WallDay.build(st, CONTENT, n, o, r), "4 wood pay for nothing");
        assertEquals(0, WallBuild.level(r.wall), "21 of 31 pieces");
        parent.setStock(Resource.WOOD, 1000);
        for (int d = 0; d < 5; d++)
        {
            WallDay.build(st, CONTENT, n, o, r);
        }
        assertEquals(1, WallBuild.level(r.wall));
        assertEquals(0, WallDay.build(st, CONTENT, n, o, r), "done");
    }

    @Test
    void theRatingCountsGuardTowersAndMorale()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, NationKind.AI, 0);
        final OutpostRecord r = outpost(st, n, "defense");
        final Settlement o = st.settlement("o1");
        assertEquals(0, WallDay.rate(CONTENT, o, r), 1e-9, "no wall, no guards");
        o.buildings.add(new BuildingRecord("guardtower", 1));
        finish(r.wall, 1);
        // (4 + 0.5 x 1 guard) x (0.5 + 0.5 x 0.8) x 1
        assertEquals(4.05, WallDay.rate(CONTENT, o, r), 1e-9);
        assertEquals(1, r.wallLevel);
        o.buildings.add(new BuildingRecord("barracks", 4));
        assertEquals(3, WallDay.guards(o), "1 + 4, at most the 3 people");
        r.readiness = 0.5;
        assertEquals(2.48, WallDay.rate(CONTENT, o, r), 1e-9, "(4 + 1.5) x 0.9 x 0.5 = 2.475, saved to 2 places");
    }

    @Test
    void theDailySimulationAddsTheRatingToTheOutpostsDefense()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, NationKind.AI, 10);
        final OutpostRecord r = outpost(st, n, "resource");
        final Settlement o = st.settlement("o1");
        st.settlement("s1").setStock(Resource.WOOD, 1000);
        o.lastSimDay = 0;
        st.day = 20;
        WorldSim.catchUp(st, CONTENT, o, 30);
        assertEquals(1, r.wallTarget, "the palisade was started");
        assertEquals(1, WallBuild.level(r.wall), "and finished in 16 days");
        assertTrue(r.defense > 0, "rating " + r.defense);
        assertTrue(o.defense >= r.defense - 1e-9, "defense " + o.defense + " holds the rating " + r.defense);
    }

    @Test
    void aCharteredOutpostKeepsItsWallAndItsTermInDefense()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, NationKind.AI, 500);
        final OutpostRecord r = outpost(st, n, "defense");
        final Settlement o = st.settlement("o1");
        o.buildings.add(new BuildingRecord("guardtower", 1));
        finish(r.wall, 1);
        assertEquals(4.05, WallDay.rate(CONTENT, o, r), 1e-9, "the daily rating records wall level 1");
        // The garrison's own supply state and a second level being raised, both of which end with the charter.
        r.morale = 40;
        r.readiness = 0.5;
        r.wallTarget = 2;
        r.heldSince = 0;
        n.roads.add(new com.aexm.colonynations.faction.FactionRoad("s1", "o1", 0, 5));
        try
        {
            assertTrue(Fates.charter(st, n, o, 20), "a road, 20 days held and 500 emeralds for a cost of 100");
            assertFalse(Outposts.isOutpost(o));
            assertNull(Outposts.record(st, o));
            assertSame(r, Outposts.chartered(st, o));
            assertEquals(20, r.charteredDay);
            assertEquals(1, r.wallTarget, "the level being raised is dropped");
            Outposts.refresh(st);
            assertSame(r, st.outposts.get("o1"), "the dawn refresh keeps a chartered settlement's record");
            // Design 9.4: the wall keeps its term. (4 + 0.5 x 1 guard) x (0.5 + 0.5 x 0.8) x 1, with the settlement's
            // own morale 80 and readiness 1.
            assertEquals(4.05, WallDay.day(st, CONTENT, n, o, 21), 1e-9);
            assertEquals(4.05, WallDay.recorded(st, o), 1e-9);
            assertEquals(1, WallBuild.level(r.wall), "nothing more is built");
        }
        finally
        {
            Fates.drain();
        }
    }
}
