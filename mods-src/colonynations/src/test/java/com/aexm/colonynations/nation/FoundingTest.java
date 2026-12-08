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
        // With the expansion border (15 chunks) planned sites, a region apart, never join; this test is about joining by
        // joinDistance, so the border is off here (ExpansionBorderTest covers it).
        com.aexm.colonynations.territory.ExpansionBorder.settings = com.aexm.colonynations.territory.ExpansionBorder.settings.withEnabled(false);
        try
        {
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
        finally
        {
            com.aexm.colonynations.territory.ExpansionBorder.settings = com.aexm.colonynations.territory.ExpansionBorder.Settings.defaults();
        }
    }
    /** Spec 02 Phase 4 (design section 13.4): a faction bent on expansion takes in settlements from farther away. */
    @Test
    void expansionGoalsReachFartherAndLogTheGoal()
    {
        final Content c = TestContent.get();
        final Founding.Settings settings = new Founding.Settings(1.0, 3000, 4, 0.30, 0.10, 3500);
        // joinDistance is the rule only while the expansion border (ExpansionBorderTest) is off.
        com.aexm.colonynations.territory.ExpansionBorder.settings = com.aexm.colonynations.territory.ExpansionBorder.settings.withEnabled(false);
        try
        {
        for (final boolean expanding : new boolean[] {false, true})
        {
            final WorldState state = new WorldState();
            for (final String culture : c.cultures.keySet())
            {
                final Nation n = new Nation();
                n.id = "n_" + culture;
                n.name = culture;
                n.culture = culture;
                n.goal = expanding ? "territorial_expansion" : null;
                final Settlement cap = new Settlement();
                cap.id = "cap_" + culture;
                cap.nation = n.id;
                n.capital = cap.id;
                n.settlements.add(cap.id);
                state.nations.put(n.id, n);
                state.settlements.put(cap.id, cap);
            }
            final Settlement s = Founding.found(state, c, new SitePlanner.Site(0, 0, 4000, 0, 4242L), "minecraft:overworld", 64,
                Set.of("c:is_plains"), settings);
            assertNotNull(s);
            final Nation joined = state.nation(s.nation);
            if (expanding)
            {
                assertEquals("n_" + joined.culture, joined.id, "4000 blocks <= 3000 x reach 1.5: joins its culture's faction");
                assertEquals("expanded", joined.history.get(joined.history.size() - 1).type);
                assertEquals("territorial_expansion", joined.history.get(joined.history.size() - 1).b);
            }
            else
            {
                assertFalse(joined.id.startsWith("n_"), "4000 blocks > 3000 without goals: a new nation");
            }
        }
        }
        finally
        {
            com.aexm.colonynations.territory.ExpansionBorder.settings = com.aexm.colonynations.territory.ExpansionBorder.Settings.defaults();
        }
    }
}
