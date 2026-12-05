package com.aexm.colonyminds.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;

/**
 * One entry in a colony's approval list.
 *
 * @param id        unique within the colony.
 * @param citizenId who asked.
 * @param kind      "job_change", "volunteer", "upgrade_work", "upgrade_home".
 * @param target    building position as a packed long (BlockPos#asLong).
 * @param reasonKey translation key explaining why.
 * @param reasonArgs plain arguments.
 * @param created   game time.
 */
public record PendingRequest(int id, int citizenId, String kind, long target, String reasonKey, List<String> reasonArgs, long created)
{
    public static final Codec<PendingRequest> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.INT.fieldOf("id").forGetter(PendingRequest::id),
        Codec.INT.fieldOf("citizen").forGetter(PendingRequest::citizenId),
        Codec.STRING.fieldOf("kind").forGetter(PendingRequest::kind),
        Codec.LONG.fieldOf("target").forGetter(PendingRequest::target),
        Codec.STRING.fieldOf("reason").forGetter(PendingRequest::reasonKey),
        Codec.STRING.listOf().fieldOf("args").forGetter(PendingRequest::reasonArgs),
        Codec.LONG.fieldOf("created").forGetter(PendingRequest::created)
    ).apply(i, PendingRequest::new));
}
