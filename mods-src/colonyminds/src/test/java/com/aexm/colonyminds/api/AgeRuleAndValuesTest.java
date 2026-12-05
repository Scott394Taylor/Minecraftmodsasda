package com.aexm.colonyminds.api;

import com.aexm.colonyminds.api.relationship.AgeRule;
import com.aexm.colonyminds.api.relationship.RelationshipDelta;
import com.aexm.colonyminds.api.relationship.RelationshipKey;
import com.aexm.colonyminds.api.relationship.RelationshipValues;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The age rule is non-negotiable (docs C2): these tests pin it down. */
class AgeRuleAndValuesTest
{
    @Test
    void romanceOnlyBetweenTwoUnrelatedAdults()
    {
        assertTrue(AgeRule.romanceAllowed(false, false, false));
        assertFalse(AgeRule.romanceAllowed(true, false, false));
        assertFalse(AgeRule.romanceAllowed(false, true, false));
        assertFalse(AgeRule.romanceAllowed(true, true, false));
        assertFalse(AgeRule.romanceAllowed(false, false, true));
    }

    @Test
    void rivalryOnlyWithinTheSameAgeGroup()
    {
        assertTrue(AgeRule.rivalryAllowed(false, false));
        assertTrue(AgeRule.rivalryAllowed(true, true));
        assertFalse(AgeRule.rivalryAllowed(true, false));
    }

    @Test
    void romanceDeltaIsDroppedWhenNotAllowed()
    {
        final RelationshipValues v = RelationshipValues.ZERO.plus(RelationshipDelta.of(5, 5, 5, 0, 50), false);
        assertEquals(0f, v.romance());
        assertEquals(5f, v.familiarity());
    }

    @Test
    void valuesAreClampedToTheirRanges()
    {
        final RelationshipValues v = RelationshipValues.ZERO.plus(RelationshipDelta.of(500, -500, 500, 500, 500), true);
        assertEquals(100f, v.familiarity());
        assertEquals(-100f, v.affinity());
        assertEquals(100f, v.trust());
        assertEquals(100f, v.romance());
    }

    @Test
    void keysAreOrderIndependentAndRoundTrip()
    {
        assertEquals(RelationshipKey.of(3, 9), RelationshipKey.of(9, 3));
        final RelationshipKey k = RelationshipKey.of(12, 4);
        assertEquals(k, RelationshipKey.unpack(k.pack()));
        assertEquals(12, k.other(4));
        assertTrue(k.involves(12));
        assertFalse(k.involves(5));
    }
}
