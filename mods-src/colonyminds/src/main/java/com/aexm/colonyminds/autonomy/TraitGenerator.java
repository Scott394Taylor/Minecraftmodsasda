package com.aexm.colonyminds.autonomy;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Generates and inherits trait sets (docs/03-workstream-b-autonomy.md, B1). Pure Java.
 */
public final class TraitGenerator
{
    public static final double INHERIT_CHANCE = 0.4;

    private TraitGenerator()
    {
    }

    /** k = 2 (60%) or 3 (40%) random non-conflicting traits, intensity 0.5..1.0. */
    public static Map<Trait, Float> generate(final Random random)
    {
        return fill(new EnumMap<>(Trait.class), random.nextDouble() < 0.6 ? 2 : 3, random);
    }

    /** Each parent trait is copied with probability 0.4 (intensity ± 0.1), then filled up to k. */
    public static Map<Trait, Float> inherit(final Map<Trait, Float> parentA, final Map<Trait, Float> parentB, final Random random)
    {
        final Map<Trait, Float> out = new EnumMap<>(Trait.class);
        final int k = random.nextDouble() < 0.6 ? 2 : 3;
        for (final Map<Trait, Float> parent : List.of(parentA, parentB))
        {
            for (final Map.Entry<Trait, Float> e : parent.entrySet())
            {
                if (out.size() < k && random.nextDouble() < INHERIT_CHANCE && canAdd(out, e.getKey()))
                {
                    final float intensity = (float) Math.max(0.5, Math.min(1.0, e.getValue() + (random.nextDouble() * 0.2 - 0.1)));
                    out.put(e.getKey(), intensity);
                }
            }
        }
        return fill(out, k, random);
    }

    public static boolean canAdd(final Map<Trait, Float> current, final Trait candidate)
    {
        if (current.containsKey(candidate))
        {
            return false;
        }
        for (final Trait t : current.keySet())
        {
            if (t.excludes(candidate))
            {
                return false;
            }
        }
        return true;
    }

    private static Map<Trait, Float> fill(final Map<Trait, Float> out, final int k, final Random random)
    {
        while (out.size() < k)
        {
            final List<Trait> options = new ArrayList<>();
            for (final Trait t : Trait.values())
            {
                if (canAdd(out, t))
                {
                    options.add(t);
                }
            }
            if (options.isEmpty())
            {
                break;
            }
            out.put(options.get(random.nextInt(options.size())), (float) (0.5 + 0.5 * random.nextDouble()));
        }
        return out;
    }
}
