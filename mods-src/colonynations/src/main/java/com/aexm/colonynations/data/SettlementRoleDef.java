package com.aexm.colonynations.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A settlement role in a faction (data/.../settlement_roles, spec 02 section 2 "Specialization";
 * docs/factions/design.md section 12.5). A role multiplies some of a settlement's resource production; the effect is
 * scaled by the settlement's connectivity. These are game-balance values, not historical claims.
 * <ul>
 *   <li>{@code capitalOnly}: only the faction capital takes it (and the capital always does).</li>
 *   <li>{@code assignable}: false for roles another module assigns (outposts, spec 05).</li>
 *   <li>{@code match}: building type to weight; the role's score for a settlement is the sum of weight x level.</li>
 *   <li>{@code requires}: building type to minimum level, all needed for the role.</li>
 *   <li>{@code bonus}: resource id to production multiplier at full connectivity (1.15 = +15%).</li>
 * </ul>
 */
public final class SettlementRoleDef
{
    public String id;
    public boolean capitalOnly;
    public boolean assignable = true;
    public Map<String, Double> match = new LinkedHashMap<>();
    public Map<String, Integer> requires = new LinkedHashMap<>();
    public Map<String, Double> bonus = new LinkedHashMap<>();
    /** Multiplier on the guards this settlement sends to its neighbours (fortress 1.5). */
    public double reinforcement = 1.0;
}
