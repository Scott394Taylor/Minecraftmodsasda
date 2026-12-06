package com.aexm.colonynations.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * An institutional government trait (data/.../government_traits, spec 01 section 1.3). Every trait has at least one
 * benefit and one drawback. Effects are keys the simulation reads; Phase 1 applies the stat keys (stability,
 * legitimacy, authority, warSupport) to the starting stats and shows the rest. Name and texts are in the lang file
 * ({@code colonynations.gov_trait.<id>}, {@code .benefit}, {@code .drawback}).
 */
public final class GovTraitDef
{
    public String id;
    public double weight = 1.0;
    public Map<String, Double> benefits = new LinkedHashMap<>();
    public Map<String, Double> drawbacks = new LinkedHashMap<>();
    /** Government id -> roll multiplier (missing = 1). */
    public Map<String, Double> governments = new LinkedHashMap<>();
    /** Climate id -> roll multiplier (missing = 1). */
    public Map<String, Double> climates = new LinkedHashMap<>();

    public double effect(final String key)
    {
        return benefits.getOrDefault(key, 0.0) + drawbacks.getOrDefault(key, 0.0);
    }
}
