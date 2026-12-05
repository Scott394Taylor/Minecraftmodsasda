package com.aexm.colonynations.nation;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.worldgen.SitePlanner;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

class FoundingTest
{
    @Test
    void biomesDecideTheCulture()
    {
        final Content c = TestContent.get();
        int sun = 0;
        for (int i = 0; i < 500; i++)
        {
            if ("sunreach".equals(Founding.chooseCulture(c, Set.of("c:is_desert", "c:is_hot/overworld"), new SplittableRandom(i)).id))
            {
                sun++;
            }
        }
        assertTrue(sun > 400, "deserts are mostly Sunreach: " + sun);
        assertNull(Founding.chooseCulture(c, Set.of("c:is_ocean"), new SplittableRandom(1)), "nobody settles the ocean");
    }

    @Test
    void foundingMakesNationsWithTwoCompatiblePersonalities()
    {
        final Content c = TestContent.get();
        final WorldState state = new WorldState();
        final SitePlanner planner = new SitePlanner(99, SitePlanner.Settings.defaults());
        int made = 0;
        for (int rx = -4; rx <= 4; rx++)
        {
            for (int rz = -4; rz <= 4; rz++)
            {
                final SitePlanner.Site site = planner.site(rx, rz);
                if (site != null && Founding.found(state, c, site, "minecraft:overworld", 70, Set.of("c:is_plains"), Founding.Settings.defaults()) != null)
                {
                    made++;
                }
            }
        }
        assertEquals(made, state.settlements.size());
        assertTrue(state.nations.size() < made, "some nations have several settlements");
        for (final Nation n : state.nations.values())
        {
            assertEquals(2, n.personalities.size(), n.personalities.toString());
            final var first = c.personalities.get(n.personalities.get(0));
            assertFalse(first.dislikes.contains(n.personalities.get(1)), "no contradictory pair");
            assertTrue(n.settlements.size() <= 4);
            assertNotNull(n.government);
            assertTrue(n.nameForm.startsWith("colonynations.nationform."));
            final Settlement cap = state.settlement(n.capital);
            assertEquals(n.id, cap.nation);
        }
    }
}
