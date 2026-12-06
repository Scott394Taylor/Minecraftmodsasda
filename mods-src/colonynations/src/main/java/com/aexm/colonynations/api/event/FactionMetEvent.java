package com.aexm.colonynations.api.event;

/** Someone learned of a faction for the first time: {@code who} is a player UUID or a faction id (spec 02 section 5.2, "met"). */
public class FactionMetEvent extends NationsEvent
{
    private final String factionId;
    private final String who;

    public FactionMetEvent(final String factionId, final String who)
    {
        this.factionId = factionId;
        this.who = who;
    }

    public String factionId()
    {
        return factionId;
    }

    public String who()
    {
        return who;
    }
}
