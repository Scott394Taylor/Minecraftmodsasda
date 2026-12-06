package com.aexm.colonyrelations.core.life;

import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Trait;
import com.aexm.colonyrelations.core.life.LifeView.Person;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Phase 4: when the citizen rules hand a situation to the leader (spec 7: Love Triangle, Secret Admirer, Workplace
 * Feud, Broken Engagement), and the Broken Engagement's "free to court again after 7 days" (the mend mark).
 * Four adults: 0 and 2 are women, 1 and 3 men (LifeSim fixture), no ambient Familiarity, plain traits.
 */
class LifeTriggersTest
{
    private static LifeSim sim()
    {
        final LifeSim sim = new LifeSim(5, 4, 0);
        sim.ambientOn = false;
        for (int i = 0; i < 4; i++)
        {
            sim.traits.put(i, List.of(Trait.PRACTICAL, Trait.LOYAL));
            // Nobody shares a workplace unless a test says so.
            sim.people.set(i, new Person(i, false, i % 2 == 0, "w" + i, "h" + i));
        }
        return sim;
    }

    private static LifeEngine engine(final LifeSim sim)
    {
        return new LifeEngine(sim, sim, sim.tuning, sim.rnd, (signal, a, b) -> { });
    }

    private static List<LifeEngine.Trigger> fire(final LifeSim sim, final long day)
    {
        return engine(sim).triggers(day, id -> true);
    }

    @Test
    void twoSuitorsForOneFreeAdultMakeALoveTriangleOnceUntilTheCooldownEnds()
    {
        final LifeSim sim = sim();
        sim.force(1, 0, Stat.ROMANCE, 60f);
        sim.force(3, 0, Stat.ROMANCE, 50f);
        final List<LifeEngine.Trigger> first = fire(sim, 10);
        assertEquals(List.of(new LifeEngine.Trigger("love_triangle", 1, 3, 0)), first, "the keener suitor is a");
        assertTrue(fire(sim, 11).isEmpty(), "not again the next day");
        assertEquals(1, fire(sim, 10 + sim.tuning.triangleCooldownDays).size(), "again after " + sim.tuning.triangleCooldownDays + " days");
    }

    @Test
    void oneSuitorBelowRomanceFortyIsNoTriangle()
    {
        final LifeSim sim = sim();
        sim.force(1, 0, Stat.ROMANCE, 60f);
        sim.force(3, 0, Stat.ROMANCE, sim.tuning.courtMinRomance - 1f);
        assertTrue(fire(sim, 10).isEmpty());
    }

    @Test
    void aTakenAdultIsNoTriangleTarget()
    {
        final LifeSim sim = sim();
        sim.force(1, 0, Stat.ROMANCE, 60f);
        sim.force(3, 0, Stat.ROMANCE, 50f);
        sim.setBond(0, 2, RomanticState.COURTING);
        assertTrue(fire(sim, 10).stream().noneMatch(t -> t.event().equals("love_triangle")));
    }

    @Test
    void aReservedCitizenWhoKnowsTheLeaderConfidesASecretAdmiration()
    {
        final LifeSim sim = sim();
        sim.traits.put(1, List.of(Trait.RESERVED, Trait.LOYAL));
        sim.force(1, 0, Stat.ROMANCE, 45f);
        assertTrue(engine(sim).triggers(10, id -> false).isEmpty(), "only when they would confide in the leader");
        assertEquals(List.of(new LifeEngine.Trigger("secret_admirer", 1, 0, -1)), fire(sim, 10));
        assertTrue(fire(sim, 11).isEmpty(), "cooldown");
    }

    @Test
    void rivalsAtTheSameWorkplaceFeud()
    {
        final LifeSim sim = sim();
        sim.people.set(3, new Person(3, false, false, "w1", "h3"));
        // Spec 3: Rival = Affinity -40 or lower with Respect 30 or more (TierRules).
        sim.force(1, 3, Stat.AFFINITY, -50f);
        sim.force(1, 3, Stat.RESPECT, 40f);
        assertEquals(List.of(new LifeEngine.Trigger("workplace_feud", 1, 3, -1)), fire(sim, 10));
        sim.people.set(3, new Person(3, false, false, "w3", "h3"));
        assertTrue(fire(sim, 10 + sim.tuning.feudCooldownDays).isEmpty(), "not when they no longer work together");
    }

    @Test
    void anEngagementWithTrustUnderFortyIsBroken()
    {
        final LifeSim sim = sim();
        sim.setBond(0, 1, RomanticState.ENGAGED);
        sim.force(0, 1, Stat.TRUST, 30f);
        sim.force(1, 0, Stat.TRUST, 60f);
        assertEquals(List.of(new LifeEngine.Trigger("broken_engagement", 0, 1, -1)), fire(sim, 10), "a is the one who trusts less");
        sim.force(0, 1, Stat.TRUST, 50f);
        assertTrue(fire(sim, 10 + sim.tuning.brokenEngagementCooldownDays).isEmpty());
    }

    @Test
    void mendingKeepsSomeoneOutOfRomanceUntilTheMarkRunsOut()
    {
        final LifeSim sim = sim();
        sim.setMark(LifeEngine.single("mend", 0), 17);
        sim.force(1, 0, Stat.ROMANCE, 60f);
        sim.force(3, 0, Stat.ROMANCE, 50f);
        assertTrue(fire(sim, 10).isEmpty(), "no triangle over someone who is mending");
        assertFalse(engine(sim).askToCourt(1, 0, 10, true), "no courtship either, even matchmade");
        engine(sim).daily(16);
        assertEquals(17L, sim.mark(LifeEngine.single("mend", 0), -1), "still mending on day 16");
        engine(sim).daily(17);
        assertEquals(-1L, sim.mark(LifeEngine.single("mend", 0), -1), "cleared on day 17");
        assertTrue(engine(sim).askToCourt(1, 0, 17, true));
        assertEquals(RomanticState.COURTING, sim.state(1, 0));
    }

    @Test
    void eventFrequencyZeroRaisesNothing()
    {
        final LifeSim sim = sim();
        sim.tuning.eventFrequency = 0f;
        sim.force(1, 0, Stat.ROMANCE, 60f);
        sim.force(3, 0, Stat.ROMANCE, 50f);
        assertTrue(fire(sim, 10).isEmpty());
    }
}
