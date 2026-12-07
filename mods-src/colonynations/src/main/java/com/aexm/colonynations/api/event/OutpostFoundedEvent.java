package com.aexm.colonynations.api.event;

/**
 * Outposts (spec 05 Public API; docs/outposts/design.md section 15): a faction founded an outpost. Posted on the NeoForge
 * bus after the outpost exists (its settlement record and its {@code OutpostRecord}); not cancellable.
 */
public class OutpostFoundedEvent extends NationsEvent
{
    private final String settlementId;
    private final String factionId;
    private final String parentId;

    public OutpostFoundedEvent(final String settlementId, final String factionId, final String parentId)
    {
        this.settlementId = settlementId;
        this.factionId = factionId;
        this.parentId = parentId;
    }

    public String settlementId()
    {
        return settlementId;
    }

    public String factionId()
    {
        return factionId;
    }

    /** The settlement that supplies it. */
    public String parentId()
    {
        return parentId;
    }
}
