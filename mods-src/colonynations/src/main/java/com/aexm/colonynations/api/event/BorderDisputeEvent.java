package com.aexm.colonynations.api.event;

/**
 * Territory (spec 03 section 4.1, "contested chunks generate Border Dispute events"; docs/territory/design.md section
 * 10.3): a Border Dispute happened between two AI factions that have met, on the daily roll (with a player's faction
 * the dispute is the player event "A Line in the Grass" instead). {@code actor} is the side
 * that contests more of the other's land; {@code victim} gains the casus belli "border_dispute" against it, and their
 * relation takes the border skirmish opinion. {@code contested} = contested chunks between them that day.
 */
public class BorderDisputeEvent extends NationsEvent
{
    private final String actor;
    private final String victim;
    private final int contested;

    public BorderDisputeEvent(final String actor, final String victim, final int contested)
    {
        this.actor = actor;
        this.victim = victim;
        this.contested = contested;
    }

    public String actor()
    {
        return actor;
    }

    public String victim()
    {
        return victim;
    }

    public int contested()
    {
        return contested;
    }
}
