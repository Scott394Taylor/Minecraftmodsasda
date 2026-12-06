package com.aexm.colonynations.api.event;

/**
 * Faction network (spec 02 Phase 3): a settlement lost its last unblocked route to its faction's capital
 * ({@code cutOff} true) or got one back (false).
 */
public class SettlementCutOffEvent extends NationsEvent
{
    private final String settlementId;
    private final String factionId;
    private final boolean cutOff;

    public SettlementCutOffEvent(final String settlementId, final String factionId, final boolean cutOff)
    {
        this.settlementId = settlementId;
        this.factionId = factionId;
        this.cutOff = cutOff;
    }

    public String settlementId()
    {
        return settlementId;
    }

    public String factionId()
    {
        return factionId;
    }

    public boolean cutOff()
    {
        return cutOff;
    }
}
