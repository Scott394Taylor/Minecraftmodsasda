package com.aexm.colonynations.overhaul.diplomacy;

import java.util.ArrayList;
import java.util.List;

/**
 * One grievance score G(holder &lt;- target) (spec 10 section 6.3; docs/overhaul/design.md 8.4 and 8.8): what the victim
 * {@code holder} holds against the transgressor {@code target}, 0 and up, decaying each overhaul day. Saved in
 * {@code DiplomacyRecord.grievances} under {@link Grievances#key}. Not 01's {@code war/Grievance}, which is a casus belli
 * claim (design section 0).
 */
public final class GrievanceScore
{
    public String holder;
    public String target;
    public double value;
    /**
     * The continuing transgressions ({@code capital_occupied}, {@code forced_conversion}) seen at the last daily run: while
     * one lasts the score decays more slowly, and it adds its value only when it starts.
     */
    public List<String> continuing = new ArrayList<>();
    /** The rule that last added to the score and the Colony Nations day it did (-1: none yet). */
    public String lastRule;
    public long lastDay = -1;

    public GrievanceScore()
    {
    }

    public GrievanceScore(final String holder, final String target)
    {
        this.holder = holder;
        this.target = target;
    }

    public void repair()
    {
        if (!(value >= 0) || Double.isInfinite(value))
        {
            value = 0;
        }
        value = Math.min(value, Grievances.MAX);
        if (continuing == null)
        {
            continuing = new ArrayList<>();
        }
        continuing.removeIf(java.util.Objects::isNull);
        if (lastDay < -1)
        {
            lastDay = -1;
        }
    }
}
