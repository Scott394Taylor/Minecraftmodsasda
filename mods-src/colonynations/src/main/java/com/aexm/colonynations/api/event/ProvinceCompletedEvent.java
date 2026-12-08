package com.aexm.colonynations.api.event;

/**
 * Settlement and Diplomacy Overhaul (spec 10 section 1.2; docs/overhaul/design.md sections 1.2 and 14.4): a province's
 * owner changed. A province is owned by a faction only while it owns every region in it; {@code factionId} is the new
 * owner, or null when the province is no longer whole under one faction ({@code previousFactionId} names the old
 * owner). Posted on the server thread; a notification, not cancellable.
 */
public class ProvinceCompletedEvent extends NationsEvent
{
    private final String dimension;
    private final String provinceId;
    private final String provinceName;
    private final String factionId;
    private final String previousFactionId;

    public ProvinceCompletedEvent(final String dimension, final String provinceId, final String provinceName, final String factionId,
                                  final String previousFactionId)
    {
        this.dimension = dimension;
        this.provinceId = provinceId;
        this.provinceName = provinceName;
        this.factionId = factionId;
        this.previousFactionId = previousFactionId;
    }

    public String dimension()
    {
        return dimension;
    }

    public String provinceId()
    {
        return provinceId;
    }

    public String provinceName()
    {
        return provinceName;
    }

    public String factionId()
    {
        return factionId;
    }

    public String previousFactionId()
    {
        return previousFactionId;
    }
}
