package com.aexm.colonynations.government;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PolicyDef;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.nation.Nation;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/** Worked examples of docs/government/design.md section 11 (policies). */
class PoliciesTest
{
    private static final Content C = TestContent.get();

    @Test
    void slotsFollowTheTownHallLevel()
    {
        assertArrayEquals(new int[] {1, 1, 2, 2, 3, 4},
            new int[] {Policies.slots(0), Policies.slots(1), Policies.slots(2), Policies.slots(3), Policies.slots(4), Policies.slots(5)});
        assertEquals(4, Policies.slots(9), "levels above 5 count as 5");
        assertEquals(1, Policies.slots(-1));
    }

    @Test
    void twentyOrMorePoliciesAndEveryGovernmentHasItsOwn()
    {
        assertTrue(C.policies.size() >= 20, "spec 01: 20 or more policies, got " + C.policies.size());
        for (final String gov : C.governments.keySet())
        {
            final long unique = Policies.available(C, gov).stream().filter(PolicyDef::unique).count();
            assertEquals(1, unique, gov + " has its own policy");
            assertEquals(11, Policies.available(C, gov).size(), gov + ": 10 shared + 1 unique");
        }
        for (final PolicyDef p : C.policies.values())
        {
            assertEquals(p.unique(), PolicyDef.SOVEREIGN.equals(p.ministry), p.id + ": unique policies belong to the sovereign, shared ones to a ministry");
            assertTrue(!p.unique() || (p.basis != null && p.basis.startsWith("basis-" + p.government)), p.id + " cites its government's basis");
        }
    }

    @Test
    void councilApprovalWorkedExamples()
    {
        final Nation n = GovTestNations.ai(C, "polis");
        GovTestNations.stats(n, 40, 60, 50, 0);
        // 0.5 + (60 - 50) / 100 + (40 - 50) / 200 = 0.5 + 0.1 - 0.05 = 0.55
        assertEquals(0.55, Policies.approval(n.gov), 1e-9);
        GovTestNations.stats(n, 0, 0, 10, 0);
        assertEquals(0.2, Policies.approval(n.gov), 1e-9, "0.5 - 0.5 - 0.25 = -0.25, clamped to 0.2");
        GovTestNations.stats(n, 100, 100, 10, 0);
        assertEquals(0.95, Policies.approval(n.gov), 1e-9, "0.5 + 0.5 + 0.25 = 1.25, clamped to 0.95");
        GovTestNations.stats(n, 0, 0, 60, 0);
        assertEquals(1, Policies.approval(n.gov), 1e-9, "Authority 60: the leader decrees");
    }

    @Test
    void aDecreeCostsInfluenceTakesASlotAndIsRecorded()
    {
        final Nation n = GovTestNations.ai(C, "monarchy");
        GovTestNations.stats(n, 50, 50, 70, 30);
        assertEquals(Policies.Result.DECREED, Policies.adopt(C, n, "light_taxes", 2, 5, new SplittableRandom(1)));
        assertEquals(10, n.gov.influence, 1e-9, "30 - 20");
        assertTrue(n.gov.policies.contains("light_taxes"));
        final FactionEvent last = n.history.get(n.history.size() - 1);
        assertEquals(FactionEvent.POLICY, last.type);
        assertEquals("light_taxes", last.a);
        assertEquals("adopted", last.b);
        assertEquals(Policies.Result.ALREADY, Policies.check(C, n, "light_taxes", 2, 6));
        assertEquals(Policies.Result.NO_INFLUENCE, Policies.check(C, n, "conscription", 2, 6), "10 < 20");
        assertEquals(4 + 0.0, Policies.effect(C, n.gov, "stability"), 1e-9, "Light Taxes: Stability +4");
    }

    @Test
    void aRejectionRefundsHalfAndCoolsDownForTenDays()
    {
        Nation n = null;
        Policies.Result r = null;
        long seed = 0;
        // Approval 0.2: find a seed whose vote fails (most do), so the test does not depend on one stream.
        while (r != Policies.Result.REJECTED)
        {
            n = GovTestNations.ai(C, "polis");
            GovTestNations.stats(n, 0, 0, 10, 30);
            r = Policies.adopt(C, n, "conscription", 2, 100, new SplittableRandom(seed++));
        }
        assertEquals(20, n.gov.influence, 1e-9, "30 - 20 + 10");
        assertFalse(n.gov.policies.contains("conscription"));
        assertEquals(110L, n.gov.rejectedUntil.get("conscription"));
        assertEquals(Policies.Result.COOLDOWN, Policies.check(C, n, "conscription", 2, 109));
        assertNull(Policies.check(C, n, "conscription", 2, 110), "day 110: it may be put again");
        assertEquals("rejected", n.history.get(n.history.size() - 1).b);
    }

