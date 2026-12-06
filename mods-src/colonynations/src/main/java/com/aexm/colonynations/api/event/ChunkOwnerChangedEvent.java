package com.aexm.colonynations.api.event;

import org.jetbrains.annotations.Nullable;

/** Territory (spec 03 Public API): a chunk changed political owner. Either faction id may be null (nobody). */
public class ChunkOwnerChangedEvent extends NationsEvent
{
    private final String dimension;
    private final int chunkX;
    private final int chunkZ;
    private final String from;
    private final String to;

    public ChunkOwnerChangedEvent(final String dimension, final int chunkX, final int chunkZ, @Nullable final String from, @Nullable final String to)
    {
        this.dimension = dimension;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.from = from;
        this.to = to;
    }

    public String dimension()
    {
        return dimension;
    }

    public int chunkX()
    {
        return chunkX;
    }

    public int chunkZ()
    {
        return chunkZ;
    }

    @Nullable
    public String from()
    {
        return from;
    }

    @Nullable
    public String to()
    {
        return to;
    }
}
