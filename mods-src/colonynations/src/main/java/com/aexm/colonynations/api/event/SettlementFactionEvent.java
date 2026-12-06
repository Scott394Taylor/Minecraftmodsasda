package com.aexm.colonynations.api.event;

/** A settlement joined or left a faction (founding, membership changes, grouping). */
public class SettlementFactionEvent extends NationsEvent
{
    private final String settlementId;
    private final String factionId;
    private final boolean joined;

    public SettlementFactionEvent(final String settlementId, final String factionId, final boolean joined)
    {
        this.settlementId = settlementId;
        this.factionId = factionId;
        this.joined = joined;
    }

    public String settlementId()
    {
        return settlementId;
    }

    public String factionId()
    {
        return factionId;
    }

    public boolean joined()
    {
        return joined;
    }
}
