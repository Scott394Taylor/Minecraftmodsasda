package com.aexm.colonynations.data;

import java.util.ArrayList;
import java.util.List;

/** A government type (data/.../governments). Sets decision speed, treaty access and how hard it is to convince. */
public final class GovernmentDef
{
    public String id;
    /** In-game days between this nation's own diplomacy decisions. */
    public int decisionIntervalDays = 3;
    /** Treaty type ids this government may sign. Empty = all. */
    public List<String> allowedTreaties = new ArrayList<>();
    /** Utility a proposal must reach before it is accepted (docs/03, "Proposal evaluation"). */
    public double acceptanceThreshold = 6.0;
    /** Chance per decision that the leader changes (events: "leader changes"). */
    public double successionChance = 0.01;
}
