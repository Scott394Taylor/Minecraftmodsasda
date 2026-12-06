package com.aexm.colonynations.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A faction goal (data/.../goals, spec 02 sections 3.2, 3.3 and 4.1; docs/factions/design.md section 13).
 * <pre>
 *   score = government weight x geography (climate x terrain) x culture x leader (traits x personalities)
 *           x government traits x seed jitter
 * </pre>
 * Every map is a multiplier table; a key that is not listed counts as 1.
 * <ul>
 *   <li>{@code governments}: government id to base weight. Spec 00 Rule 1: a weight other than 1 must name its source
 *       in {@code basis} (an anchor and source id of the Historical Basis appendix). A government without a documented
 *       aim for this goal keeps 1.</li>
 *   <li>{@code climates}, {@code terrain}: geography modifiers (climate of the capital, terrain ids around it).</li>
 *   <li>{@code cultures}, {@code govTraits}, {@code leaderTraits}, {@code personalities}: the other modifiers.</li>
 *   <li>{@code actions}: what the goal makes the faction do more or less (found_settlement, propose_trade,
 *       send_missionaries, raid, demand_tribute, build_road).</li>
 *   <li>{@code factors}: treaty factor tags (trade, peace, security, ...) the goal values more or less.</li>
 *   <li>{@code needs}: build-planner needs (food, housing, defense, production, prestige) it weighs more or less; the
 *       spec's "build core building" and "fortify" actions are these needs.</li>
 * </ul>
 */
public final class GoalDef
{
    public String id;
    public Map<String, Double> governments = new LinkedHashMap<>();
    public Map<String, String> basis = new LinkedHashMap<>();
    public Map<String, Double> climates = new LinkedHashMap<>();
    public Map<String, Double> terrain = new LinkedHashMap<>();
    public Map<String, Double> cultures = new LinkedHashMap<>();
    public Map<String, Double> govTraits = new LinkedHashMap<>();
    public Map<String, Double> leaderTraits = new LinkedHashMap<>();
    public Map<String, Double> personalities = new LinkedHashMap<>();
    public Map<String, Double> actions = new LinkedHashMap<>();
    public Map<String, Double> factors = new LinkedHashMap<>();
    public Map<String, Double> needs = new LinkedHashMap<>();

    /** Fills maps a datapack left out. */
    public void repair()
    {
        if (governments == null) governments = new LinkedHashMap<>();
        if (basis == null) basis = new LinkedHashMap<>();
        if (climates == null) climates = new LinkedHashMap<>();
        if (terrain == null) terrain = new LinkedHashMap<>();
        if (cultures == null) cultures = new LinkedHashMap<>();
        if (govTraits == null) govTraits = new LinkedHashMap<>();
        if (leaderTraits == null) leaderTraits = new LinkedHashMap<>();
        if (personalities == null) personalities = new LinkedHashMap<>();
        if (actions == null) actions = new LinkedHashMap<>();
        if (factors == null) factors = new LinkedHashMap<>();
        if (needs == null) needs = new LinkedHashMap<>();
    }
}
