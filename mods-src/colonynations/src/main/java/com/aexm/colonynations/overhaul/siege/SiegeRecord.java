package com.aexm.colonynations.overhaul.siege;

/**
 * A siege camp around one settlement (spec 10 section 7.1; docs/overhaul/design.md 11.3), saved in
 * {@code OverhaulRecord.sieges} by settlement id. Days and works move once per Colony Nations day, so a paused game (no
 * ticks, no new day) freezes them and a save and reload resumes exactly (design 11.2, D-V113: a slept night is a day).
 */
public final class SiegeRecord
{
    public String settlement;
    public String war;
    public String besieger;
    public String defender;
    public long startDay = -1;
    /** The last day counted (days and works). */
    public long lastDay = -1;
    /** The last day an engagement of the besieger went for this settlement (a lapse lifts the siege). */
    public long lastEngaged = -1;
    /** Days the siege has lasted. */
    public int days;
    /** The surrender timer without the harbour factor, set at the start from food and garrison (and a Military governor). */
    public double base;
    /** Siege works (equipment) built. */
    public double works;
    /** Part 3 (design 11.4): the besieged player's faction has had its Ledger alert. */
    public boolean told;

    public SiegeRecord()
    {
    }

    public boolean valid()
    {
        return settlement != null && war != null && besieger != null && defender != null && startDay >= 0;
    }

    public void repair()
    {
        if (days < 0) days = 0;
        if (Double.isNaN(base) || base < SiegeCamps.T_MIN) base = SiegeCamps.T_MIN;
        if (Double.isNaN(works) || works < 0) works = 0;
    }
}
