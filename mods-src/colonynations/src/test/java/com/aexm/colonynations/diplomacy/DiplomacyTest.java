package com.aexm.colonynations.diplomacy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Nation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Worked examples of docs/03 ("Relations", "Standing", "Proposal evaluation"). */
class DiplomacyTest
{
    static Nation nation(final String id, final String culture, final String gov, final String... traits)
    {
        final Nation n = new Nation();
        n.id = id;
        n.culture = culture;
        n.government = gov;
        n.personalities = List.of(traits);
        return n;
    }

    static ProposalEvaluator.Context ctx(final double neediest, final String... treaties)
    {
        final Set<String> has = Set.of(treaties);
        return new ProposalEvaluator.Context()
        {
            public boolean hasTreaty(final String type)
            {
                return has.contains(type);
            }

            public boolean modLoaded(final String modId)
            {
                return false;
            }

            public double neediest()
            {
                return neediest;
            }
        };
    }

    @Test
    void modifiersDecayLinearlyOrHoldUntilExpiry()
    {
        final OpinionModifier gift = new OpinionModifier("gift", 20, 0, 20, OpinionModifier.Mode.DECAY);
        assertEquals(15, gift.valueAt(5), 1e-9);
        assertEquals(0, gift.valueAt(20), 1e-9);
        final OpinionModifier partner = new OpinionModifier("partner", 15, 0, 20, OpinionModifier.Mode.FIXED);
        assertEquals(15, partner.valueAt(19), 1e-9);
        assertEquals(1, partner.daysLeft(19));
        final OpinionModifier marriage = new OpinionModifier("marriage", 20, 0, -1, OpinionModifier.Mode.FIXED);
        assertEquals(20, marriage.valueAt(100000), 1e-9);
    }

    @Test
    void standingThresholdsAndTrustGates()
    {
        assertEquals(Standing.HOSTILE, Standing.of(-56, 50));
        assertEquals(Standing.UNFRIENDLY, Standing.of(-55, 50));
        assertEquals(Standing.UNFRIENDLY, Standing.of(-26, 50));
        assertEquals(Standing.COLD, Standing.of(-25, 50));
        assertEquals(Standing.COLD, Standing.of(-11, 50));
        assertEquals(Standing.NEUTRAL, Standing.of(-10, 50));
        assertEquals(Standing.NEUTRAL, Standing.of(9, 50));
        assertEquals(Standing.CORDIAL, Standing.of(10, 50));
        assertEquals(Standing.FRIENDLY, Standing.of(35, 50));
        assertEquals(7, Standing.values().length);
        assertEquals(-3, Standing.HOSTILE.level());
        assertEquals(3, Standing.ALLIED.level());
        assertEquals(Standing.FRIENDLY, Standing.of(75, 50), "Allied opinion but trust 50 < 60: capped at Friendly");
        assertEquals(Standing.CORDIAL, Standing.of(75, 30), "trust 30 < 40: capped at Cordial");
        assertEquals(Standing.ALLIED, Standing.of(75, 60));
    }

    @Test
    void baseOpinionWorkedExample()
    {
        final Content c = TestContent.get();
        final Nation a = nation("a", "valeborn", "monarchy", "peaceful", "mercantile");
        final Nation b = nation("b", "valeborn", "council", "pious", "scholarly");
        assertEquals(25, Relations.base(a, b, c), 1e-9);
    }

    @Test
    void trustMath()
    {
        final Relation r = new Relation();
        Relations.agreementKept(r);
        assertEquals(52.5, r.trust, 1e-9);
        Relations.agreementBroken(r, -25);
        assertEquals(27.5, r.trust, 1e-9);
        Relations.dailyDrift(r);
        assertEquals(27.6, r.trust, 1e-9);
    }

    @Test
    void acceptWorkedExample()
    {
        final Content c = TestContent.get();
        final Nation sun = nation("n", "sunreach", "merchant_republic", "mercantile", "opportunistic");
        final Relation r = new Relation();
        r.base = 20;
        final var res = ProposalEvaluator.evaluate(sun, c.treaties.get("trade_agreement"), r, 0, c, 1.0, ctx(0.5));
        assertTrue(res.accepted());
        assertEquals(16.24, res.terms(), 1e-9);
        assertEquals(5.0, res.relation(), 1e-9);
        assertEquals(4.0, res.needs(), 1e-9);
        assertEquals(2.0, res.risk(), 1e-9);
        assertEquals(17.24, res.utility(), 1e-9);
        assertEquals(1, res.hint());
    }

    @Test
    void refuseWorkedExampleGivesAReason()
    {
        final Content c = TestContent.get();
        final Nation stone = nation("n", "stonehold", "council", "isolationist", "proud");
        final Relation r = new Relation();
        final var res = ProposalEvaluator.evaluate(stone, c.treaties.get("open_borders"), r, 0, c, 1.0, ctx(0.2));
        assertFalse(res.accepted());
        assertEquals(-10.26, res.utility(), 1e-9);
        assertEquals(ProposalEvaluator.Reason.WANT_BETTER_TERMS, res.reason());
    }

    @Test
    void hardRequirementsComeFirst()
    {
        final Content c = TestContent.get();
        final Nation n = nation("n", "valeborn", "monarchy", "peaceful", "mercantile");
        final Relation r = new Relation();
        r.base = 80;
        r.trust = 70;
        assertEquals(ProposalEvaluator.Reason.MISSING_PREREQUISITE,
            ProposalEvaluator.evaluate(n, c.treaties.get("alliance"), r, 0, c, 1.0, ctx(0)).reason());
        assertTrue(ProposalEvaluator.evaluate(n, c.treaties.get("alliance"), r, 0, c, 1.0, ctx(0, "non_aggression")).accepted());
        assertEquals(ProposalEvaluator.Reason.MOD_MISSING,
            ProposalEvaluator.evaluate(n, c.treaties.get("marriage_alliance"), r, 0, c, 1.0, ctx(0)).reason());
        final Nation council = nation("c", "valeborn", "council", "peaceful", "mercantile");
        assertEquals(ProposalEvaluator.Reason.GOVERNMENT_FORBIDS,
            ProposalEvaluator.evaluate(council, c.treaties.get("marriage_alliance"), r, 0, c, 1.0, new ProposalEvaluator.Context()
            {
                public boolean hasTreaty(final String t)
                {
                    return false;
                }

                public boolean modLoaded(final String m)
                {
                    return true;
                }

                public double neediest()
                {
                    return 0;
                }
            }).reason());
        r.embargo = true;
        assertEquals(ProposalEvaluator.Reason.EMBARGO,
            ProposalEvaluator.evaluate(n, c.treaties.get("open_borders"), r, 0, c, 1.0, ctx(0)).reason());
    }
}
