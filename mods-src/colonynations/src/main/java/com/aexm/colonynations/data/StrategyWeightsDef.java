package com.aexm.colonynations.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Balance of Power Phase 3 (spec 04 section 3.1, "Datapack: strategy_weights/"; docs/power/design.md section 12): how
 * much a government leans to each response strategy. One file per government, named by the government id. A weight is
 * a claim about the government's historical model and cites the Historical Basis appendix, section 16
 * (docs/government/historical-basis.md): 2.0 documented as a main behaviour, 1.5 secondary, partial or debated
 * (labelled), 0.5 documented as opposed, 1 not documented (neutral, not a claim). A strategy left out weighs 1.
 */
public final class StrategyWeightsDef
{
    public String id;
    /** Strategy id (balance, bandwagon, buck_pass, opportunist, hegemonic, seclusion, accommodate) to weight. */
    public Map<String, Double> weights = new LinkedHashMap<>();
    /** Strategy id to its sources ("basis-strategies B3", "basis-polis S1"), as {@code expansion_drive} cites them. */
    public Map<String, List<String>> basis = new LinkedHashMap<>();
    /** A label for the whole row, for instance that no foreign policy of the model was documented (UNVERIFIED). */
    public String note;

    public double weight(final String strategy)
    {
        final Double w = weights.get(strategy);
        return w == null || w <= 0 ? 1.0 : w;
    }

    public void repair()
    {
        if (weights == null) weights = new LinkedHashMap<>();
        if (basis == null) basis = new LinkedHashMap<>();
        for (final Map.Entry<String, List<String>> e : basis.entrySet())
        {
            if (e.getValue() == null) e.setValue(new ArrayList<>());
        }
    }
}
