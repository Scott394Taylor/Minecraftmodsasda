package com.aexm.colonynations.api.event;

/**
 * Faction network (spec 02 Phase 3): a faction road between two settlements was started, finished or cut.
 * {@code stage} is "started", "built" or "cut".
 */
public class FactionRoadEvent extends NationsEvent
{
    private final String factionId;
    private final String settlementA;
    private final String settlementB;
    private final String stage;

    public FactionRoadEvent(final String factionId, final String settlementA, final String settlementB, final String stage)
    {
        this.factionId = factionId;
        this.settlementA = settlementA;
        this.settlementB = settlementB;
        this.stage = stage;
    }

    public String factionId()
    {
        return factionId;
    }

    public String settlementA()
    {
        return settlementA;
    }

    public String settlementB()
    {
        return settlementB;
    }

    public String stage()
    {
        return stage;
    }
}
