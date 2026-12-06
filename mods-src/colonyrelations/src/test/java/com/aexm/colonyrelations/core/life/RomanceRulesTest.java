package com.aexm.colonyrelations.core.life;

import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Tier;
import com.aexm.colonyrelations.api.Trait;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The shared romance rules (Phase 3): spec 6 gates and the chance formulas, on fixed numbers. */
class RomanceRulesTest
{
    private static final LifeTuning T = LifeTuning.defaults();

    private static RomanceRules.Feelings f(final Tier tier, final RomanticState state, final float aff, final float trust, final float rom, final float ten)
    {
        return new RomanceRules.Feelings(tier, state, aff, trust, rom, ten, 0);
    }

    @Test
    void gatesFollowSpecSectionSix()
    {
        assertEquals("need_friend", RomanceRules.lock(RomanceRules.Step.FLIRT, f(Tier.ACQUAINTANCE, RomanticState.NONE, 20, 0, 0, 0), T).key());
        assertNull(RomanceRules.lock(RomanceRules.Step.FLIRT, f(Tier.FRIEND, RomanticState.NONE, 30, 0, 0, 0), T));
        assertNull(RomanceRules.lock(RomanceRules.Step.FLIRT, f(Tier.CONFIDANT, RomanticState.NONE, 90, 80, 0, 0), T));

        assertEquals("need_interested", RomanceRules.lock(RomanceRules.Step.DATE, f(Tier.FRIEND, RomanticState.NONE, 40, 0, 15, 0), T).key());
        assertNull(RomanceRules.lock(RomanceRules.Step.DATE, f(Tier.FRIEND, RomanticState.INTERESTED, 40, 0, 20, 0), T));
        assertNull(RomanceRules.lock(RomanceRules.Step.DATE, f(Tier.FRIEND, RomanticState.MARRIED, 40, 0, 20, 0), T));
        assertNotNull(RomanceRules.lock(RomanceRules.Step.DATE, f(Tier.FRIEND, RomanticState.SEPARATED, 40, 0, 50, 0), T));

        assertEquals("need_romance", RomanceRules.lock(RomanceRules.Step.COURT, f(Tier.FRIEND, RomanticState.INTERESTED, 40, 0, 39, 0), T).key());
        assertNull(RomanceRules.lock(RomanceRules.Step.COURT, f(Tier.FRIEND, RomanticState.INTERESTED, 40, 0, 40, 0), T));
        assertEquals("already_courting", RomanceRules.lock(RomanceRules.Step.COURT, f(Tier.FRIEND, RomanticState.COURTING, 40, 0, 60, 0), T).key());

        assertEquals("need_courting", RomanceRules.lock(RomanceRules.Step.PROPOSE, f(Tier.FRIEND, RomanticState.INTERESTED, 40, 90, 90, 0), T).key());
        final RomanceRules.Lock romance = RomanceRules.lock(RomanceRules.Step.PROPOSE, f(Tier.FRIEND, RomanticState.COURTING, 40, 90, 74, 0), T);
        assertEquals("need_romance", romance.key());
        assertEquals(75, romance.need());
        final RomanceRules.Lock trust = RomanceRules.lock(RomanceRules.Step.PROPOSE, f(Tier.FRIEND, RomanticState.COURTING, 40, 64, 80, 0), T);
        assertEquals("need_trust", trust.key());
        assertEquals(65, trust.need());
        assertNull(RomanceRules.lock(RomanceRules.Step.PROPOSE, f(Tier.FRIEND, RomanticState.COURTING, 40, 65, 75, 0), T));
    }

    @Test
    void chancesFollowTheirFormulas()
    {
        // Flirt: 0.20 + 40/200 + 25/250 + 0.10*1 - 20/200 = 0.50
        assertEquals(0.50f, RomanceRules.flirtChance(new RomanceRules.Feelings(Tier.FRIEND, RomanticState.NONE, 40, 0, 25, 20, 1)), 1e-5);
        // Date: 0.35 + 20/100 + 30/200 - 0/100 = 0.70
        assertEquals(0.70f, RomanceRules.dateChance(f(Tier.FRIEND, RomanticState.INTERESTED, 30, 0, 20, 0)), 1e-5);
        assertEquals(0.10f, RomanceRules.dateChance(f(Tier.FRIEND, RomanticState.INTERESTED, -100, 0, 0, 100)), 1e-5, "floor");
        assertEquals(0.95f, RomanceRules.dateChance(f(Tier.FRIEND, RomanticState.COURTING, 100, 0, 100, 0)), 1e-5, "cap");
        // Court: 0.30 + 50/200 + 0.10*2 = 0.75
        assertEquals(0.75f, RomanceRules.courtChance(new RomanceRules.Feelings(Tier.FRIEND, RomanticState.INTERESTED, 50, 0, 40, 0, 2), T), 1e-5);
        // Proposal at the gate (R 75, Trust 65) with a ring: 0.30 + 0.5*5/30 + 0.3*5/40 = 0.42083
        assertEquals(0.420833f, RomanceRules.proposalChance(f(Tier.FRIEND, RomanticState.COURTING, 40, 65, 75, 0), true, T), 1e-5);
    }

    @Test
    void topicsFitByTraitAndEveryTraitHasAMatch()
    {
        final RomanceRules.Prompt stars = RomanceRules.prompt("stars");
        assertEquals(RomanceRules.Fit.MATCH, stars.fit(List.of(Trait.ROMANTIC, Trait.PROUD)));
        assertEquals(RomanceRules.Fit.CLASH, stars.fit(List.of(Trait.PRACTICAL, Trait.PROUD)));
        assertEquals(RomanceRules.Fit.NEUTRAL, stars.fit(List.of(Trait.ROMANTIC, Trait.PRACTICAL)), "one match and one clash cancel");
        assertEquals(RomanceRules.Fit.NEUTRAL, stars.fit(List.of(Trait.CHEERFUL, Trait.LOYAL)));
        final Set<Trait> matched = EnumSet.noneOf(Trait.class);
        RomanceRules.PROMPTS.forEach(p -> matched.addAll(p.match()));
        assertEquals(EnumSet.allOf(Trait.class), matched);
        assertEquals(6f, RomanceRules.promptRomance(RomanceRules.Fit.MATCH, T));
        assertEquals(1f, RomanceRules.promptRomance(RomanceRules.Fit.CLASH, T));
        assertEquals(5f, RomanceRules.promptTension(RomanceRules.Fit.CLASH, T));
        assertEquals(0f, RomanceRules.promptTension(RomanceRules.Fit.MATCH, T));
    }

    @Test
    void aDateOffersFourDifferentTopicsAndACitizenWhoKnowsTheOtherPicksWell()
    {
        final Random rnd = new Random(5);
        for (int i = 0; i < 50; i++)
        {
            final List<RomanceRules.Prompt> offered = RomanceRules.offer(rnd);
            assertEquals(4, offered.size());
            assertEquals(4, Set.copyOf(offered).size());
            final List<Trait> partner = List.of(Trait.CHEERFUL, Trait.WARM);
            final boolean anyMatch = offered.stream().anyMatch(p -> p.fit(partner) == RomanceRules.Fit.MATCH);
            final RomanceRules.Prompt pick = RomanceRules.npcPick(offered, partner, 100f, rnd);
            assertTrue(!anyMatch || pick.fit(partner) == RomanceRules.Fit.MATCH, "Familiarity 100 always finds a matching topic");
        }
    }
}
