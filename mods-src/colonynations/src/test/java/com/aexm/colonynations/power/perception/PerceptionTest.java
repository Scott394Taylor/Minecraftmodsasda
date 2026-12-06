package com.aexm.colonynations.power.perception;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ThreatDef;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.PowerRecord;
import com.aexm.colonynations.power.threat.ThreatDay;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Balance of Power Phase 2, perception (spec 04 section 2.1; docs/power/design.md section 10). */
class PerceptionTest
{
    private static final Content C = TestContent.get();
    private static final ThreatDef D = C.threat();

    private static Nation nation(final WorldState s, final String id)
    {
        final Nation n = new Nation();
        n.id = id;
        n.government = "monarchy";
        n.culture = "nordic";
        n.gov = new GovState();
        s.nations.put(id, n);
        return n;
    }

    private static PowerRecord record(final WorldState s, final String id, final double bop)
    {
        final PowerRecord r = new PowerRecord();
        r.day = 10;
        r.bop = bop;
        r.military = bop + 5;
        r.militaryMobilized = bop;
        r.diplomacy = bop - 5;
        r.economics = bop;
        s.power.put(id, r);
        return r;
    }

    private static Treaty treaty(final WorldState s, final String type, final String a, final String b)
    {
        final Treaty t = new Treaty();
        t.id = type + a + b;
        t.type = type;
        t.a = a;
        t.b = b;
        s.treaties.add(t);
        return t;
    }

    @Test
    void theShippedBandsAreTheSpecs()
    {
        assertEquals(0.40, D.band("none"), 1e-12);
        assertEquals(0.20, D.band("envoys"), 1e-12);
        assertEquals(0.15, D.band("trade"), 1e-12);
        assertEquals(0.05, D.band("alliance"), 1e-12);
        assertEquals(0.20, C.traitModifiers.get("paranoid").perception, 1e-12);
        assertEquals(-0.15, C.traitModifiers.get("ambitious").perception, 1e-12);
    }

    /** Spec 04 deliverable 5 "Error bands narrow with intelligence" (also a GameTest). */
    @Test
    void errorBandsNarrowWithIntelligence()
    {
        final WorldState s = new WorldState();
        nation(s, "a");
        nation(s, "b");
        final PowerRecord truth = record(s, "b", 60);
        final ThreatDay.World w0 = new ThreatDay.World(s, C, 10);
        final Estimate none = ThreatDay.perceive(w0, ThreatDay.Spies.NONE, s.nation("a"), "b");
        s.relationOrCreate("a", "b");
        final Estimate envoys = ThreatDay.perceive(new ThreatDay.World(s, C, 10), ThreatDay.Spies.NONE, s.nation("a"), "b");
        treaty(s, "trade_agreement", "a", "b");
        final Estimate trade = ThreatDay.perceive(new ThreatDay.World(s, C, 10), ThreatDay.Spies.NONE, s.nation("a"), "b");
        treaty(s, "alliance", "a", "b");
        final Estimate alliance = ThreatDay.perceive(new ThreatDay.World(s, C, 10), ThreatDay.Spies.NONE, s.nation("a"), "b");
        assertEquals(Intel.NONE, none.intel());
        assertEquals(Intel.ENVOYS, envoys.intel());
        assertEquals(Intel.TRADE, trade.intel());
        assertEquals(Intel.ALLIANCE, alliance.intel());
        // same observer, target and report period: same noise, so the width only follows the band
        assertTrue(none.bop().width() > envoys.bop().width(), none + " vs " + envoys);
        assertTrue(envoys.bop().width() > trade.bop().width(), envoys + " vs " + trade);
        assertTrue(trade.bop().width() > alliance.bop().width(), trade + " vs " + alliance);
        for (final Estimate e : new Estimate[] {none, envoys, trade, alliance})
        {
            assertTrue(e.bop().contains(truth.bop), "true BoP outside " + e.bop());
            assertTrue(e.military().contains(truth.military) && e.diplomacy().contains(truth.diplomacy) && e.economics().contains(truth.economics));
        }
        // a spy reported by another mod gives alliance-level intelligence without a treaty
        final WorldState s2 = new WorldState();
        nation(s2, "a");
        nation(s2, "b");
        record(s2, "b", 60);
        assertEquals(Intel.ALLIANCE, ThreatDay.perceive(new ThreatDay.World(s2, C, 10), (o, t) -> true, s2.nation("a"), "b").intel());
        // the own faction is exact
        record(s, "a", 40);
        final Estimate own = ThreatDay.perceive(new ThreatDay.World(s, C, 10), ThreatDay.Spies.NONE, s.nation("a"), "a");
        assertTrue(own.exact());
        assertEquals(0, own.bop().width(), 1e-12);
    }

