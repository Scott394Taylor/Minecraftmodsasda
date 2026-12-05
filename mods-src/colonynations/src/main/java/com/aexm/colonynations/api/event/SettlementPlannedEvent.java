package com.aexm.colonynations.api.event;

/** A settlement (and possibly its nation) was planned on unexplored land. Nothing exists in the world yet. */
public class SettlementPlannedEvent extends NationsEvent
{
    private final String settlementId;
    private final String nationId;
    private final String dimension;
    private final int x;
    private final int z;

    public SettlementPlannedEvent(final String settlementId, final String nationId, final String dimension, final int x, final int z)
    {
        this.settlementId = settlementId;
        this.nationId = nationId;
        this.dimension = dimension;
        this.x = x;
        this.z = z;
    }

    public String settlementId()
    {
        return settlementId;
    }

    public String nationId()
    {
        return nationId;
    }

    public String dimension()
    {
        return dimension;
    }

    public int x()
    {
        return x;
    }

    public int z()
    {
        return z;
    }
}
