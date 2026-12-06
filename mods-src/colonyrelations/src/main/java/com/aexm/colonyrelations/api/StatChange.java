package com.aexm.colonyrelations.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * The last change of one stat on a record, with its reason (shown on hover in the UI).
 */
public record StatChange(float delta, String reason, long day)
{
    public static final Codec<StatChange> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.FLOAT.fieldOf("delta").forGetter(StatChange::delta),
        Codec.STRING.fieldOf("reason").forGetter(StatChange::reason),
        Codec.LONG.fieldOf("day").forGetter(StatChange::day)
    ).apply(i, StatChange::new));
}
