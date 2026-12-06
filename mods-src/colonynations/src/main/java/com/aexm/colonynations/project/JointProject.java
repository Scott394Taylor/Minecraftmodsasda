package com.aexm.colonynations.project;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A joint project between two nations (Workstream C). Phase 5 runs the lifecycle; the funding math is here now
 * so treaties and the Projects board can show it. Lifecycle: PROPOSED, NEGOTIATING, FUNDING, BUILDING, COMPLETE,
 * DECAYING, ABANDONED.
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
    public String a;
    public String b;
    /** Share of the cost party a pays (0..1); b pays the rest. */
    public double shareA = 0.5;
    public Stage stage = Stage.PROPOSED;
    /** Contributions so far, by party id then resource id. */
    public Map<String, Map<String, Double>> paid = new LinkedHashMap<>();
    public long fundingDeadlineDay = -1;
    public double buildProgress;
    public double condition = 1.0;
    public String siteDimension;
    public int siteX;
    public int siteZ;
}
