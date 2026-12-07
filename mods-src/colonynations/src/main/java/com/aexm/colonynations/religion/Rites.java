package com.aexm.colonynations.religion;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TraditionDef;

import java.util.Comparator;
import java.util.List;

/**
 * Religion Phase 5a part 4 (spec 07 "Relationship to other modules": "Religion is one factor in compatibility",
 * "Clergy can officiate weddings"; spec 07 section 4, life events: "Clergy officiate weddings and funerals
 * (Relationship module)", "Tradition-specific rites"; decision D-R4: a mild compatibility factor only, no rule forbids
 * interfaith marriage; docs/religion/design.md section 23). The pure rules Colony Relations reads over NeoForge IMC
 * ({@code integration/FaithLink}):
 * <pre>
 *   affinity(a, b)      0 when either faith is unknown; +1 for the same tradition; -1 / C for two traditions, where C is
 *                       their conversion compatibility (design 7.1; 1.5 between Latin Christianity and Utraquism gives
 *                       -0.67). Colony Relations multiplies it by its own weight (faithAffinity, default 5 on its
 *                       -50..+50 affinity baseline). Never a ban: the baseline only sets where affinity drifts.
 *   officiates(t, g, r) the tradition's data lists rite r with a cited basis and government g is not one of its
 *                       exceptions (design 23.2 table: Latin weddings except the Gaelic clan chiefdom, F47).
 *   weddingFaith(a, b)  the couple's shared tradition, or null: a mixed couple marries at the Town Hall as before.
 *   serves(state, t)    temple clergy serve their faction's state religion, so they officiate only for its adherents.
 *   choose(candidates)  the officiant: the clergy of the highest-level temple, first hired first, then the lowest id.
 * </pre>
 */
public final class Rites
{
    public static final String WEDDING = "wedding";
    public static final String FUNERAL = "funeral";
    public static final List<String> ALL = List.of(WEDDING, FUNERAL);

    /** Config {@code religion.relationsLink}: off, Colony Relations sees no faith and no officiant. */
    public record Settings(boolean enabled)
    {
        public static Settings defaults()
        {
            return new Settings(true);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    /** One clergy worker who could officiate: the temple's level and the worker's place in its hiring order. */
    public record Candidate(int citizenId, String name, int templeLevel, int index)
    {
    }

    private static final Comparator<Candidate> ORDER = Comparator.comparingInt((Candidate c) -> -c.templeLevel())
        .thenComparingInt(Candidate::index)
        .thenComparingInt(Candidate::citizenId);

    private Rites()
    {
    }

    private static boolean blank(final String s)
    {
        return s == null || s.isBlank();
    }

    /** The faith factor for two citizens' traditions, in -1..+1 (see the class comment). */
    public static double affinity(final Content content, final String a, final String b)
    {
        if (blank(a) || blank(b))
        {
            return 0.0;
        }
        if (a.equals(b))
        {
            return 1.0;
        }
        final TraditionDef ta = content == null ? null : content.traditions.get(a);
        final TraditionDef tb = content == null ? null : content.traditions.get(b);
        final double c = Math.max(ta == null ? 1.0 : ta.compatibilityWith(b), tb == null ? 1.0 : tb.compatibilityWith(a));
        return -1.0 / Math.max(1.0, c);
    }

    /** Whether the tradition's clergy officiate this rite under this government (its data row, minus exceptions). */
    public static boolean officiates(final TraditionDef t, final String government, final String rite)
    {
        if (t == null || rite == null || t.rites == null)
        {
            return false;
        }
        final TraditionDef.RiteRow row = t.rites.get(rite);
        return row != null && !blank(row.basis) && (government == null || row.except == null || !row.except.containsKey(government));
    }

    /** The tradition a couple marries in: the one they share, or null for a mixed or unknown couple. */
    public static String weddingFaith(final String a, final String b)
    {
        return !blank(a) && a.equals(b) ? a : null;
    }

    /** Temple clergy serve their faction's state religion: they officiate only for its adherents. */
    public static boolean serves(final String stateReligion, final String tradition)
    {
        return !blank(tradition) && tradition.equals(stateReligion);
    }

    /** The officiant among the colony's clergy, or null when there is none. */
    public static Candidate choose(final List<Candidate> candidates)
    {
        return candidates == null ? null : candidates.stream().min(ORDER).orElse(null);
    }
}