    @Test
    void theVotePassesAtTheApprovalRate()
    {
        int passed = 0;
        final int runs = 4000;
        for (int i = 0; i < runs; i++)
        {
            final Nation n = GovTestNations.ai(C, "polis");
            GovTestNations.stats(n, 40, 60, 50, 30);
            if (Policies.adopt(C, n, "light_taxes", 2, 0, new SplittableRandom(i)) == Policies.Result.ADOPTED)
            {
                passed++;
            }
        }
        assertEquals(0.55, passed / (double) runs, 0.03, "approval 0.55");
    }

    @Test
    void aPolicyOfTheSameGroupReplacesTheOldOneWithoutASlot()
    {
        // A Jarldom: no baronial council, so Authority 70 decrees Heavy Taxes (part 3c, design section 27).
        final Nation n = GovTestNations.ai(C, "jarldom");
        GovTestNations.stats(n, 50, 50, 70, 60);
        assertEquals(Policies.Result.DECREED, Policies.adopt(C, n, "light_taxes", 0, 0, new SplittableRandom(1)));
        assertEquals(Policies.Result.NO_SLOT, Policies.check(C, n, "conscription", 0, 0), "one slot at Town Hall level 0");
        assertEquals(Policies.Result.DECREED, Policies.adopt(C, n, "heavy_taxes", 0, 0, new SplittableRandom(1)));
        assertEquals(java.util.List.of("heavy_taxes"), n.gov.policies, "tax group: heavy replaces light");
        assertTrue(Policies.repeal(n, "heavy_taxes", 1));
        assertFalse(Policies.repeal(n, "heavy_taxes", 1), "already gone");
        assertEquals(20, n.gov.influence, 1e-9, "60 - 20 - 20: replacing costs the new policy, repeal costs nothing");
    }

    @Test
    void uniquePoliciesBelongToTheirGovernmentAndArePrunedOnChange()
    {
        final Nation n = GovTestNations.ai(C, "monarchy");
        GovTestNations.stats(n, 50, 50, 70, 100);
        assertEquals(Policies.Result.NOT_ALLOWED, Policies.check(C, n, "janissary_corps", 5, 0));
        assertEquals(Policies.Result.DECREED, Policies.adopt(C, n, "royal_decrees", 5, 0, new SplittableRandom(1)));
        // Open Markets, not Conscription: a monarchy's baronial council votes on conscription (part 3c, design section 27).
        assertEquals(Policies.Result.DECREED, Policies.adopt(C, n, "open_markets", 5, 0, new SplittableRandom(1)));
        assertEquals(Policies.Result.DECREED, Policies.adopt(C, n, "public_works", 5, 0, new SplittableRandom(1)));
        Policies.prune(C, n, 2);
        assertEquals(java.util.List.of("royal_decrees", "open_markets"), n.gov.policies, "2 slots at level 2: the newest goes");
        n.government = "polis";
        Policies.prune(C, n, 2);
        assertEquals(java.util.List.of("open_markets"), n.gov.policies, "a Polis may not hold Royal Decrees");
        assertEquals(Policies.Result.UNKNOWN, Policies.check(C, n, "no_such_policy", 2, 0));
    }

    @Test
    void aiScoreWorkedExamples()
    {
        final Nation n = GovTestNations.ai(C, "monarchy");
        n.goal = "hegemony";
        n.goal2 = "territorial_expansion";
        n.gov.stability = 50;
        // Heavy Taxes: 1 + 1.0 (hegemony) + 0.5 x 0.5 (expansion) = 2.25
        assertEquals(2.25, Policies.aiScore(C.policies.get("heavy_taxes"), n, false), 1e-9);
        // Royal Decrees: 1 + 0.5 + 0 + 2 (own unique) = 3.5
        assertEquals(3.5, Policies.aiScore(C.policies.get("royal_decrees"), n, false), 1e-9);
        n.gov.stability = 30;
        assertEquals(1.25, Policies.aiScore(C.policies.get("heavy_taxes"), n, false), 1e-9, "Stability below 40: -1 for a policy that lowers it");
        // Rationing in a famine: 1 + 0 + 0 + 2 = 3 (it lowers food use)
        assertEquals(3, Policies.aiScore(C.policies.get("rationing"), n, true), 1e-9);
    }

    @Test
    void anAiReviewAdoptsItsBestAffordablePolicy()
    {
        final Nation n = GovTestNations.ai(C, "monarchy");
        n.goal = "hegemony";
        GovTestNations.stats(n, 50, 50, 70, 50);
        assertEquals(Policies.Result.DECREED, Policies.aiReview(C, n, 1, 0, false, new SplittableRandom(3)));
        assertEquals(java.util.List.of("royal_decrees"), n.gov.policies, "3.5 beats Heavy Taxes 2.0");
        // One slot full; the best one left scores 2.0 (Heavy Taxes), Royal Decrees 3.5 is kept (3.5 >= 2/3 x 2.0).
        assertNull(Policies.aiReview(C, n, 1, 10, false, new SplittableRandom(3)));
        assertEquals(java.util.List.of("royal_decrees"), n.gov.policies);
    }
}
