package com.aexm.colonynations.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A government policy (data/.../policies; spec 01 section 2.1; docs/government/design.md section 11).
 * <ul>
 *   <li>{@code government}: null for the shared pool, else the only government that may adopt it (its unique
 *       mechanic). A unique policy is a historical claim: {@code basis} names its source in the Historical Basis
 *       appendix ("basis-&lt;government&gt; S&lt;n&gt;"). Shared policies are game mechanics and make no claim.</li>
 *   <li>{@code group}: at most one adopted policy per group (light or heavy taxes, open markets or protectionism).</li>
 *   <li>{@code effects}: stability, legitimacy, authority and warSupport shift the stat's target (points);
 *       influence is points a day; morale shifts a simulated settlement's morale target; production, build and
 *       consumption are fractions added to 1 for a simulated settlement's output, construction speed and food use.</li>
 *   <li>{@code cost}: Influence paid to adopt it.</li>
 *   <li>{@code goals}: goal id to how much an AI faction with that goal wants it (primary in full, secondary half).</li>
 *   <li>{@code ministry}: the council ministry that handles it when a player delegates (steward, envoy, marshal,
 *       works, spiritual); "leader" for a government's unique policy, which is never delegated.</li>
 * </ul>
 */
public final class PolicyDef
{
    public String id;
    public String government;
    public String group;
    public Map<String, Double> effects = new LinkedHashMap<>();
    public double cost = 20;
    public Map<String, Double> goals = new LinkedHashMap<>();
    public String basis;
    public String ministry = SOVEREIGN;

    /** Ministry value of a policy only the sovereign decides. */
    public static final String SOVEREIGN = "leader";

    public double effect(final String key)
    {
        return effects.getOrDefault(key, 0.0);
    }

    public boolean unique()
    {
        return government != null && !government.isEmpty();
    }
}
