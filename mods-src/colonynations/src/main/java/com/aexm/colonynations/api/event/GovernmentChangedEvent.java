package com.aexm.colonynations.api.event;

/**
 * A nation got a government or changed it (Factions module 01). Phase 1 posts it when a player colony adopts a
 * government and when a nation from an older save is given one; reforms and revolutions (later phases) post it too.
 * {@code oldGovernment} is null when the nation had none.
 */
public class GovernmentChangedEvent extends NationsEvent
{
    private final String nationId;
    private final String oldGovernment;
    private final String newGovernment;

    public GovernmentChangedEvent(final String nationId, final String oldGovernment, final String newGovernment)
    {
        this.nationId = nationId;
        this.oldGovernment = oldGovernment;
        this.newGovernment = newGovernment;
    }

    public String nationId()
    {
        return nationId;
    }

    public String oldGovernment()
    {
        return oldGovernment;
    }

    public String newGovernment()
    {
        return newGovernment;
    }
}
