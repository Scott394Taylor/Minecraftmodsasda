package com.aexm.colonynations.event;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.EncounterDef;
import com.aexm.colonynations.diplomacy.Reputation;
import com.aexm.colonynations.diplomacy.Reputations;
import com.aexm.colonynations.diplomacy.Standing;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EncounterTest
{
    private static EncounterDef.Option option(final EncounterDef e, final String id)
    {
        return e.options.stream().filter(o -> o.id.equals(id)).findFirst().orElseThrow();
    }

    @Test
    void workedExampleMarket()
    {
        final Content c = TestContent.get();
        final EncounterDef market = c.encounters.get("market_haggle");
        assertNotNull(market);
        assertEquals(6, Encounters.delta(c.cultures.get("sunreach"), option(market, "haggle_hard")));
        assertEquals(-2, Encounters.delta(c.cultures.get("valeborn"), option(market, "haggle_hard")));
        assertEquals(8, Encounters.delta(c.cultures.get("valeborn"), option(market, "pay_full")));
        assertEquals(-2, Encounters.delta(c.cultures.get("northfolk"), option(market, "pay_full")));
        assertEquals(Encounters.Reaction.BAD, Encounters.reaction(-2));
        assertEquals(Encounters.Reaction.NEUTRAL, Encounters.reaction(1));
        assertEquals(Encounters.Reaction.GOOD, Encounters.reaction(2));
    }

    @Test
    void rightAnswerDependsOnCultureEverywhere()
    {
        final Content c = TestContent.get();
        assertTrue(c.encounters.size() >= 12, "at least 12 conversations");
        for (final EncounterDef e : c.encounters.values())
        {
            for (final CultureDef culture : c.cultures.values())
            {
                int best = Integer.MIN_VALUE;
                int worst = Integer.MAX_VALUE;
                for (final EncounterDef.Option o : e.options)
                {
                    best = Math.max(best, Encounters.delta(culture, o));
                    worst = Math.min(worst, Encounters.delta(culture, o));
                }
                assertTrue(best >= 2, e.id + ": " + culture.id + " likes no answer");
                assertTrue(worst <= -2, e.id + ": " + culture.id + " dislikes no answer");
            }
        }
    }

    @Test
    void answeringChangesReputationOncePerDay()
    {
        final Content c = TestContent.get();
        final EncounterDef market = c.encounters.get("market_haggle");
        final CultureDef sunreach = c.cultures.get("sunreach");
        final Reputation r = new Reputation();
        assertTrue(Encounters.canTalk(r, 0));
        final Encounters.Outcome o = Encounters.answer(r, sunreach, market, option(market, "haggle_hard"), 0);
        assertEquals(6, o.delta());
        assertEquals(Encounters.Reaction.GOOD, o.reaction());
        assertEquals(6, Reputations.own(r, 0), 1e-9);
        assertEquals(51, r.trust, 1e-9);
        assertFalse(Encounters.canTalk(r, 0));
        assertTrue(Encounters.canTalk(r, 1));
        assertEquals("thrift", Encounters.lesson(sunreach, option(market, "haggle_hard"), o.reaction()));
        assertEquals("mockery", Encounters.lesson(sunreach, option(market, "mock_price"), Encounters.Reaction.BAD));
        assertNull(Encounters.lesson(sunreach, option(market, "honest_price"), Encounters.Reaction.NEUTRAL));
    }

    @Test
    void pickRespectsStandingAndAvoidsRepeats()
    {
        final Content c = TestContent.get();
        final Reputation r = new Reputation();
        final SplittableRandom rng = new SplittableRandom(3);
        assertNull(Encounters.pick(c, r, Standing.HOSTILE, rng));
        for (int i = 0; i < 50; i++)
        {
            final EncounterDef e = Encounters.pick(c, r, Standing.UNFRIENDLY, rng);
            assertEquals("unfriendly", e.minStanding, e.id);
        }
        final Set<String> seen = new HashSet<>();
        for (int day = 0; day < 6; day++)
        {
            final EncounterDef e = Encounters.pick(c, r, Standing.ALLIED, rng);
            assertTrue(seen.add(e.id), "repeated " + e.id + " within 6 conversations");
            Encounters.answer(r, c.cultures.get("valeborn"), e, e.options.get(0), day);
        }
    }
}
