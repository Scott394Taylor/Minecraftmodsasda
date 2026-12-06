package com.aexm.colonynations.api.event;

/** A planned settlement became a real MineColonies colony (buildings are still being placed). */
public class SettlementFoundedEvent extends NationsEvent
{
    private final String settlementId;
    private final String nationId;
    private final String dimension;
    private final int colonyId;

    public SettlementFoundedEvent(final String settlementId, final String nationId, final String dimension, final int colonyId)
    {
        this.settlementId = settlementId;
        this.nationId = nationId;
        this.dimension = dimension;
        this.colonyId = colonyId;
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

    public int colonyId()
    {
        return colonyId;
    }
}
