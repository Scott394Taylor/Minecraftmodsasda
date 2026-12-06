package com.aexm.colonynations.government;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.util.Rng;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Which government a new faction gets (spec 01 section 1.2 "Selection rule"; docs/government/design.md "Selection"):
 * <pre>
 *   w(g) = C(culture, g) * K(g, climate) * S(g, style pack) * P(g, personalities)
 *   C = the culture's weight for g (0 = never)
 *   K = g.climates[climate], or g.otherClimates when the climate is not listed
 *   S = 2 when the settlement's style pack is one of g.stylePacks, else 1
 *   P = product over the nation's personalities of (1 + g.personalityNudge[personality])
 * </pre>
 * Fixed pairings come first: when the style pack is in some government's {@code forcedStylePacks}, only those
 * governments are candidates (C counts as 1), so a Nordic Spruce faction is always a Jarldom. The Kingdom name form
 * belongs to the Monarchy only ({@link Governments#nameForm}), so a Kingdom is always a Monarchy.
 */
public final class GovernmentSelector
{
    public static final double STYLE_MATCH = 2.0;

    /** One candidate with every factor, so the choice can be explained and tested. */
    public record Weight(String government, double culture, double climate, double style, double personality, boolean forced)
    {
        public double total()
        {
            return Math.max(0, culture) * Math.max(0, climate) * style * Math.max(0, personality);
        }
    }

    private GovernmentSelector()
    {
    }

    public static List<Weight> weights(final Content content, final CultureDef culture, final String climate, final String stylePack,
                                       final List<String> personalities)
    {
        final List<Weight> out = new ArrayList<>();
        if (stylePack != null)
        {
            for (final GovernmentDef g : content.governments.values())
            {
                if (g.forcedStylePacks.contains(stylePack))
                {
                    out.add(weight(g, 1.0, climate, stylePack, personalities, true));
                }
            }
            if (!out.isEmpty())
            {
                return out;
            }
        }
        if (culture != null)
        {
            for (final Map.Entry<String, Double> e : culture.governments.entrySet())
            {
                final GovernmentDef g = content.governments.get(e.getKey());
                if (g != null && e.getValue() != null && e.getValue() > 0)
                {
                    out.add(weight(g, e.getValue(), climate, stylePack, personalities, false));
                }
            }
        }
        if (out.isEmpty())
        {
            // A culture without government weights (a datapack mistake): every government is equally likely before climate.
            for (final GovernmentDef g : content.governments.values())
            {
                out.add(weight(g, 1.0, climate, stylePack, personalities, false));
            }
        }
        return out;
    }

    private static Weight weight(final GovernmentDef g, final double c, final String climate, final String stylePack,
                                 final List<String> personalities, final boolean forced)
    {
        final double style = stylePack != null && g.stylePacks.contains(stylePack) ? STYLE_MATCH : 1.0;
        double p = 1.0;
        if (personalities != null)
        {
            for (final String id : personalities)
            {
                p *= 1.0 + g.personalityNudge.getOrDefault(id, 0.0);
            }
        }
        return new Weight(g.id, c, g.climateWeight(climate), style, Math.max(0, p), forced);
    }

    /** The government for these inputs; null only when no government exists at all. */
    public static String choose(final Content content, final CultureDef culture, final String climate, final String stylePack,
                                final List<String> personalities, final SplittableRandom rng)
    {
        final List<Weight> weights = weights(content, culture, climate, stylePack, personalities);
        final Map<String, Double> pool = new LinkedHashMap<>();
        for (final Weight w : weights)
        {
            pool.put(w.government(), w.total());
        }
        final String pick = Rng.weighted(rng, pool);
        if (pick != null)
        {
            return pick;
        }
        // Every weight was 0 (a climate multiplier of 0 everywhere): fall back to the first candidate.
        return weights.isEmpty() ? null : weights.get(0).government();
    }

    /**
     * Governments a player colony may choose (spec section 4): the fixed pairing of its style pack if there is one;
     * otherwise every government that suits its style pack or lists its climate (or suits every climate). With
     * {@code any} (config government.playerAnyGovernment) or when nothing fits, all governments.
     */
    public static List<String> eligibleForPlayer(final Content content, final String climate, final String stylePack, final boolean any)
    {
        final List<String> all = new ArrayList<>(content.governments.keySet());
        if (any)
        {
            return all;
        }
        final List<String> forced = new ArrayList<>();
        final List<String> out = new ArrayList<>();
        for (final GovernmentDef g : content.governments.values())
        {
            if (stylePack != null && g.forcedStylePacks.contains(stylePack))
            {
                forced.add(g.id);
            }
            final boolean style = stylePack != null && g.stylePacks.contains(stylePack);
            final boolean clim = (climate != null && g.climates.containsKey(climate) && g.climates.get(climate) >= 1.0) || g.otherClimates >= 1.0;
            if (style || clim)
            {
                out.add(g.id);
            }
        }
        if (!forced.isEmpty())
        {
            return forced;
        }
        return out.isEmpty() ? all : out;
    }
}
