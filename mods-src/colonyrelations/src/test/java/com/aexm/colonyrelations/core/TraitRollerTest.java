package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.api.Trait;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraitRollerTest
{
    @Test
    void twoDistinctTraits()
    {
        final Random random = new Random(42);
        for (int i = 0; i < 500; i++)
        {
            final List<Trait> t = TraitRoller.roll(Map.of(), random);
            assertEquals(2, t.size());
            assertNotEquals(t.get(0), t.get(1));
        }
    }

    @Test
    void zeroWeightNeverRolledUnlessAllZero()
    {
        final Map<Trait, Integer> w = new EnumMap<>(Trait.class);
        for (final Trait t : Trait.values())
        {
            w.put(t, 0);
        }
        w.put(Trait.WARM, 5);
        w.put(Trait.LOYAL, 5);
        final Random random = new Random(7);
        for (int i = 0; i < 200; i++)
        {
            final List<Trait> t = TraitRoller.roll(w, random);
            assertTrue(t.contains(Trait.WARM) && t.contains(Trait.LOYAL));
        }
    }

    @Test
    void childInheritsOneParentTrait()
    {
        final Random random = new Random(3);
        final List<Trait> mum = List.of(Trait.WARM, Trait.PROUD);
        final List<Trait> dad = List.of(Trait.GENTLE, Trait.STUBBORN);
        for (int i = 0; i < 300; i++)
        {
            final List<Trait> child = TraitRoller.inherit(List.of(mum, dad), Map.of(), random);
            assertTrue(mum.contains(child.get(0)) || dad.contains(child.get(0)));
            assertNotEquals(child.get(0), child.get(1));
        }
    }
}
