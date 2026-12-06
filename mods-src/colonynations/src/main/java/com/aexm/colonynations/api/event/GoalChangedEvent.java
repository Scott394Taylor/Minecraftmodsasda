package com.aexm.colonynations.api.event;

/**
 * Faction goals (spec 02 Phase 4): an AI faction chose new goals. {@code reason} is founded, review, leader,
 * government or capital. The old goals are null for a faction choosing its first goals; a secondary goal may be null
 * when only one goal is defined.
 */
public class GoalChangedEvent extends NationsEvent
{
    private final String factionId;
    private final String oldPrimary;
    private final String oldSecondary;
    private final String primary;
    private final String secondary;
    private final String reason;

    public GoalChangedEvent(final String factionId, final String oldPrimary, final String oldSecondary, final String primary, final String secondary,
                            final String reason)
    {
        this.factionId = factionId;
        this.oldPrimary = oldPrimary;
        this.oldSecondary = oldSecondary;
        this.primary = primary;
        this.secondary = secondary;
        this.reason = reason;
    }

    public String factionId()
    {
        return factionId;
    }

    public String oldPrimary()
    {
        return oldPrimary;
    }

    public String oldSecondary()
    {
        return oldSecondary;
    }

    public String primary()
    {
        return primary;
    }

    public String secondary()
    {
        return secondary;
    }

    public String reason()
    {
        return reason;
    }
}
