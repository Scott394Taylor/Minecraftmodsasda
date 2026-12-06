package com.aexm.colonynations.government;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.nation.Nation;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Trait rolls and starting stats (spec 01 sections 1.3, 1.4 and 2). */
class TraitRollerTest
{
    private final Content content = TestContent.get();

    @Test
    void twoDifferentGovernmentTraits()
    {
        for (long seed = 0; seed < 200; seed++)
        {
            final List<String> t = TraitRoller.governmentTraits(content, "jarldom", "cold", content.cultures.get("northfolk"), new SplittableRandom(seed), 2);
            assertEquals(2, t.size());
            assertNotEquals(t.get(0), t.get(1));
        }
    }

    @Test
    void weightWorkedExample()
    {
        // Seafaring for a Northfolk Jarldom on a maritime site: 1.0 * 3 (jarldom) * 2 (maritime) * 2.0 (northfolk) = 12.
        final Map<String, Double> w = TraitRoller.governmentTraitWeights(content, "jarldom", "maritime", content.cultures.get("northfolk"));
        assertEquals(12.0, w.get("seafaring"), 1e-9);
        // Corrupt is rare everywhere: base weight 0.25.
        assertEquals(0.25, w.get("corrupt"), 1e-9);
        // Bureaucratic has no entry for any of the three: 1.
        assertEquals(1.0, w.get("bureaucratic"), 1e-9);
    }

    @Test
    void leaderTraitsNeverContradict()
    {
        for (long seed = 0; seed < 500; seed++)
        {
            final List<String> t = TraitRoller.leaderTraits(content, new SplittableRandom(seed), 2);
            assertEquals(2, t.size());
            assertFalse(content.leaderTraits.get(t.get(0)).excludes.contains(t.get(1)), t.toString());
            assertFalse(content.leaderTraits.get(t.get(1)).excludes.contains(t.get(0)), t.toString());
        }
    }

    @Test
    void everyTraitCanBeRolled()
    {
        final HashSet<String> gov = new HashSet<>();
        final HashSet<String> leader = new HashSet<>();
        for (long seed = 0; seed < 3000; seed++)
        {
            gov.addAll(TraitRoller.governmentTraits(content, null, null, null, new SplittableRandom(seed), 2));
            leader.addAll(TraitRoller.leaderTraits(content, new SplittableRandom(seed), 2));
        }
        assertEquals(content.govTraits.keySet(), gov);
        assertEquals(content.leaderTraits.keySet(), leader);
    }

    @Test
    void startingStatsWorkedExample()
    {
        // Shogunate (stability 70, legitimacy 60, authority 65) with Isolationist (+8 stability) and Frugal (-5 legitimacy),
        // leader Charismatic (+8 legitimacy) and Brave (+10 war support).
        final GovernmentDef shogunate = content.governments.get("shogunate");
        final GovState st = new GovState();
        st.traits = List.of("isolationist", "frugal");
        st.leaderTraits = List.of("charismatic", "brave");
        Governments.applyStats(st, shogunate, content);
        assertEquals(78, st.stability, 1e-9);
        assertEquals(63, st.legitimacy, 1e-9);
        assertEquals(65, st.authority, 1e-9);
        assertEquals(60, st.warSupport, 1e-9);
        assertEquals(0, st.influence, 1e-9);
    }

    @Test
    void aNewLeaderMovesTheStatsByTheTraitDifference()
    {
        final Nation n = new Nation();
        n.id = "n1";
        n.government = "monarchy";
        n.leaderSeed = 11;
        Governments.setUp(n, content, content.cultures.get("valeborn"), "temperate", content.nameLists.get("valeborn"), 5L, 0, true);
        final double legitimacyBefore = n.gov.legitimacy;
        final List<String> before = n.gov.leaderTraits;
        double oldEffect = 0;
        for (final String t : before)
        {
            oldEffect += content.leaderTraits.get(t).effect("legitimacy");
        }
        n.leaderSeed = 12345;
        Governments.newLeader(n, content);
        double newEffect = 0;
        for (final String t : n.gov.leaderTraits)
        {
            newEffect += content.leaderTraits.get(t).effect("legitimacy");
        }
        assertEquals(Math.max(0, Math.min(100, legitimacyBefore - oldEffect + newEffect)), n.gov.legitimacy, 1e-9);
        assertEquals(Governments.rollLeaderTraits(content, 12345), n.gov.leaderTraits);
        assertTrue(n.gov.traits.size() == 2, "institutional traits stay");
    }
}
