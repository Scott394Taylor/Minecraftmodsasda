package com.aexm.colonynations.api.event;

/** A player joined or left a faction (spec 02 section 1.2). */
public class FactionMemberEvent extends NationsEvent
{
    private final String factionId;
    private final String player;
    private final boolean joined;

    public FactionMemberEvent(final String factionId, final String player, final boolean joined)
    {
        this.factionId = factionId;
        this.player = player;
        this.joined = joined;
    }

    public String factionId()
    {
        return factionId;
    }

    public String player()
    {
        return player;
    }

    public boolean joined()
    {
        return joined;
    }
}
