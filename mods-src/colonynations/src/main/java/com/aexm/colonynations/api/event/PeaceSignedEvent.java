package com.aexm.colonynations.api.event;

/**
 * Government Phase 4 (spec 01, "Peace signed"): a war ended with {@code term} (a peace term id). {@code winnerId} is
 * null for a white peace.
 */
public class PeaceSignedEvent extends NationsEvent
{
    private final String warId;
    private final String attackerId;
    private final String defenderId;
    private final String term;
    private final String winnerId;

    public PeaceSignedEvent(final String warId, final String attackerId, final String defenderId, final String term, final String winnerId)
    {
        this.warId = warId;
        this.attackerId = attackerId;
        this.defenderId = defenderId;
        this.term = term;
        this.winnerId = winnerId;
    }

    public String warId()
    {
        return warId;
    }

    public String attackerId()
    {
        return attackerId;
    }

    public String defenderId()
    {
        return defenderId;
    }

    public String term()
    {
        return term;
    }

    public String winnerId()
    {
        return winnerId;
    }
}
