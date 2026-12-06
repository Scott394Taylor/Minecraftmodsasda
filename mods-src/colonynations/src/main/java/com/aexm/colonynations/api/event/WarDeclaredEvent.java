package com.aexm.colonynations.api.event;

/**
 * Government Phase 4 (spec 01, "War declared"): an AI faction declared war on another. Posted after the war began; to
 * stop a war, cancel the {@link HostilityEvent} of kind {@code war} that comes before it. {@code casusBelli} is null for
 * a war without one.
 */
public class WarDeclaredEvent extends NationsEvent
{
    private final String warId;
    private final String attackerId;
    private final String defenderId;
    private final String casusBelli;
    private final String goal;

    public WarDeclaredEvent(final String warId, final String attackerId, final String defenderId, final String casusBelli, final String goal)
    {
        this.warId = warId;
        this.attackerId = attackerId;
        this.defenderId = defenderId;
        this.casusBelli = casusBelli;
        this.goal = goal;
    }

    public String warId()
    {
        return warId;
    }

    public String attackerId()
    {
        return attackerId;
    }

    public String defenderId()
    {
        return defenderId;
    }

    public String casusBelli()
    {
        return casusBelli;
    }

    public String goal()
    {
        return goal;
    }
}
