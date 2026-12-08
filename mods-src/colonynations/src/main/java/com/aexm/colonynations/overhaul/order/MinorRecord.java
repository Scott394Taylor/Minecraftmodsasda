package com.aexm.colonynations.overhaul.order;

/**
 * A minor faction (spec 10 section 9.1; docs/overhaul/design.md 4.3, D-V39): a {@code Nation} of kind AI with
 * {@code Nation.minor} set and one settlement. Phase 3 makes them only from Allegiance collapse (Free Cities); Phase 6
 * adds the ones placed at world generation. Saved in {@code OverhaulRecord.minors} by nation id.
 */
public final class MinorRecord
{
    public static final String FREE_CITY = "free_city";
    /** Placed at world generation (Phase 6, design 9.5): never joins another faction by the pressure rule. */
    public static final String WORLD = "world";

    public String nation;
    public String settlement;
    /** How it began: {@link #FREE_CITY} or {@link #WORLD}. */
    public String origin = FREE_CITY;
    /** Overhaul day it formed. */
    public long formedDay = -1;
    /** The faction it left (its "lost to rebellion" casus belli is Phase 5's, design 8.4). */
    public String fromNation;
    /** The faction pressing hardest on it by the join rule (design 4.2), and for how many days in a row. */
    public String joinCandidate;
    public int joinDays;
    /** The last overhaul day the join rule counted (-1 never), so a day run twice counts once. */
    public long countedDay = -1;

    public MinorRecord()
    {
    }

    public MinorRecord(final String nation, final String settlement, final String fromNation, final long formedDay)
    {
        this.nation = nation;
        this.settlement = settlement;
        this.fromNation = fromNation;
        this.formedDay = formedDay;
    }

    public void repair()
    {
        if (origin == null || origin.isBlank())
        {
            origin = FREE_CITY;
        }
        if (joinDays < 0)
        {
            joinDays = 0;
        }
        if (joinCandidate == null)
        {
            joinDays = 0;
        }
    }
}
