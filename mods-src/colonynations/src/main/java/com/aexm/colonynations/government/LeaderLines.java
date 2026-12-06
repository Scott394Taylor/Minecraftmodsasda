package com.aexm.colonynations.government;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.LeaderLineSet;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.util.Rng;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Which line a faction's leader speaks (spec 01 section 5.3; docs/government/design.md section 17). Pure.
 * <p>
 * The candidates are the government's lines for the context (for a greeting, of the standing's band) and the
 * trait-flavoured lines of the leader's traits. With at least one trait line available the leader speaks a trait
 * line with probability {@link #TRAIT_CHANCE}, otherwise a government line; each pick is uniform. The roll comes
 * from the leader's seed, the context and a salt (the caller passes the day and what the line is about), so the same
 * answer to the same proposal on the same day reads the same.
 */
public final class LeaderLines
{
    public static final List<String> CONTEXTS = List.of("greeting", "accept", "refuse", "demand", "threaten", "war", "peace");
    public static final List<String> BANDS = List.of("hostile", "neutral", "warm");
    /** Chance of a trait-flavoured line when the leader has one for the context (game design). */
    public static final double TRAIT_CHANCE = 0.3;
    private static final long SALT = 0x11E5L;

    private LeaderLines()
    {
    }

    /** Hostile and Unfriendly: hostile; Friendly and Allied: warm; the rest: neutral. */
    public static String band(final Standing s)
    {
        if (s == null)
        {
            return "neutral";
        }
        return switch (s)
        {
            case HOSTILE, UNFRIENDLY -> "hostile";
            case FRIENDLY, ALLIED -> "warm";
            default -> "neutral";
        };
    }

    /** The government's lines for a context (and band, for greetings), as lang keys. */
    public static List<String> governmentLines(final Content content, final String government, final String context, final String band)
    {
        final LeaderLineSet set = government == null ? null : content.leaderLines.get(government);
        return set == null || set.government == null ? List.of() : keys(set, context, band);
    }

    /** The trait-flavoured lines of the leader's traits for a context, as lang keys. */
    public static List<String> traitLines(final Content content, final List<String> traits, final String context, final String band)
    {
        final List<String> out = new ArrayList<>();
        for (final String t : traits)
        {
            final LeaderLineSet set = content.leaderLines.get("trait_" + t);
            if (set != null && t.equals(set.trait))
            {
                out.addAll(keys(set, context, band));
            }
        }
        return out;
    }

    private static List<String> keys(final LeaderLineSet set, final String context, final String band)
    {
        final List<String> out = new ArrayList<>();
        for (final LeaderLineSet.Line l : set.lines)
        {
            if (context.equals(l.context) && (l.band == null || band == null || l.band.equals(band)))
            {
                out.add(set.key(l));
            }
        }
        return out;
    }

    /**
     * The lang key of the line the leader of {@code n} speaks, or null when there is none (no government, or the
     * data has no line for the context). {@code band} is used for greetings (null: any band).
     */
    public static String pick(final Content content, final Nation n, final String context, final String band, final long salt)
    {
        if (n == null)
        {
            return null;
        }
        final List<String> gov = governmentLines(content, n.government, context, band);
        final List<String> traits = n.gov == null ? List.of() : traitLines(content, n.gov.leaderTraits, context, band);
        if (gov.isEmpty() && traits.isEmpty())
        {
            return null;
        }
        final SplittableRandom r = new SplittableRandom(Rng.mix(n.leaderSeed ^ salt * 0x9E3779B97F4A7C15L ^ context.hashCode() ^ SALT));
        final boolean trait = gov.isEmpty() || (!traits.isEmpty() && r.nextDouble() < TRAIT_CHANCE);
        final List<String> from = trait ? traits : gov;
        return from.get(r.nextInt(from.size()));
    }
}
