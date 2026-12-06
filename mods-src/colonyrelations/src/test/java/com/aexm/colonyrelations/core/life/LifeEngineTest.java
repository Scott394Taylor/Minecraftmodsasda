package com.aexm.colonyrelations.core.life;

import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Trait;
import com.aexm.colonyrelations.core.life.LifeView.Person;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The citizen life-path rules, run without the game ({@link LifeSim} stands in for the colony).
 * <p>
 * {@link #fortyCitizensProduceAMarriageWithinTwentyDays} is the Phase 2 exit criterion in its testable form: the
 * same rules and numbers the game uses, 40 adults, 20 in-game days, nobody answering any event.
 */
class LifeEngineTest
{
    private static final int SEEDS = 50;

    @Test
    void fortyCitizensProduceAMarriageWithinTwentyDays()
    {
        final List<Long> firstMarriage = new ArrayList<>();
        int without = 0;
        for (int seed = 0; seed < SEEDS; seed++)
        {
            final LifeSim sim = new LifeSim(1000 + seed, 40, 0);
            sim.runDays(20);
            if (sim.firstMarriageDay < 0)
            {
                without++;
            }
            else
            {
                firstMarriage.add(sim.firstMarriageDay);
            }
        }
        firstMarriage.sort(null);
        System.out.println("[colonyrelations-test] 40 adults, 20 days, " + SEEDS + " colonies: " + without + " without a marriage; first-marriage days "
            + firstMarriage);
        assertEquals(0, without, "colonies with no marriage after 20 days");
    }

    /** The same check with the worst case for meeting people: no Familiarity from working or living together. */
    @Test
    void marriagesAlsoHappenWhenTheColonyIsNotLoaded()
    {
        int without = 0;
        for (int seed = 0; seed < SEEDS; seed++)
        {
            final LifeSim sim = new LifeSim(2000 + seed, 40, 0);
            sim.ambientOn = false;
            sim.runDays(20);
            without += sim.firstMarriageDay < 0 ? 1 : 0;
        }
        assertEquals(0, without, "colonies with no marriage after 20 days");
    }

    @Test
    void childrenNeverTakePartInRomance()
    {
        for (int seed = 0; seed < 20; seed++)
        {
            final LifeSim sim = new LifeSim(seed, 30, 10);
            sim.runDays(30);
            assertFalse(sim.anyChildRomance(), "seed " + seed);
            // Their parents (fixture: citizens 0 and 1) are family to every child and never paired with one.
            for (final Person p : sim.people)
            {
                if (p.child())
                {
                    assertEquals(RomanticState.NONE, sim.state(0, p.id()));
                    assertEquals(0f, sim.get(p.id(), 0, Stat.ROMANCE), 1e-6);
                }
            }
        }
    }

    @Test
    void oneRomanticPartnerAtATimeAndPairingRuleHolds()
    {
        for (int seed = 0; seed < 20; seed++)
        {
            final LifeSim sim = new LifeSim(seed, 40, 0);
            sim.runDays(30);
            for (final Person a : sim.people)
            {
                int partners = 0;
                for (final Person b : sim.people)
                {
                    if (a.id() != b.id() && sim.state(a.id(), b.id()).exclusive())
                    {
                        partners++;
                        assertEquals(sim.state(a.id(), b.id()), sim.state(b.id(), a.id()), "bond is mutual");
                        assertTrue(a.female() != b.female(), "default pairing is one woman and one man");
                    }
                }
                assertTrue(partners <= 1, "citizen " + a.id() + " has " + partners + " partners (seed " + seed + ")");
            }
        }
    }

    @Test
    void anyPairingAllowsSameSexCouples()
    {
        int sameSex = 0;
        for (int seed = 0; seed < 10; seed++)
        {
            final LifeSim sim = new LifeSim(seed, 40, 0);
            sim.tuning.pairing = LifeTuning.Pairing.ANY;
            sim.runDays(20);
            for (final Person a : sim.people)
            {
                for (final Person b : sim.people)
                {
                    if (a.id() < b.id() && sim.state(a.id(), b.id()).exclusive() && a.female() == b.female())
                    {
                        sameSex++;
                    }
                }
            }
        }
        assertTrue(sameSex > 0, "citizenPairing=ANY should produce some same-sex couples in 10 colonies");
    }

    @Test
    void switchesTurnRomanceAndMarriageOff()
    {
        final LifeSim noRomance = new LifeSim(7, 40, 0);
        noRomance.tuning.enableRomance = false;
        noRomance.runDays(20);
        assertEquals(0, noRomance.pairsIn(RomanticState.COURTING) + noRomance.pairsIn(RomanticState.ENGAGED) + noRomance.pairsIn(RomanticState.MARRIED));

        final LifeSim noMarriage = new LifeSim(7, 40, 0);
        noMarriage.tuning.enableMarriage = false;
        noMarriage.runDays(20);
        assertEquals(0, noMarriage.marriages);
        assertEquals(0, noMarriage.pairsIn(RomanticState.ENGAGED));
        assertTrue(noMarriage.pairsIn(RomanticState.COURTING) > 0, "courtship still happens");
    }

    /** Phase 3 shared rule: like a player, a citizen proposes only with a real Wedding Ring unless ringlessProposals is on. */
    @Test
    void aRingIsNeededUnlessRinglessProposalsIsOn()
    {
        final LifeSim delivered = new LifeSim(11, 40, 0);
        delivered.runDays(20);
        assertTrue(delivered.signals.getOrDefault(LifeSignal.ENGAGED, 0) > 0);
        assertEquals(0, (int) delivered.signals.getOrDefault(LifeSignal.ENGAGED_NO_RING, 0));

        final LifeSim never = new LifeSim(11, 40, 0);
        never.ringDeliveryDays = 99;
        never.runDays(20);
        assertEquals(0, (int) never.signals.getOrDefault(LifeSignal.ENGAGED, 0));
        assertEquals(0, (int) never.signals.getOrDefault(LifeSignal.ENGAGED_NO_RING, 0));
        assertEquals(0, never.marriages);
        assertTrue(never.signals.getOrDefault(LifeSignal.RING_WANTED, 0) > 0);

        final LifeSim ringless = new LifeSim(11, 40, 0);
        ringless.ringDeliveryDays = 99;
        ringless.tuning.ringlessProposals = true;
        ringless.runDays(20);
        assertTrue(ringless.signals.getOrDefault(LifeSignal.ENGAGED_NO_RING, 0) > 0);
    }

    /** Phase 3 shared rule: no citizen ever proposes before the other's Romance is 75 and Trust 65 toward them. */
    @Test
    void citizensOnlyStepForwardWhenTheSharedGatesAreOpen()
    {
        final LifeTuning t = LifeTuning.defaults();
        for (int seed = 0; seed < 10; seed++)
        {
            final LifeSim sim = new LifeSim(3000 + seed, 40, 0)
            {
                @Override
                public boolean setBond(final int a, final int b, final RomanticState state)
                {
                    if (state == RomanticState.COURTING)
                    {
                        // The one asked (b) had Romance 40 toward the asker.
                        assertTrue(get(b, a, Stat.ROMANCE) >= t.courtMinRomance, "courted below Romance 40");
                    }
                    if (state == RomanticState.ENGAGED)
                    {
                        assertTrue(get(b, a, Stat.ROMANCE) >= t.proposeMinRomance && get(b, a, Stat.TRUST) >= t.proposeMinTrust,
                            "engaged below Romance 75 / Trust 65");
                    }
                    return super.setBond(a, b, state);
                }
            };
            sim.runDays(20);
        }
    }

    // ---- the spec's formulas, on fixed numbers -----------------------------------------------------------------------

    /** Two adults with hand-set stats and no traits (so no harmonizing pairs: h = 0). */
    private static final class Fixed implements Relations, LifeView
    {
        final Map<String, Float> stats = new HashMap<>();
        final List<Trait> traitsOfBoth = new ArrayList<>();

        void put(final int from, final int to, final Stat stat, final float value)
        {
            stats.put(from + ">" + to + ":" + stat, value);
        }

        @Override
        public float get(final int from, final int to, final Stat stat)
        {
            return stats.getOrDefault(from + ">" + to + ":" + stat, 0f);
        }

        @Override
        public float modify(final int from, final int to, final Stat stat, final float amount, final String reason)
        {
            put(from, to, stat, get(from, to, stat) + amount);
            return amount;
        }

        @Override
        public RomanticState state(final int from, final int to)
        {
            return RomanticState.NONE;
        }

        @Override
        public boolean setBond(final int a, final int b, final RomanticState state)
        {
            return true;
        }

        @Override
        public void remember(final int from, final int to, final String eventId, final int valence, final boolean permanent)
        {
            // not needed
        }

        @Override
        public List<Integer> known(final int from)
        {
            return List.of(from == 1 ? 2 : 1);
        }

        @Override
        public List<Trait> traits(final int citizenId)
        {
            return traitsOfBoth;
        }

        @Override
        public long mark(final String key, final long fallback)
        {
            return fallback;
        }

        @Override
        public void setMark(final String key, final long value)
        {
            // not needed
        }

        @Override
        public void clearMark(final String key)
        {
            // not needed
        }

        @Override
        public List<Person> people()
        {
            return List.of(new Person(1, false, true, null, "h"), new Person(2, false, false, null, "h"));
        }

        @Override
        public boolean related(final int a, final int b)
        {
            return false;
        }
    }

    private static LifeEngine engine(final Fixed fixed)
    {
        return new LifeEngine(fixed, fixed, LifeTuning.defaults(), new Random(1), (signal, a, b) -> { });
    }

    @Test
    void flirtChanceFollowsTheSpecFormula()
    {
        final Fixed f = new Fixed();
        f.put(2, 1, Stat.AFFINITY, 40);
        f.put(2, 1, Stat.ROMANCE, 25);
        f.put(2, 1, Stat.TENSION, 20);
        // 0.20 + 40/200 + 25/250 + 0.10*0 - 20/200 = 0.40
        assertEquals(0.40f, engine(f).flirtChance(1, 2), 1e-5);
        f.put(2, 1, Stat.AFFINITY, -100);
        f.put(2, 1, Stat.TENSION, 100);
        assertEquals(0.05f, engine(f).flirtChance(1, 2), 1e-5, "floor");
        f.put(2, 1, Stat.AFFINITY, 100);
        f.put(2, 1, Stat.ROMANCE, 100);
        f.put(2, 1, Stat.TENSION, 0);
        assertEquals(0.90f, engine(f).flirtChance(1, 2), 1e-5, "cap");
    }

    @Test
    void courtshipChanceFollowsTheSpecFormula()
    {
        final Fixed f = new Fixed();
        f.put(2, 1, Stat.AFFINITY, 40);
        // 30% + (40 / 2)% + 10% * 0 = 50%
        assertEquals(0.50f, engine(f).courtChance(1, 2), 1e-5);
        f.put(2, 1, Stat.AFFINITY, 100);
        // 30% + 50% = 80%, under the 90% cap
        assertEquals(0.80f, engine(f).courtChance(1, 2), 1e-5);
    }

    @Test
    void proposalChanceFollowsTheSpecFormulaAndARingHelps()
    {
        final Fixed f = new Fixed();
        f.put(2, 1, Stat.ROMANCE, 85);
        f.put(2, 1, Stat.TRUST, 80);
        // 0.30 + 0.5*(85-70)/30 + 0.3*(80-60)/40 = 0.30 + 0.25 + 0.15 = 0.70
        assertEquals(0.70f, engine(f).proposalChance(1, 2, true), 1e-5);
        assertEquals(0.55f, engine(f).proposalChance(1, 2, false), 1e-5, "0.15 less without a ring");
        f.put(2, 1, Stat.ROMANCE, 100);
        f.put(2, 1, Stat.TRUST, 100);
        assertEquals(0.95f, engine(f).proposalChance(1, 2, true), 1e-5, "cap");
    }

    @Test
    void reconcileChanceUsesBothSides()
    {
        final Fixed f = new Fixed();
        for (final int[] pair : new int[][] {{1, 2}, {2, 1}})
        {
            f.put(pair[0], pair[1], Stat.AFFINITY, 40);
            f.put(pair[0], pair[1], Stat.TRUST, 60);
            f.put(pair[0], pair[1], Stat.TENSION, 30);
        }
        // 0.25 + 40/200 + 60/200 - 30/100 = 0.45
        assertEquals(0.45f, engine(f).reconcileChance(1, 2), 1e-5);
    }
}
