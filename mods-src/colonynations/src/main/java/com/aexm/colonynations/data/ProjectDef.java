package com.aexm.colonynations.data;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A joint project type (data/.../projects). Phase 5 builds them; costs and benefits are defined now. */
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
}
