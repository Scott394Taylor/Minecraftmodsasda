package com.aexm.colonynations.overhaul.diplomacy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One Coalition Crisis (spec 10 section 6.7; docs/overhaul/design.md 10.1 and 10.3), saved in
 * {@code DiplomacyRecord.crises}. Days are Colony Nations days. Additive (schema 2).
 */
public final class Crisis
{
    public static final String COALITION = "coalition";
    public static final String TARGET = "target";
    public static final String NONE = "none";

    public String id;
    /** The crisis type (data {@code crises/}). */
    public String type;
    /** The faction the coalition forms against. */
    public String target;
    /** The faction wronged (whose capital, town or holy city it was), or null (a runaway power). */
    public String victim;
    /** The settlement the crisis is about, or null. */
    public String settlement;
    public long startDay;
    public long endDay;
    /** The target's settlements when it started (goal "take"). */
    public List<String> holdings = new ArrayList<>();
    /** The coalition's members (the victim first when there is one). */
    public List<String> coalition = new ArrayList<>();
    /** Factions on the target's side (its allies or clients). */
    public List<String> supporters = new ArrayList<>();
    /** Sides chosen by player factions: {@link #COALITION}, {@link #TARGET} or {@link #NONE}. */
    public Map<String, String> chosen = new LinkedHashMap<>();
    /** Null while it runs; then {@link #COALITION} or {@link #TARGET}. */
    public String winner;
    public long resolvedDay = -1;

    public Crisis()
    {
    }

    public boolean running()
    {
        return winner == null;
    }

    /** The side {@code faction} is on, or null. */
    public String side(final String faction)
    {
        if (faction == null)
        {
            return null;
        }
        if (faction.equals(target) || supporters.contains(faction))
        {
            return TARGET;
        }
        return coalition.contains(faction) ? COALITION : chosen.get(faction);
    }

    public void repair()
    {
        if (holdings == null) holdings = new ArrayList<>();
        if (coalition == null) coalition = new ArrayList<>();
        if (supporters == null) supporters = new ArrayList<>();
        if (chosen == null) chosen = new LinkedHashMap<>();
    }
}
