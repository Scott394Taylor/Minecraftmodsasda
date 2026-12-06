package com.aexm.colonynations.government;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Nation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/** Worked examples of docs/government/design.md section 14 (player delegation). */
class DelegationTest
{
    private static final Content C = TestContent.get();
    private static final Set<String> STEWARD = Set.of(Council.STEWARD);

    private static Nation lowStability(final double influence)
    {
        final Nation n = GovTestNations.player(C, "monarchy");
        GovTestNations.stats(n, 30, 50, 70, influence);
        n.gov.warSupport = 50;
        return n;
    }

    @Test
    void levelsAndReserveCycle()
    {
        final GovState st = new GovState();
        assertEquals(Delegation.ADVISORY, Delegation.level(st, Council.STEWARD), "default");
        assertEquals(Delegation.DELEGATED, Delegation.cycle(st, Council.STEWARD));
        assertEquals(Delegation.AUTONOMOUS, Delegation.cycle(st, Council.STEWARD));
        assertEquals(Delegation.ADVISORY, Delegation.cycle(st, Council.STEWARD));
        assertNull(Delegation.cycle(st, Council.LEADER), "the sovereign's seat is not a ministry");
        assertEquals(40, st.reserve, 1e-9);
        assertEquals(60, Delegation.cycleReserve(st), 1e-9);
        assertEquals(80, Delegation.cycleReserve(st), 1e-9);
        assertEquals(0, Delegation.cycleReserve(st), 1e-9);
        assertEquals(20, Delegation.cycleReserve(st), 1e-9);
    }

    @Test
    void theStewardPicksTheTaxPolicyThatBestRaisesALowStat()
    {
        final Nation n = lowStability(100);
        // Stability 30: Light Taxes 4 x (40 - 30) = 40, Protectionism 3 x 10 = 30; Heavy Taxes and Open Markets lower it.
        assertEquals(40, Delegation.score(C.policies.get("light_taxes"), n.gov), 1e-9);
        assertEquals(30, Delegation.score(C.policies.get("protectionism"), n.gov), 1e-9);
        assertEquals(0, Delegation.score(C.policies.get("heavy_taxes"), n.gov), 1e-9);
        assertEquals("stability", Delegation.reason(C.policies.get("light_taxes"), n.gov));
        assertEquals("light_taxes", Delegation.candidate(C, n, Council.STEWARD).id);
        assertNull(Delegation.candidate(C, n, Council.WORKS), "Public Works raises no stat");
        GovTestNations.stats(n, 50, 50, 70, 100);
        assertNull(Delegation.candidate(C, n, Council.STEWARD), "nothing below 40: nothing to do");
    }

    @Test
    void anAdvisoryMinistryOnlyProposesAndDoesNotRepeatItself()
    {
        final Nation n = lowStability(100);
        final List<Delegation.Advice> a = Delegation.review(C, n, 10, new Delegation.Context(2, STEWARD, true), new SplittableRandom(1));
        assertEquals(1, a.size());
        assertEquals("propose", a.get(0).kind);
        assertEquals("light_taxes", a.get(0).policy);
        assertEquals("stability", a.get(0).stat);
        assertEquals(30, a.get(0).value, 1e-9);
        assertTrue(n.gov.policies.isEmpty());
        assertEquals(100, n.gov.influence, 1e-9);
        assertTrue(Delegation.review(C, n, 20, new Delegation.Context(2, STEWARD, true), new SplittableRandom(1)).isEmpty(), "within 30 days");
        assertEquals(1, Delegation.review(C, n, 40, new Delegation.Context(2, STEWARD, true), new SplittableRandom(1)).size(), "after 30 days");
    }

    @Test
    void aDelegatedMinistryActsWithinTheReserveWhileTheOwnerIsOnlineOrARegentRules()
    {
        Nation n = lowStability(70);
        n.gov.delegation.put(Council.STEWARD, Delegation.DELEGATED);
        // 70 - 20 = 50 >= reserve 40: decreed (Authority 70).
        List<Delegation.Advice> a = Delegation.review(C, n, 10, new Delegation.Context(2, STEWARD, true), new SplittableRandom(1));
        assertEquals("adopt", a.get(0).kind);
        assertEquals(List.of("light_taxes"), n.gov.policies);
        assertEquals(50, n.gov.influence, 1e-9);

        n = lowStability(50);
        n.gov.delegation.put(Council.STEWARD, Delegation.DELEGATED);
        a = Delegation.review(C, n, 10, new Delegation.Context(2, STEWARD, true), new SplittableRandom(1));
        assertEquals("propose", a.get(0).kind, "50 - 20 = 30 < reserve 40");

        n = lowStability(100);
        n.gov.delegation.put(Council.STEWARD, Delegation.DELEGATED);
        a = Delegation.review(C, n, 10, new Delegation.Context(2, STEWARD, false), new SplittableRandom(1));
        assertEquals("propose", a.get(0).kind, "owner offline, no Regent: it waits");
        a = Delegation.review(C, n, 50, new Delegation.Context(2, Set.of(Council.STEWARD, Council.LEADER), false), new SplittableRandom(1));
        assertEquals("adopt", a.get(0).kind, "a Regent holds the leader's seat");
    }

    @Test
    void anAutonomousMinistryIgnoresTheReserveButNotTheCouncil()
    {
        final Nation n = lowStability(25);
        n.gov.delegation.put(Council.STEWARD, Delegation.AUTONOMOUS);
        n.gov.authority = 10;
        n.gov.legitimacy = 0;
        // Approval clamp(0.5 - 0.5 - 0.1, 0.2, 0.95) = 0.2: the council usually rejects.
        final List<Delegation.Advice> a = Delegation.review(C, n, 10, new Delegation.Context(2, STEWARD, false), new SplittableRandom(1));
        assertEquals(1, a.size());
        assertTrue(List.of("adopt", "rejected").contains(a.get(0).kind));
        assertTrue(n.gov.influence < 25, "it spent Influence below the reserve");
    }

    @Test
    void aVacantOrClosedSeatDoesNothingAndUniquePoliciesStayWithTheSovereign()
    {
        final Nation n = lowStability(100);
        n.gov.delegation.put(Council.STEWARD, Delegation.AUTONOMOUS);
        assertTrue(Delegation.review(C, n, 10, new Delegation.Context(2, Set.of(), true), new SplittableRandom(1)).isEmpty(), "vacant");
        assertTrue(Delegation.review(C, n, 10, new Delegation.Context(1, STEWARD, true), new SplittableRandom(1)).isEmpty(),
            "the Steward's seat opens at Town Hall level 2");
        assertTrue(Delegation.review(C, n, 10, Delegation.Context.UNKNOWN, new SplittableRandom(1)).isEmpty(), "colony not loaded");
        for (final String m : Council.MINISTRIES)
        {
            final var p = Delegation.candidate(C, n, m);
            assertTrue(p == null || !p.unique(), m + " never picks a unique policy");
        }
    }

    @Test
    void theFeedKeepsTheLatestEightEntries()
    {
        final Nation n = lowStability(100);
        for (int d = 0; d < 12; d++)
        {
            n.gov.advice.add(new Delegation.Advice(d, Council.STEWARD, "light_taxes", "propose", "stability", 30));
        }
        Delegation.review(C, n, 100, new Delegation.Context(2, STEWARD, true), new SplittableRandom(1));
        assertEquals(Delegation.ADVICE_KEEP, n.gov.advice.size());
        assertEquals(100, n.gov.advice.get(n.gov.advice.size() - 1).day);
    }
}
