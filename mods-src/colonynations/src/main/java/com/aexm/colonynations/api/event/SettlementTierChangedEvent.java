package com.aexm.colonynations.api.event;

/** A settlement grew or shrank a tier (ids: hamlet, village, town, city). */
public class SettlementTierChangedEvent extends NationsEvent
{
    private final String settlementId;
    private final String from;
    private final String to;

    public SettlementTierChangedEvent(final String settlementId, final String from, final String to)
    {
        this.settlementId = settlementId;
        this.from = from;
        this.to = to;
    }

    public String settlementId()
    {
        return settlementId;
    }

    public String from()
    {
        return from;
    }

    public String to()
    {
        return to;
    }
}
