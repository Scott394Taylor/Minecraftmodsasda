package com.aexm.colonynations.power.strategy;

import java.util.ArrayList;
import java.util.List;

/**
 * A balancing coalition (spec 04 section 4: "Balancing coalition forms against it"; docs/power/design.md section 13.9):
 * factions that all follow Balance toward the same target and are linked to each other by alliances or defensive pacts.
 * Saved in {@code WorldState.coalitions}. Plain data for the JSON save.
 */
public final class Coalition
{
    public static final int VERSION = 1;

    public int version = VERSION;
    public String id;
    /** The faction they balance against. */
    public String target;
    /** Member faction ids, sorted. */
    public List<String> members = new ArrayList<>();
    public long formedDay = -1;
    /** Last day it was found. */
    public long day = -1;

    public void repair()
    {
        if (members == null) members = new ArrayList<>();
        members.removeIf(m -> m == null);
    }
}
