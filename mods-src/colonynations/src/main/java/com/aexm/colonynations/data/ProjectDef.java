package com.aexm.colonynations.data;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A joint project type (data/.../projects). Costs and upkeep are in resource units; rules in project/Projects (docs/14). */
public final class ProjectDef
{
    public String id;
    public Map<String, Double> cost = new LinkedHashMap<>();
    public int buildDays = 10;
    public Map<String, Double> upkeepPerWeek = new LinkedHashMap<>();
    public String requiresTreaty;
    /** Where it may be built: border, either, midpoint. */
    public List<String> sites = new ArrayList<>();
    public List<JsonObject> benefits = new ArrayList<>();
    /** Optional blueprint name in the culture pack or this mod's own pack; null = no physical structure. */
    public String blueprint;
    /** Value of the project to the AI per factor tag, weighed like treaty factors (docs/03 B3, docs/14). */
    public Map<String, Double> factors = new LinkedHashMap<>();
    /** Risk a low-trust partner brings (scaled by (100 - trust) / 100), as for treaties. */
    public double risk = 0;
    /** Minimum standing id for the AI to consider it. */
    public String requiresStanding = "neutral";
    /** Days both sides have to deliver their share after agreeing. */
    public int fundingDays = 28;
    /** A border project (spec 03 section 4.1 "roads, bridges, border markets"): worth more between neighbours. */
    public boolean border;
}