    @Test
    void theTrueValueIsAlwaysInsideTheRangeWithoutBias()
    {
        final SplittableRandom rnd = new SplittableRandom(7);
        for (int i = 0; i < 20000; i++)
        {
            final double truth = rnd.nextDouble() * 100;
            final double band = new double[] {0.40, 0.20, 0.15, 0.05}[rnd.nextInt(4)];
            final Estimate.Range r = Perception.range(truth, band, 0, rnd.nextDouble() * 2 - 1);
            assertTrue(r.contains(truth), truth + " outside " + r + " at band " + band);
            assertTrue(r.low() >= 0 && r.high() <= 100 && r.low() <= r.mid() && r.mid() <= r.high());
        }
        // extremes of the noise: u = 1 puts the truth on the lower edge, u = -1 on the upper edge
        assertEquals(50, Perception.range(50, 0.2, 0, 1).low(), 0.01);
        assertEquals(50, Perception.range(50, 0.2, 0, -1).high(), 0.01);
    }

    @Test
    void biasedRulersMisjudgeRivalsButNotAllies()
    {
        final WorldState s = new WorldState();
        final Nation a = nation(s, "a");
        nation(s, "b");
        record(s, "b", 50);
        s.relationOrCreate("a", "b");
        final double plain = ThreatDay.perceive(new ThreatDay.World(s, C, 10), ThreatDay.Spies.NONE, a, "b").bop().mid();
        a.gov.leaderTraits.add("paranoid");
        final Estimate paranoid = ThreatDay.perceive(new ThreatDay.World(s, C, 10), ThreatDay.Spies.NONE, a, "b");
        assertEquals(0.20, paranoid.bias(), 1e-12);
        assertEquals(plain * 1.20, paranoid.bop().mid(), 0.02, "Paranoid sees rivals 20% stronger");
        a.gov.leaderTraits.set(0, "ambitious");
        final Estimate ambitious = ThreatDay.perceive(new ThreatDay.World(s, C, 10), ThreatDay.Spies.NONE, a, "b");
        assertEquals(-0.15, ambitious.bias(), 1e-12);
        assertEquals(plain * 0.85, ambitious.bop().mid(), 0.02, "Ambitious sees rivals 15% weaker");
        // an ally is judged fairly
        treaty(s, "defensive_pact", "a", "b");
        assertEquals(0, ThreatDay.perceive(new ThreatDay.World(s, C, 10), ThreatDay.Spies.NONE, a, "b").bias(), 1e-12);
        // a player faction has no ruler's bias
        a.kind = NationKind.PLAYER;
        s.treaties.clear();
        assertEquals(0, ThreatDay.perceive(new ThreatDay.World(s, C, 10), ThreatDay.Spies.NONE, a, "b").bias(), 1e-12);
    }

    @Test
    void anEstimateHoldsUntilTheNextReport()
    {
        final WorldState s = new WorldState();
        final Nation a = nation(s, "a");
        nation(s, "b");
        record(s, "b", 50);
        final double day10 = ThreatDay.perceive(new ThreatDay.World(s, C, 10), ThreatDay.Spies.NONE, a, "b").bop().mid();
        assertEquals(day10, ThreatDay.perceive(new ThreatDay.World(s, C, 19), ThreatDay.Spies.NONE, a, "b").bop().mid(), 1e-12);
        int changed = 0;
        for (long day = 20; day < 200; day += 10)
        {
            if (ThreatDay.perceive(new ThreatDay.World(s, C, day), ThreatDay.Spies.NONE, a, "b").bop().mid() != day10)
            {
                changed++;
            }
        }
        assertTrue(changed >= 15, "new reports redraw the error: " + changed + " of 18");
        // different observers err differently
        final Nation c = nation(s, "c");
        assertNotEquals(day10, ThreatDay.perceive(new ThreatDay.World(s, C, 10), ThreatDay.Spies.NONE, c, "b").bop().mid());
        // the noise is spread over [-1, 1]
        double lo = 1;
        double hi = -1;
        for (int i = 0; i < 1000; i++)
        {
            final double u = Perception.noise("o" + i, "t", "bop", 3);
            lo = Math.min(lo, u);
            hi = Math.max(hi, u);
            assertTrue(u >= -1 && u <= 1);
        }
        assertTrue(lo < -0.95 && hi > 0.95, lo + " .. " + hi);
    }
}
