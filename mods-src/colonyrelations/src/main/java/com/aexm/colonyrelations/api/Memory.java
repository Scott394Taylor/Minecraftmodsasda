package com.aexm.colonyrelations.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * A notable memory on a directed record (spec section 3): event id, in-game day, valence (−/+).
 * Permanent memories (wedding, birth, death) never roll off.
 */
public record Memory(String eventId, long day, int valence, boolean permanent)
{
    public static final Codec<Memory> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.STRING.fieldOf("event").forGetter(Memory::eventId),
        Codec.LONG.fieldOf("day").forGetter(Memory::day),
        Codec.INT.fieldOf("valence").forGetter(Memory::valence),
        Codec.BOOL.optionalFieldOf("permanent", false).forGetter(Memory::permanent)
    ).apply(i, Memory::new));

    public String translationKey()
    {
        return "memory." + eventId.replace(':', '.');
    }
}
