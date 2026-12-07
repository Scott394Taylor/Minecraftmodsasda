package com.aexm.colonynations.api.event;

/**
 * Capital status moved from one settlement to another after a loss (Capitals, spec 08 section 1.3;
 * docs/capitals/design.md 4.3). Posted after {@link CapitalLostEvent} and after {@link CapitalChangedEvent}, which keeps
 * firing for every capital change.
 */
public class CapitalTransferredEvent extends NationsEvent
{
    private final String factionId;
    private final String fromSettlementId;
    private final String toSettlementId;

    public CapitalTransferredEvent(final String factionId, final String fromSettlementId, final String toSettlementId)
    {
        this.factionId = factionId;
        this.fromSettlementId = fromSettlementId;
        this.toSettlementId = toSettlementId;
    }

    public String factionId()
    {
        return factionId;
    }

    public String fromSettlementId()
    {
        return fromSettlementId;
    }

    public String toSettlementId()
    {
        return toSettlementId;
    }
}
