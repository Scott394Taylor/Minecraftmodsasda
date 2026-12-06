package com.aexm.colonynations.api.event;

import java.util.List;

/**
 * Territory (spec 03 Public API): chunks of one 32 x 32-chunk region changed owner in one evaluation. Chunk keys are
 * packed like {@code ChunkPos#asLong} (x in the low 32 bits, z in the high 32 bits). Fired after the
 * {@link ChunkOwnerChangedEvent}s of the same chunks.
 */
public class TerritoryChangedEvent extends NationsEvent
{
    private final String dimension;
    private final int regionX;
    private final int regionZ;
    private final List<Long> chunks;

    public TerritoryChangedEvent(final String dimension, final int regionX, final int regionZ, final List<Long> chunks)
    {
        this.dimension = dimension;
        this.regionX = regionX;
        this.regionZ = regionZ;
        this.chunks = List.copyOf(chunks);
    }

    public String dimension()
    {
        return dimension;
    }

    public int regionX()
    {
        return regionX;
    }

    public int regionZ()
    {
        return regionZ;
    }

    public List<Long> chunks()
    {
        return chunks;
    }
}
