package com.aexm.colonynations.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * How one MineColonies building counts in the abstract economy (data/.../building_profiles). {@code type} is the
 * MineColonies building registry path (ModBuildings, e.g. "residence"); {@code blueprint} is the blueprint file
 * name without level and extension (e.g. "residence" for residence1..5.blueprint), looked up in the culture's
 * style pack by name with Structurize's StructurePacks.findBlueprint (docs/00 section 2).
 */
public final class BuildingProfile
{
    public String type;
    public String blueprint;
    /** Output per building level per day, by resource id. */
    public Map<String, Double> produces = new LinkedHashMap<>();
    /** Citizens housed per level (MineColonies: a residence houses as many citizens as its level). */
    public double housingPerLevel = 0;
    public double defensePerLevel = 0;
    public double prestigePerLevel = 0;
    /** Build points per level (cost = buildPoints * level). */
    public double buildPoints = 5;
    public int maxLevel = 5;
    /** Earliest tier that builds it. */
    public String minTier = "hamlet";
    /** True if the planner may build more than one. */
    public boolean repeatable = false;
}
