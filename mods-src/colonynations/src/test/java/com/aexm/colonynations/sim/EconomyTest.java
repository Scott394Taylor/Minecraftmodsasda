package com.aexm.colonynations.sim;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The worked examples of docs/02 ("Economy" and "Build planner"), checked against the code. */
class EconomyTest
{
    static Settlement hamlet()
    {
        final Settlement s = new Settlement();
        s.id = "s1";
        s.morale = 60;
        s.population = 3;
        s.buildings.add(new BuildingRecord("townhall", 1));
        s.buildings.add(new BuildingRecord("residence", 1));
        s.buildings.add(new BuildingRecord("residence", 1));
        s.buildings.add(new BuildingRecord("farmer", 1));
        s.buildings.add(new BuildingRecord("builder", 1));
        s.buildings.add(new BuildingRecord("lumberjack", 1));
        s.setStock(Resource.FOOD, 21);
        s.setStock(Resource.WOOD, 20);
        s.setStock(Resource.STONE, 20);
        s.setStock(Resource.GOODS, 6);
        return s;
    }

    @Test
    void workedExampleDayOne()
    {
        final Content c = TestContent.get();
        final Settlement s = hamlet();
        Economy.simulateDay(s, c, c.cultures.get("valeborn"), null, 0);
        assertEquals(21.22, s.stock(Resource.FOOD), 1e-9);
        assertEquals(22.34, s.stock(Resource.WOOD), 1e-9);
        assertEquals(0.0, s.need(Resource.FOOD), 1e-9);
        assertEquals(1.0, s.need(Resource.LUXURY), 1e-9);
        assertEquals(63.0, s.morale, 1e-9);
        assertEquals(3, s.population);
    }

    @Test
    void plannerWorkedExamplePicksHousing()
    {
        final Content c = TestContent.get();
        final Settlement s = hamlet();
        Economy.simulateDay(s, c, c.cultures.get("valeborn"), null, 0);
        final BuildPlanner planner = new BuildPlanner(c, List.of());
        final var needs = BuildPlanner.needs(s, c);
        assertEquals(0.0, needs.get(BuildPlanner.Need.FOOD), 1e-9);
        assertEquals(2.0 / 3.0, needs.get(BuildPlanner.Need.HOUSING), 1e-9);
        assertEquals(1.0 / 3.0, needs.get(BuildPlanner.Need.DEFENSE), 1e-9);
        assertEquals(0.6, needs.get(BuildPlanner.Need.PRESTIGE), 1e-9);
        final BuildPlanner.Choice choice = planner.choose(s);
        assertEquals("residence", choice.type());
        assertEquals(1, choice.targetLevel());
        assertEquals(1.0, choice.score(), 1e-9);
        assertEquals(0.64, planner.score(c.buildings.get("townhall"), 2, needs), 0.01);
    }

    @Test
    void hutsNeverOutgrowTheTownHall()
    {
        final Content c = TestContent.get();
        final Settlement s = hamlet();
        s.tier = SettlementTier.TOWN;
        assertEquals(1, BuildPlanner.maxLevel(s, c.buildings.get("residence")));
        assertEquals(5, BuildPlanner.maxLevel(s, c.buildings.get("townhall")));
    }

    @Test
    void famineShrinksAndAbandonsAStarvingSettlement()
    {
        final Content c = TestContent.get();
        final Settlement s = hamlet();
        s.buildings.removeIf(b -> b.type.equals("farmer") || b.type.equals("townhall"));
        s.setStock(Resource.FOOD, 0);
        int days = 0;
        while (s.state != SettlementState.RUIN && days < 400)
        {
            Economy.simulateDay(s, c, null, null, 0);
            days++;
        }
        assertEquals(SettlementState.RUIN, s.state, "a settlement with no food at all is eventually abandoned");
        assertTrue(days > EconomyRules.FAMINE_GRACE_DAYS);
    }

    @Test
    void tierHysteresis()
    {
        final Settlement s = hamlet();
        s.population = 10;
        for (int i = 0; i < 6; i++)
        {
            s.buildings.add(new BuildingRecord("farmer", 1));
        }
        s.buildings.get(0).level = 2;
        assertEquals(SettlementTier.VILLAGE, Economy.tierFor(s, SettlementTier.HAMLET));
        s.population = 8;
        assertEquals(SettlementTier.VILLAGE, Economy.tierFor(s, SettlementTier.VILLAGE), "8 >= 70% of 10: stays");
        s.population = 6;
        assertEquals(SettlementTier.HAMLET, Economy.tierFor(s, SettlementTier.VILLAGE));
    }

    @Test
    void templatesGiveTheSpecsStartingSizes()
    {
        final Content c = TestContent.get();
        final int hamletOthers = c.templates.get("hamlet").buildings.stream().mapToInt(e -> e.count).sum() - 1;
        assertTrue(hamletOthers >= 3 && hamletOthers <= 5, "Hamlet = Town Hall + 3-5 buildings, got " + hamletOthers);
        assertNotNull(Founding.Settings.defaults());
    }
}
