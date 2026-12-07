package com.aexm.colonynations.api.event;

/**
 * Religion (spec 07 Public API; docs/religion/design.md sections 6.2 and 18): an apostle founded a congregation. Posted on
 * the NeoForge bus after the congregation is recorded; not cancellable.
 */
public class CongregationFoundedEvent extends NationsEvent
{
    private final String congregationId;
    private final String factionId;
    private final String settlementId;
    private final String tradition;

    public CongregationFoundedEvent(final String congregationId, final String factionId, final String settlementId, final String tradition)
    {
        this.congregationId = congregationId;
        this.factionId = factionId;
        this.settlementId = settlementId;
        this.tradition = tradition;
    }

    public String congregationId()
    {
        return congregationId;
    }

    /** The faction whose apostle founded it. */
    public String factionId()
    {
        return factionId;
    }

    /** The settlement it stands in. */
    public String settlementId()
    {
        return settlementId;
    }

    /** Tradition id. */
    public String tradition()
    {
        return tradition;
    }
}
