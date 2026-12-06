package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.api.Trait;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Weighted trait rolls (spec section 4): two distinct traits at spawn; children take one trait from a random
 * parent and roll the other.
 */
public final class TraitRoller
{
    private TraitRoller()
    {
    }

    public static List<Trait> roll(final Map<Trait, Integer> weights, final Random random)
    {
        final Trait first = pick(weights, random, null);
        final Trait second = pick(weights, random, first);
        return List.of(first, second);
    }

    /**
     * @param parents trait lists of the known parents (may be empty, then this is a normal roll).
     */
    public static List<Trait> inherit(final List<List<Trait>> parents, final Map<Trait, Integer> weights, final Random random)
    {
        final List<List<Trait>> usable = new ArrayList<>();
        for (final List<Trait> p : parents)
        {
            if (p != null && !p.isEmpty())
            {
                usable.add(p);
            }
        }
        if (usable.isEmpty())
        {
            return roll(weights, random);
        }
        final List<Trait> parent = usable.get(random.nextInt(usable.size()));
        final Trait inherited = parent.get(random.nextInt(parent.size()));
        return List.of(inherited, pick(weights, random, inherited));
    }

    private static Trait pick(final Map<Trait, Integer> weights, final Random random, final Trait exclude)
    {
        int total = 0;
        for (final Trait t : Trait.values())
        {
            if (t != exclude)
            {
                total += Math.max(0, weights.getOrDefault(t, 1));
            }
        }
        if (total <= 0)
        {
            // All weights zero: fall back to uniform so a bad datapack never breaks spawning.
            final List<Trait> all = new ArrayList<>(List.of(Trait.values()));
            all.remove(exclude);
            return all.get(random.nextInt(all.size()));
        }
        int r = random.nextInt(total);
        for (final Trait t : Trait.values())
        {
            if (t == exclude)
            {
                continue;
            }
            r -= Math.max(0, weights.getOrDefault(t, 1));
            if (r < 0)
            {
                return t;
            }
        }
        throw new IllegalStateException("unreachable");
    }
}
