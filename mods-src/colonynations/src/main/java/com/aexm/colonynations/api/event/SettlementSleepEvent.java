package com.aexm.colonynations.api.event;

/** A real AI settlement went inactive; its state was copied back into the abstract simulation (Phase 2). */
public class SettlementSleepEvent extends NationsEvent
{
    private final String settlementId;
    private final int colonyId;

    public SettlementSleepEvent(final String settlementId, final int colonyId)
    {
        this.settlementId = settlementId;
        this.colonyId = colonyId;
    }

    public String settlementId()
    {
        return settlementId;
    }

    public int colonyId()
    {
        return colonyId;
    }
}
