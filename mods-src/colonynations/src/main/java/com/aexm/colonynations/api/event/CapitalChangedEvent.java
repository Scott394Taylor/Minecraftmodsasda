package com.aexm.colonynations.api.event;

/**
 * A faction's capital moved to another settlement because the old one was lost (spec 08 section 1.3), or (since Capitals
 * Phase 1) because a player faction's Sovereign chose another or an admin set one. See also {@link CapitalLostEvent},
 * {@link CapitalTransferredEvent} and {@link CapitalDesignatedEvent}.
 */
public class CapitalChangedEvent extends NationsEvent
{
    private final String factionId;
    private final String oldCapital;
    private final String newCapital;

    public CapitalChangedEvent(final String factionId, final String oldCapital, final String newCapital)
    {
        this.factionId = factionId;
        this.oldCapital = oldCapital;
        this.newCapital = newCapital;
    }

    public String factionId()
    {
        return factionId;
    }

    public String oldCapital()
    {
        return oldCapital;
    }

    public String newCapital()
    {
        return newCapital;
    }
}
