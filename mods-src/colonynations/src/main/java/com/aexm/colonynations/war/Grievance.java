package com.aexm.colonynations.war;

/**
 * A casus belli {@code holder} has against {@code target} (Government Phase 4, design 18.1), from {@code day} until
 * {@code until}. Saved in {@code WorldState.grievances}.
 */
public final class Grievance
{
    public String holder;
    public String target;
    public String casusBelli;
    public long day;
    public long until;

    public Grievance()
    {
    }

    public Grievance(final String holder, final String target, final String casusBelli, final long day, final long until)
    {
        this.holder = holder;
        this.target = target;
        this.casusBelli = casusBelli;
        this.day = day;
        this.until = until;
    }
}
