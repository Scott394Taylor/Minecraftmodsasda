package com.aexm.colonynations.api.event;

/**
 * Settlement and Diplomacy Overhaul (spec 10 section 6.3; docs/overhaul/design.md 8.4 and 14.4): a transgression by
 * {@code targetId} against {@code holderId} added {@code amount} to the grievance the holder holds against it, which is
 * now {@code value}. {@code rule} is the transgression ({@code grievance_rules/}: denounce, war, surprise_war,
 * treaty_break, capital_occupied, forced_conversion, ...). Posted on the server thread within a tick of the addition; a
 * notification, not cancellable. Not 01's casus belli claims ({@code war/Grievance}).
 */
public class GrievanceAddedEvent extends NationsEvent
{
    private final String holderId;
    private final String targetId;
    private final String rule;
    private final double amount;
    private final double value;

    public GrievanceAddedEvent(final String holderId, final String targetId, final String rule, final double amount, final double value)
    {
        this.holderId = holderId;
        this.targetId = targetId;
        this.rule = rule;
        this.amount = amount;
        this.value = value;
    }

    public String holderId()
    {
        return holderId;
    }

    public String targetId()
    {
        return targetId;
    }

    public String rule()
    {
        return rule;
    }

    public double amount()
    {
        return amount;
    }

    public double value()
    {
        return value;
    }
}
