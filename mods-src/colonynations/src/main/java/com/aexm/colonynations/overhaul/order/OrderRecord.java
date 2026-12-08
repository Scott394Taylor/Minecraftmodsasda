package com.aexm.colonynations.overhaul.order;

/**
 * One settlement's Allegiance (spec 10 section 4; docs/overhaul/design.md 4.3) and order (section 5, design 5.3), saved
 * in {@code OverhaulRecord.orders} by settlement id. Days are overhaul days ({@code OverhaulClock}).
 */
public final class OrderRecord
{
    /** Allegiance 0..100 (70 for a new settlement, 40 after a capture, 60 for a new Free City). */
    public double allegiance = Allegiance.START;
    /** A* of the last daily update (-1 before the first). */
    public double target = -1;
    /** Overhaul day of the last daily update (-1: never). */
    public long day = -1;
    /** Overhaul day of the last capture (cession), for F_conq; -1: never captured. */
    public long captured = -1;
    /** A player's own colony at Allegiance 0 rebels (design 4.2 and 5.2): its output stops until this overhaul day. */
    public long rebelUntil = -1;
    /** Overhaul day of the last such rebellion (-1: never), for the cooldown. */
    public long rebelled = -1;
    /** Public Order (design 5.3): the settlement's order O, -100..100 (0 for a new settlement). */
    public double order;
    /** O* of the last daily update. */
    public double orderTarget;
    /** Public Order of its province for its faction (the population-weighted mean of O), which the output factor reads. */
    public double po;
    /**
     * Phase 3 part 4 (design 6.2): the settlement's province key ({@link PublicOrder#provinceKey}) as of the last day, null
     * outside a province; and whether it is a capital of either kind there (a province governor's seat).
     */
    public String province;
    public boolean provinceSeat;
    /**
     * The settlement's region lies by water: an island, or a region with a wet parcel (a lake, a river, the sea), written
     * by {@code Governors.keys} with the province (spec 10 Phase 4 part 2, decrees' {@code _water} scope).
     */
    public boolean water;
    /**
     * Phase 7 part 2 (design 12.1): a capture choice's or refugees' order term (negative) from overhaul day
     * {@link #harmDay}, fading to 0 over {@link #harmDays} days; 0 = none.
     */
    public double harm;
    public long harmDay = -1;
    public int harmDays;

    public OrderRecord()
    {
    }

    public OrderRecord(final double allegiance)
    {
        this.allegiance = allegiance;
    }

    /** Clamps values a hand-edited or damaged save could carry. */
    public void repair()
    {
        if (!Double.isFinite(allegiance))
        {
            allegiance = Allegiance.START;
        }
        allegiance = Math.max(0, Math.min(100, allegiance));
        if (!Double.isFinite(target) || target > 100)
        {
            target = -1;
        }
        order = finite(order);
        orderTarget = finite(orderTarget);
        po = finite(po);
        if (day < -1) day = -1;
        if (captured < -1) captured = -1;
        if (rebelUntil < -1) rebelUntil = -1;
        if (rebelled < -1) rebelled = -1;
        harm = Math.max(-100, Math.min(0, finite(harm)));
        if (harmDays < 0) harmDays = 0;
    }

    private static double finite(final double v)
    {
        return Double.isFinite(v) ? Math.max(-100, Math.min(100, v)) : 0;
    }
}
