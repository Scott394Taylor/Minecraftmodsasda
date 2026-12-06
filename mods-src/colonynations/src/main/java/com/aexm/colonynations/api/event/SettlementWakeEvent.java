package com.aexm.colonynations.api.event;

/** A real AI settlement became active because a player came near; MineColonies is now its truth (Phase 2). */
public class SettlementWakeEvent extends NationsEvent
{
    private final String settlementId;
    private final int colonyId;

    public SettlementWakeEvent(final String settlementId, final int colonyId)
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
