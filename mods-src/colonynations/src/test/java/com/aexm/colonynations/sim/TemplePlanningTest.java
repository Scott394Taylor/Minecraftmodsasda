package com.aexm.colonynations.sim;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.religion.Religion;
import com.aexm.colonynations.religion.Temples;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementTier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Religion Phase 2a part 2 (docs/religion/design.md section 14): AI towns plan a temple through the ordinary build planner
 * ({@code building_profiles/cn_temple.json}), only while Religion is on and only when the government has a state religion.
 */
class TemplePlanningTest
{
    private static final Content C = TestContent.get();

    @AfterEach
    void reset()
    {
        Religion.reset();
    }

    static Settlement village()
    {
        final Settlement s = new Settlement();
        s.id = "tp1";
        s.tier = SettlementTier.VILLAGE;
        s.morale = 60;
        s.population = 8;
        s.buildings.add(new BuildingRecord("townhall", 2));
        for (int i = 0; i < 3; i++)
        {
            s.buildings.add(new BuildingRecord("residence", 2));
        }
        s.buildings.add(new BuildingRecord("farmer", 2));
        s.buildings.add(new BuildingRecord("fisherman", 1));
        s.buildings.add(new BuildingRecord("builder", 2));
        s.buildings.add(new BuildingRecord("lumberjack", 1));
        s.buildings.add(new BuildingRecord("miner", 1));
        s.buildings.add(new BuildingRecord("warehouse", 1));
        s.buildings.add(new BuildingRecord("guardtower", 1));
        return s;
    }

    /** Runs the planner as WorldSim does (choose, then apply), up to {@code rounds} finished constructions; returns the types built. */
    static List<String> plan(final Settlement s, final String government, final int rounds)
    {
        final BuildPlanner planner = new BuildPlanner(C, List.of()).government(government);
        final List<String> built = new ArrayList<>();
        for (int i = 0; i < rounds; i++)
        {
            final BuildPlanner.Choice c = planner.choose(s);
            if (c == null)
            {
                break;
            }
            BuildPlanner.apply(s, C.buildings.get(c.type()), c.targetLevel());
            built.add(c.type() + c.targetLevel());
        }
        return built;
    }

    @Test
    void theTempleProfileIsLoaded()
    {
        assertNotNull(C.buildings.get(Temples.TYPE), "building_profiles/cn_temple.json");
        assertEquals("village", C.buildings.get(Temples.TYPE).minTier);
        assertFalse(C.buildings.get(Temples.TYPE).repeatable, "one temple per town; it grows by level");
    }

    @Test
    void aVillagePlansATempleWhileReligionIsOn()
    {
        final List<String> built = plan(village(), "monarchy", 40);
        assertTrue(built.contains("cn_temple1"), "a monarchy's village plans its parish church: " + built);
        assertEquals(1, built.stream().filter("cn_temple1"::equals).count(), "only one temple is founded: " + built);
    }

    @Test
    void noTempleWhileReligionIsOffOrWithoutAStateReligion()
    {
        Religion.settings = Religion.Settings.defaults().withEnabled(false);
        assertFalse(plan(village(), "monarchy", 40).stream().anyMatch(t -> t.startsWith(Temples.TYPE)), "Religion off");
        Religion.reset();
        assertFalse(plan(village(), null, 40).stream().anyMatch(t -> t.startsWith(Temples.TYPE)), "no government, no state religion");
        assertFalse(plan(village(), "no_such_government", 40).stream().anyMatch(t -> t.startsWith(Temples.TYPE)), "unknown government");
    }

    @Test
    void aHamletDoesNotPlanOne()
    {
        final Settlement s = EconomyTest.hamlet();
        assertFalse(plan(s, "monarchy", 6).stream().anyMatch(t -> t.startsWith(Temples.TYPE)), "minTier village");
    }
}
