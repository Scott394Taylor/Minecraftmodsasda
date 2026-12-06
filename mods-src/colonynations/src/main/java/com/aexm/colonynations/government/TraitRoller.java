package com.aexm.colonynations.government;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.GovTraitDef;
import com.aexm.colonynations.data.LeaderTraitDef;
import com.aexm.colonynations.util.Rng;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Trait rolls (spec 01 sections 1.3 and 1.4; docs/government/design.md "Traits"). Government traits: two at
 * founding, without repeats, each weighted
 * <pre>w(t) = t.weight * t.governments[g] * t.climates[climate] * culture.traitWeights[t]     (a missing entry = 1)</pre>
 * Leader traits: two, weighted by {@code t.weight}; after each pick, the picked trait and every trait that excludes
 * it or that it excludes leave the pool (a leader is never both Brave and Cautious).
 */
public final class TraitRoller
{
    public static final int COUNT = 2;

    private TraitRoller()
    {
    }

    public static Map<String, Double> governmentTraitWeights(final Content content, final String government, final String climate,
                                                             final CultureDef culture)
    {
        final Map<String, Double> pool = new LinkedHashMap<>();
        for (final GovTraitDef t : content.govTraits.values())
        {
            double w = Math.max(0, t.weight);
            w *= government == null ? 1.0 : t.governments.getOrDefault(government, 1.0);
            w *= climate == null ? 1.0 : t.climates.getOrDefault(climate, 1.0);
            w *= culture == null ? 1.0 : culture.traitWeights.getOrDefault(t.id, 1.0);
            pool.put(t.id, w);
        }
        return pool;
    }

    public static List<String> governmentTraits(final Content content, final String government, final String climate, final CultureDef culture,
                                                final SplittableRandom rng, final int count)
    {
        final Map<String, Double> pool = governmentTraitWeights(content, government, climate, culture);
        final List<String> out = new ArrayList<>();
        while (out.size() < count)
        {
            final String pick = Rng.weighted(rng, pool);
            if (pick == null)
            {
                break;
            }
            out.add(pick);
            pool.remove(pick);
        }
        return out;
    }

    public static List<String> leaderTraits(final Content content, final SplittableRandom rng, final int count)
    {
        final Map<String, Double> pool = new LinkedHashMap<>();
        for (final LeaderTraitDef t : content.leaderTraits.values())
        {
            pool.put(t.id, Math.max(0, t.weight));
        }
        final List<String> out = new ArrayList<>();
        while (out.size() < count)
        {
            final String pick = Rng.weighted(rng, pool);
            if (pick == null)
            {
                break;
            }
            out.add(pick);
            pool.remove(pick);
            final LeaderTraitDef picked = content.leaderTraits.get(pick);
            pool.keySet().removeIf(other -> picked.excludes.contains(other) || content.leaderTraits.get(other).excludes.contains(pick));
        }
        return out;
    }
}
