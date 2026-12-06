package com.aexm.colonynations.project;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A joint project between a player nation ({@link #a}) and an AI nation ({@link #b}) (spec Workstream C, Phase 5).
 * Plain data saved with the world; the rules are in {@link Projects} and {@link Funding} (docs/14-phase-5.md).
 * <pre>
 *   NEGOTIATING  the AI answered with a counter-offer (another cost split), open until offerUntilDay
 *   FUNDING      both sides deliver their share until fundingDeadlineDay
 *   BUILDING     fully funded; built in buildDays (simulated)
 *   COMPLETE     benefits apply; weekly upkeep
 *   DECAYING     an upkeep was missed: benefits paused, condition falls each missed week
 *   ABANDONED    only in the ledger (the project is removed)
 * </pre>
 */
public final class JointProject
{
    public enum Stage
    {
        PROPOSED,
        NEGOTIATING,
        FUNDING,
        BUILDING,
        COMPLETE,
        DECAYING,
        ABANDONED
    }

    public String id;
    public String type;
    /** Party a: the player nation that proposed it. */
    public String a;
    /** Party b: the AI nation. */
    public String b;
    /** Share of the cost party a pays (0..1); b pays the rest. Upkeep is split the same way. */
    public double shareA = 0.5;
    public Stage stage = Stage.PROPOSED;
    /** Contributions so far, by party id then resource id (resource units). */
    public Map<String, Map<String, Double>> paid = new LinkedHashMap<>();
    public long fundingDeadlineDay = -1;
    public double buildProgress;
    /** 1 = in good repair; each missed upkeep week takes 0.25; at 0 it is abandoned. */
    public double condition = 1.0;
    public String siteDimension;
    public int siteX;
    public int siteZ;

    /** The AI town the project is built with (site "either" is this town). */
    public String town;
    /** The player colony that funds it from its warehouse. */
    public int colonyId = -1;
    public String dimension;
    /** UUID and name of the player who proposed it (gets the chat messages). */
    public String player;
    public String playerName;
    public long proposedDay;
    /** NEGOTIATING: the AI's offer stands until this day. */
    public long offerUntilDay = -1;
    public long buildStartDay = -1;
    public long completeDay = -1;
    public long nextUpkeepDay = -1;
    /** Shared granary: food units in store. */
    public double reserve;
    /**
     * Phase 5 part 2 (design 20.1): while a war runs between {@link #a} and {@link #b} a built project is a contested
     * objective; this is the side that holds it (null: neither, as at the start of every war). Cleared at peace.
     */
    public String heldBy;
    /** Items the player delivered (item id to count), returned if the AI reneges. */
    public Map<String, Integer> delivered = new LinkedHashMap<>();
}
