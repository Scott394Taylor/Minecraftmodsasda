package com.aexm.colonynations.war;

/**
 * Captives one faction holds from another, taken in one war (Government Phase 7 part 1, docs/government/design.md
 * section 23). An abstract count: simulated towns have no individual citizens, so a captive is a number, never an item,
 * a trade listing or a person on a market (spec 00 Rule 1). Saved in {@code WorldState.captives}. Plain public fields.
 */
public final class CaptiveGroup
{
    /** The faction that holds them. */
    public String holder;
    /** The faction they were taken from, where they go back to. */
    public String home;
    /** The war they were taken in (null when given by the admin command). */
    public String war;
    public int count;
    /** Day the first of them was taken. */
    public long since = -1;

    public CaptiveGroup()
    {
    }

    public CaptiveGroup(final String holder, final String home, final String war, final int count, final long since)
    {
        this.holder = holder;
        this.home = home;
        this.war = war;
        this.count = count;
        this.since = since;
    }
}
