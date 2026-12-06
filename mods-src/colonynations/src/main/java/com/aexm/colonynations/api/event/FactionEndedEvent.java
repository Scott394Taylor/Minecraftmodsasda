package com.aexm.colonynations.api.event;

/** A faction ended: it has no settlement left (spec 08 section 1.3) or merged into another. Its record is kept. */
public class FactionEndedEvent extends NationsEvent
{
    private final String factionId;

    public FactionEndedEvent(final String factionId)
    {
        this.factionId = factionId;
    }

    public String factionId()
    {
        return factionId;
    }
}
