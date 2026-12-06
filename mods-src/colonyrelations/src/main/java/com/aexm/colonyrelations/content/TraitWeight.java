package com.aexm.colonyrelations.content;

import com.aexm.colonyrelations.api.Trait;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.EnumMap;
import java.util.Map;

/**
 * {@code data/<ns>/traits/<name>.json}: {@code {"trait": "warm", "weight": 10}}. Spawn weight of one trait.
 */
public record TraitWeight(String trait, int weight)
{
    public static final Codec<TraitWeight> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.STRING.fieldOf("trait").forGetter(TraitWeight::trait),
        Codec.intRange(0, 1000).fieldOf("weight").forGetter(TraitWeight::weight)
    ).apply(i, TraitWeight::new));

    /** Current weights; traits with no file weigh 1. */
    public static Map<Trait, Integer> current()
    {
        final Map<Trait, Integer> out = new EnumMap<>(Trait.class);
        for (final TraitWeight w : DataLoader.TRAITS.entries().values())
        {
            final Trait t = Trait.byId(w.trait());
            if (t != null)
            {
                out.put(t, w.weight());
            }
        }
        return out;
    }
}
