package com.aexm.colonynations.api.event;

/**
 * Outposts (spec 05 Public API; docs/outposts/design.md section 9.3, Phase 5a): an outpost was abandoned and is a
 * ruin now. {@code reason}: abandoned (by its owner), surrendered (the garrison gave up and nobody took it), unpaid
 * (its AI faction could not pay its upkeep for 30 days) or depopulated (fewer than 2 people were left, Phase 5b part 3).
 * Posted on the NeoForge bus; not cancellable.
 */
public class OutpostAbandonedEvent extends NationsEvent
{
    private final String settlementId;
    private final String factionId;
    private final String reason;

    public OutpostAbandonedEvent(final String settlementId, final String factionId, final String reason)
    {
        this.settlementId = settlementId;
        this.factionId = factionId;
        this.reason = reason;
    }

    /** The outpost's settlement id. */
    public String settlementId()
    {
        return settlementId;
    }

    /** The faction that held it. */
    public String factionId()
    {
        return factionId;
    }

    /** abandoned, surrendered or unpaid. */
    public String reason()
    {
        return reason;
    }
}
