package com.aexm.colonyminds.autonomy;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraitGeneratorTest
{
    @Test
    void generatedTraitsNeverContainExclusivePairs()
    {
        final Random random = new Random(42);
        for (int i = 0; i < 2000; i++)
        {
            assertConsistent(TraitGenerator.generate(random));
        }
    }

    @Test
    void inheritedTraitsNeverContainExclusivePairs()
    {
        final Random random = new Random(7);
        for (int i = 0; i < 2000; i++)
        {
            assertConsistent(TraitGenerator.inherit(TraitGenerator.generate(random), TraitGenerator.generate(random), random));
        }
    }

    private static void assertConsistent(final Map<Trait, Float> traits)
    {
        for (final Trait a : traits.keySet())
        {
            for (final Trait b : traits.keySet())
            {
                assertFalse(a.excludes(b), a + " excludes " + b);
            }
        }
        traits.values().forEach(v -> assertTrue(v > 0f && v <= 1f, "intensity out of range: " + v));
    }
}
