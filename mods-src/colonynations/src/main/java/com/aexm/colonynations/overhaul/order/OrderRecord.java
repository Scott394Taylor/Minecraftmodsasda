package com.aexm.colonynations.overhaul.order;

/**
 * One settlement's Allegiance (spec 10 section 4; docs/overhaul/design.md 4.3), saved in {@code OverhaulRecord.orders}
 * by settlement id. Days are overhaul days ({@code OverhaulClock}). Public Order (section 5) adds its value here in a
 * later part.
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
        if (day < -1) day = -1;
        if (captured < -1) captured = -1;
        if (rebelUntil < -1) rebelUntil = -1;
        if (rebelled < -1) rebelled = -1;
    }
}
