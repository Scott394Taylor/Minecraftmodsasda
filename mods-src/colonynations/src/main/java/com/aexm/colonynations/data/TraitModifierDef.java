package com.aexm.colonynations.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Balance of Power trait modifiers (spec 04 "Datapack: trait_modifiers/"; docs/power/design.md section 10.3). One file
 * per leader or government trait, named by the trait id. Phase 2 reads {@code perception}: how much a leader with this
 * trait misjudges rivals' power (+0.2 = sees them 20% stronger than its intelligence says). Phase 3 reads
 * {@code strategies}: a multiplier per response strategy (design section 12.3). Leader traits are fictional (spec 01 section 1.4), so these numbers are game design, not historical claims.
 */
public final class TraitModifierDef
{
    public String id;
    /** "leader" or "government": which trait list {@link #id} belongs to. */
    public String kind = "leader";
    /** Bias on perceived power of rivals (not allies): estimate x (1 + perception). */
    public double perception;
    /** Phase 3: strategy id to a multiplier of its score (1.3 = 30% more likely); a strategy left out is 1. */
    public Map<String, Double> strategies = new LinkedHashMap<>();

    public double strategy(final String id)
    {
        final Double m = strategies.get(id);
        return m == null || m <= 0 ? 1.0 : m;
    }

    public void repair()
    {
        if (kind == null) kind = "leader";
        if (strategies == null) strategies = new LinkedHashMap<>();
    }
}
