package com.aexm.colonynations.api.event;

/**
 * A settlement became a faction's capital by designation (Capitals, spec 08; docs/capitals/design.md 11): cause
 * {@code founded} (the faction's first settlement), {@code selected} (a player faction's Sovereign chose it in the selection
 * window) or {@code admin}. A capital that moves after a loss posts {@link CapitalLostEvent} and
 * {@link CapitalTransferredEvent} instead. Posted after the change.
 */
public class CapitalDesignatedEvent extends NationsEvent
{
    private final String factionId;
    private final String settlementId;
    private final String cause;

    public CapitalDesignatedEvent(final String factionId, final String settlementId, final String cause)
    {
        this.factionId = factionId;
        this.settlementId = settlementId;
        this.cause = cause;
    }

    public String factionId()
    {
        return factionId;
    }

    public String settlementId()
    {
        return settlementId;
    }

    /** {@code founded}, {@code selected} or {@code admin}. */
    public String cause()
    {
        return cause;
    }
}
