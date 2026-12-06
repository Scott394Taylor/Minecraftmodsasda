package com.aexm.colonynations.faction;

/**
 * A road between two settlements of one faction (spec 02 section 2, "Roads"; docs/factions/design.md section 12).
 * Abstract: Colony Nations does not place road blocks. A road is open from {@code doneDay} on; while
 * {@code day < doneDay} it is being built. A cut road is removed and recorded in the faction's history.
 */
public final class FactionRoad
{
    public String a;
    public String b;
    public long startDay;
    public long doneDay;
    /** True once the faction history recorded the road as built. */
    public boolean announced;

    public FactionRoad()
    {
    }

    public FactionRoad(final String a, final String b, final long startDay, final long doneDay)
    {
        this.a = a;
        this.b = b;
        this.startDay = startDay;
        this.doneDay = doneDay;
    }

    public boolean joins(final String x, final String y)
    {
        return (x.equals(a) && y.equals(b)) || (x.equals(b) && y.equals(a));
    }

    public boolean open(final long day)
    {
        return day >= doneDay;
    }
}
