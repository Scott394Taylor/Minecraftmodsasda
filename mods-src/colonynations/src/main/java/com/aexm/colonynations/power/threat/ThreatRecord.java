package com.aexm.colonynations.power.threat;

import java.util.ArrayList;
import java.util.List;

/**
 * One saved pair: the threat {@link #observer} perceives from {@link #source} (spec 04 "pair-wise threat ... state,
 * versioned"; {@code WorldState.threats}, keyed {@code observer|source}). Plain data for the JSON save. Every term is
 * 0..1; {@code level}: 0 low, 1 significant, 2 severe (docs/power/design.md section 11.5).
 */
public final class ThreatRecord
{
    public static final int VERSION = 1;

    public int version = VERSION;
    public String observer;
    public String source;
    public long day = -1;
    /** Intelligence level id, error band and the observer's bias when it estimated the source. */
    public String intel = "none";
    public double band;
    public double bias;
    /** The source's Balance of Power as the observer estimates it (middle of the range). */
    public double perceivedBop;
    public double threat;
    public double power;
    public double proximity;
    public double offense;
    public double intent;
    public int level;
    /** Day the level last changed. */
    public long levelDay = -1;
    /** Why the intent is what it is: reason ids, "goal:<goal id>" for a goal (lang colonynations.power.reason.*). */
    public List<String> reasons = new ArrayList<>();

    public static String key(final String observer, final String source)
    {
        return observer + "|" + source;
    }

    public void repair()
    {
        if (reasons == null) reasons = new ArrayList<>();
        if (intel == null) intel = "none";
    }
}
