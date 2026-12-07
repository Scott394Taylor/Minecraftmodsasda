package com.aexm.colonynations.power.strategy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One saved choice: the strategy {@link #observer} follows toward {@link #target} (spec 04 "pair-wise threat and
 * strategy state, versioned"; {@code WorldState.strategies}, keyed {@code observer|target}). Plain data for the JSON
 * save. Only AI factions choose strategies; a player decides for their own faction.
 */
public final class StrategyRecord
{
    public static final int VERSION = 1;

    public int version = VERSION;
    public String observer;
    public String target;
    /** Strategy id ({@link Strategy#id()}). */
    public String strategy;
    /** Day the strategy was chosen, and the threat score then (hysteresis, design 12.4). */
    public long sinceDay = -1;
    public double threatAtChoice;
    /** Last day it was worked out, the threat that day and the chosen strategy's score. */
    public long day = -1;
    public double threat;
    public double score;
    /**
     * True when the target is a threat (significant or severe); false for an opportunity (a weaker or distracted
     * neighbour) or a runaway leader that is no threat ({@link #runaway} above 0).
     */
    public boolean threatPair = true;
    /** Balance chosen by a very weak faction: it seeks a protector rather than arming against the threat itself. */
    public boolean protector;
    /** How far the target runs ahead of every other faction the observer knows, 0..1 (D-P40); above 0 for a runaway leader. */
    public double runaway;
    /** Every candidate strategy's score that day (design 12.3), for the command and the panel. */
    public Map<String, Double> scores = new LinkedHashMap<>();
    /** Every strategy's fit to the situation that day, 0..1 (design 12.2). */
    public Map<String, Double> fits = new LinkedHashMap<>();
    /** Strategies the observer could not choose and why ("bandwagon:honour"). */
    public List<String> blocked = new ArrayList<>();

    public static String key(final String observer, final String target)
    {
        return observer + "|" + target;
    }

    public Strategy strategy()
    {
        return Strategy.of(strategy);
    }

    public void repair()
    {
        if (scores == null) scores = new LinkedHashMap<>();
        if (fits == null) fits = new LinkedHashMap<>();
        if (blocked == null) blocked = new ArrayList<>();
    }
}
