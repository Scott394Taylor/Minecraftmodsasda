package com.aexm.colonynations.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A peace term (data/.../peace_terms, spec 01 section 3.4). {@code cost} is what accepting it costs the loser in the
 * peace acceptance formula (design 18.6); {@code effects} are the keys {@code war/Wars#applyTerm} reads
 * (treasuryShare, stockShare, loserLegitimacy, loserInfluence, winnerLegitimacy). Terms of later modules are
 * {@code available = false}.
 */
public final class PeaceTermDef
{
    public String id;
    public double cost;
    public Map<String, Double> effects = new LinkedHashMap<>();
    public boolean available = true;
    public String needs;
    /** Phase 7 (design section 23.5): a clause every peace carries (ransom, prisoner exchange), never a war goal's term. */
    public boolean clause;

    public double effect(final String key)
    {
        return effects.getOrDefault(key, 0.0);
    }
}
