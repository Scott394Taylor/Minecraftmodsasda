package com.aexm.colonynations.api.event;

/** An AI nation has a new ruler (Factions module 01; posted on every succession). */
public class LeaderChangedEvent extends NationsEvent
{
    private final String nationId;
    private final String oldLeader;
    private final String newLeader;

    public LeaderChangedEvent(final String nationId, final String oldLeader, final String newLeader)
    {
        this.nationId = nationId;
        this.oldLeader = oldLeader;
        this.newLeader = newLeader;
    }

    public String nationId()
    {
        return nationId;
    }

    public String oldLeader()
    {
        return oldLeader;
    }

    public String newLeader()
    {
        return newLeader;
    }
}
