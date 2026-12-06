package com.aexm.colonynations.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A leader's personal trait (data/.../leader_traits, spec 01 section 1.4): at least one benefit and one drawback.
 * Traits listed in {@code excludes} never roll together with this one (Brave and Cautious).
 */
public final class LeaderTraitDef
{
    public String id;
    public double weight = 1.0;
    public Map<String, Double> benefits = new LinkedHashMap<>();
    public Map<String, Double> drawbacks = new LinkedHashMap<>();
    public List<String> excludes = new ArrayList<>();
    /** Government Phase 3: how much this trait favours a ministry's plan when the leader arbitrates (missing = 1). */
    public Map<String, Double> ministries = new LinkedHashMap<>();

    public double effect(final String key)
    {
        return benefits.getOrDefault(key, 0.0) + drawbacks.getOrDefault(key, 0.0);
    }
}
