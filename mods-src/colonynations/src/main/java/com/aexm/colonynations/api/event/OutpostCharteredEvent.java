package com.aexm.colonynations.api.event;

/**
 * Outposts (spec 05 Public API; docs/outposts/design.md section 9.4, Phase 5a): an outpost was chartered into a
 * full settlement (Hamlet) for {@code paid} emeralds. Posted on the NeoForge bus after the change; not cancellable.
 */
public class OutpostCharteredEvent extends NationsEvent
{
    private final String settlementId;
    private final String factionId;
    private final double paid;

    public OutpostCharteredEvent(final String settlementId, final String factionId, final double paid)
    {
        this.settlementId = settlementId;
        this.factionId = factionId;
        this.paid = paid;
    }

    /** The settlement id (no longer an outpost). */
    public String settlementId()
    {
        return settlementId;
    }

    /** The faction that chartered it. */
    public String factionId()
    {
        return factionId;
    }

    /** Emeralds paid. */
    public double paid()
    {
        return paid;
    }
}
