package com.aexm.colonynations.government;

/**
 * Government Phase 7 part 3 (spec 01 hard constraints: "Where a historical franchise was restricted (for example,
 * Athenian citizenship), document it in the Historical Basis appendix and make the in-game franchise configurable
 * (default: all adult citizens)"; docs/government/design.md section 25.6). Pure.
 * <p>
 * The franchise is who counts for a player faction's Popular Support (spec 01 section 2: Popular Support derives from
 * happiness; the Polis's Assembly votes are weighted by it). Children never count. Captives never count: they are not
 * citizens of the faction that holds them (a reading, D-G24).
 * <ul>
 *   <li>{@link Rule#ALL_ADULTS} (the default, a labeled departure for the Polis): every adult citizen.</li>
 *   <li>{@link Rule#HISTORICAL}: for the Polis, adult men only: the Athenian Assembly was "the body of male citizens 18
 *       years of age or over" (Historical Basis section 6, S8). Foreigners have no in-game counterpart. Other
 *       governments have no documented franchise in this mod, so the rule changes nothing for them.</li>
 * </ul>
 */
public final class Franchise
{
    public enum Rule
    {
        ALL_ADULTS,
        HISTORICAL
    }

    /** Spec 01: the in-game franchise defaults to all adult citizens. */
    public static final Rule DEFAULT = Rule.ALL_ADULTS;
    public static final String POLIS = "polis";

    /** Server config {@code government.polisFranchise}, set each tick by the server (tests keep the default). */
    public static volatile Rule rule = DEFAULT;

    private Franchise()
    {
    }

    /** Whether a citizen counts for its faction's Popular Support under {@code rule}. */
    public static boolean counts(final Rule rule, final String government, final boolean child, final boolean female, final boolean captive)
    {
        if (child || captive)
        {
            return false;
        }
        return rule != Rule.HISTORICAL || !POLIS.equals(government) || !female;
    }
}
