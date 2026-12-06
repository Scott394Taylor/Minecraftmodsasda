package com.aexm.colonynations.api.event;

/** A faction was founded (spec 02: AI factions at world generation are not reported; player factions are). */
public class FactionFoundedEvent extends NationsEvent
{
    private final String factionId;
    private final String sovereign;

    public FactionFoundedEvent(final String factionId, final String sovereign)
    {
        this.factionId = factionId;
        this.sovereign = sovereign;
    }

    public String factionId()
    {
        return factionId;
    }

    public String sovereign()
    {
        return sovereign;
    }
}
