package com.aexm.colonynations.api.event;

/**
 * Settlement and Diplomacy Overhaul (spec 10 section 5 and "Public API"; docs/overhaul/design.md 7.1 and 14.4): faction
 * {@code factionId} issued the Provincial Decree {@code decreeId} (a {@code decrees/} entry) in province {@code provinceId}
 * of dimension {@code dimension}. Posted on the server thread within a tick of the decree; a notification, not
 * cancellable.
 */
public class DecreeIssuedEvent extends NationsEvent
{
    private final String factionId;
    private final String decreeId;
    private final String dimension;
    private final String provinceId;

    public DecreeIssuedEvent(final String factionId, final String decreeId, final String dimension, final String provinceId)
    {
        this.factionId = factionId;
        this.decreeId = decreeId;
        this.dimension = dimension;
        this.provinceId = provinceId;
    }

    public String factionId()
    {
        return factionId;
    }

    public String decreeId()
    {
        return decreeId;
    }

    public String dimension()
    {
        return dimension;
    }

    public String provinceId()
    {
        return provinceId;
    }
}
