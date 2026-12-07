package com.aexm.colonynations.api.event;

/**
 * Outposts (spec 05 Public API; docs/outposts/design.md section 8.1): an outpost became cut off ({@code cutOff} true) or
 * was reconnected (false). Posted at dawn after the faction network's {@code SettlementCutOffEvent}; not cancellable.
 * {@code enemyChunks} is the number of chunks held by a faction at war with the owner on the straight line to the parent.
 */
public class OutpostCutOffEvent extends NationsEvent
{
    private final String settlementId;
    private final String factionId;
    private final boolean cutOff;
    private final int enemyChunks;

    public OutpostCutOffEvent(final String settlementId, final String factionId, final boolean cutOff, final int enemyChunks)
    {
        this.settlementId = settlementId;
        this.factionId = factionId;
        this.cutOff = cutOff;
        this.enemyChunks = enemyChunks;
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

    public int enemyChunks()
    {
        return enemyChunks;
    }
}
