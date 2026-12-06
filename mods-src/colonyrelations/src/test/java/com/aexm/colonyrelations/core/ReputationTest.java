package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.api.Trait;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Phase 4 Reputation profile (spec 4): the top profile, and who gains Loyalty faster because of it. */
class ReputationTest
{
    private static Map<Reputation.Profile, Integer> points(final int just, final int merciful, final int strict, final int generous, final int romantic)
    {
        final Map<Reputation.Profile, Integer> out = new EnumMap<>(Reputation.Profile.class);
        out.put(Reputation.Profile.JUST, just);
        out.put(Reputation.Profile.MERCIFUL, merciful);
        out.put(Reputation.Profile.STRICT, strict);
        out.put(Reputation.Profile.GENEROUS, generous);
        out.put(Reputation.Profile.ROMANTIC, romantic);
        return out;
    }

    @Test
    void topIsTheMostPointsAboveZeroFirstOnATie()
    {
        assertNull(Reputation.top(points(0, 0, 0, 0, 0)));
        assertNull(Reputation.top(points(-2, 0, -1, 0, 0)), "negative points make no profile");
        assertEquals(Reputation.Profile.STRICT, Reputation.top(points(2, 1, 5, 0, 3)));
        assertEquals(Reputation.Profile.MERCIFUL, Reputation.top(points(0, 4, 4, 0, 0)), "tie: first in the list");
    }

    @Test
    void citizensWhoFavourTheTopProfileGainLoyaltyTwentyPercentFaster()
    {
        final Map<Reputation.Profile, Integer> strict = points(0, 1, 6, 0, 0);
        // Spec 4's example: Loyal and Proud favour Strict; Gentle and Warm favour Merciful.
        assertEquals(1.2f, Reputation.loyaltyMultiplier(List.of(Trait.LOYAL, Trait.CHEERFUL), strict), 1e-6);
        assertEquals(1.2f, Reputation.loyaltyMultiplier(List.of(Trait.PROUD), strict), 1e-6);
        assertEquals(1f, Reputation.loyaltyMultiplier(List.of(Trait.GENTLE, Trait.WARM), strict), 1e-6);
        assertEquals(1.2f, Reputation.loyaltyMultiplier(List.of(Trait.WARM), points(0, 3, 1, 0, 0)), 1e-6);
        assertEquals(1f, Reputation.loyaltyMultiplier(List.of(Trait.LOYAL), points(0, 0, 0, 0, 0)), 1e-6);
    }

    @Test
    void everyTraitFavoursAtMostOneProfileAndIdsRoundTrip()
    {
        for (final Trait trait : Trait.values())
        {
            int favoured = 0;
            for (final Reputation.Profile p : Reputation.Profile.values())
            {
                favoured += p.favouredBy().contains(trait) ? 1 : 0;
            }
            assertEquals(true, favoured <= 1, trait + " favours " + favoured + " profiles");
        }
        for (final Reputation.Profile p : Reputation.Profile.values())
        {
            assertEquals(p, Reputation.Profile.byId(p.id()));
        }
        assertEquals(Reputation.Profile.ROMANTIC, Reputation.Profile.byId("romantic_minded"), "the spec's name works too");
        assertNull(Reputation.Profile.byId("cruel"));
    }
}
