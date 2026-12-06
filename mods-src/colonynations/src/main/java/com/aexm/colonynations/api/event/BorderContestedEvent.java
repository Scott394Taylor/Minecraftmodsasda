package com.aexm.colonynations.api.event;

/**
 * Territory (spec 03 Public API): a chunk became contested (the runner-up's influence came within the contested margin
 * of the holder's). Spec 03 section 4.1 will turn these into border disputes (Phase 4).
 */
public class BorderContestedEvent extends NationsEvent
{
    private final String dimension;
    private final int chunkX;
    private final int chunkZ;
    private final String holder;
    private final String challenger;

    public BorderContestedEvent(final String dimension, final int chunkX, final int chunkZ, final String holder, final String challenger)
    {
        this.dimension = dimension;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.holder = holder;
        this.challenger = challenger;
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

    public String holder()
    {
        return holder;
    }

    public String challenger()
    {
        return challenger;
    }
}
