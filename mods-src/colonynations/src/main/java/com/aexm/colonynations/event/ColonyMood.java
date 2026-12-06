package com.aexm.colonynations.event;

/**
 * A happiness change an event gave a player colony ("morale us"): {@code amount} on Colony Nations' 0-100 morale
 * scale until {@code untilDay}. MineColonies forgets modifiers it does not know when the world loads, so
 * {@code core/EventService} keeps these and puts the combined modifier back on the citizens (docs/15-phase-6.md).
 */
public final class ColonyMood
{
    public String dimension;
    public int colonyId = -1;
    public double amount;
    public long untilDay;
    /** Event id it came from, for the ledger. */
    public String event;

    public ColonyMood()
    {
    }

    public ColonyMood(final String dimension, final int colonyId, final double amount, final long untilDay, final String event)
    {
        this.dimension = dimension;
        this.colonyId = colonyId;
        this.amount = amount;
        this.untilDay = untilDay;
        this.event = event;
    }
}
