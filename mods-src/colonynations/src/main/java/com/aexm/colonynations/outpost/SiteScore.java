package com.aexm.colonynations.outpost;

import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.diplomacy.Standing;

/**
 * Outposts Phase 4 (docs/outposts/design.md 11.2 to 11.4): the four site terms, the Works and Marshal seats' score, the
 * outpost's purpose and the chance to found on a council day. Pure arithmetic; {@link SiteSearch} reads the terrain.
 */
public final class SiteScore
{
    private SiteScore()
    {
    }

    /** The four terms of one site, each 0 to 1, and the resource that gave R (null when none did). */
    public record Terms(double r, double b, double l, double d, String resource)
    {
    }

    /** The score, the Works and Marshal halves of the numerator, and the purpose ("resource" or "defense"). */
    public record Result(double score, double works, double marshal, String purpose)
    {
    }

    /** R for one resource: min(1, 2 x share) x (0.5 + 0.5 x need). */
    public static double resource(final double share, final double need)
    {
        return Math.min(1, 2 * Math.max(0, share)) * (0.5 + 0.5 * clamp01(need));
    }

    /** One foreign faction's B: rel x clamp(1 - d / borderChunks, 0, 1). */
    public static double border(final OutpostRulesDef.Sites p, final double rel, final double chunks)
    {
        return Math.max(0, rel) * clamp01(1 - chunks / Math.max(1e-9, p.borderChunks));
    }

    /**
     * rel(F) (11.2): at war or Hostile 1.0, Unfriendly 0.8, Cold 0.6, Neutral 0.4, Cordial 0.2; Friendly, Allied or any
     * alliance, defensive pact or vassal tie ({@code tie}) 0.
     */
    public static double rel(final Standing s, final boolean war, final boolean tie)
    {
        if (war)
        {
            return 1.0;
        }
        if (tie || s == null)
        {
            return s == null && !tie ? 0.4 : 0;
        }
        return switch (s)
        {
            case HOSTILE -> 1.0;
            case UNFRIENDLY -> 0.8;
            case COLD -> 0.6;
            case NEUTRAL -> 0.4;
            case CORDIAL -> 0.2;
            case FRIENDLY, ALLIED -> 0;
        };
    }

    /** L = H / (H + e), e = blocks to the parent, x roadFactor when a finished own road passes near the site. */
    public static double link(final OutpostRulesDef.Sites p, final double blocks, final boolean road)
    {
        final double e = Math.max(0, blocks) * (road ? p.roadFactor : 1);
        return p.linkBlocks / (p.linkBlocks + e);
    }

    /**
     * D = 0.4 x clamp(rise / riseBlocks, 0, 1) + 0.3 x steep / 8 + 0.3 x (1 - clamp(slope / slopeBlocks, 0, 1)), with
     * {@code rise} the site's height above the mean of the ring {@code ringOut} chunks out (blocks), {@code steep} the
     * neighbours of the 8 that are water or {@code cliffBlocks} lower, {@code slope} the mean slope of the 5 x 5 footprint
     * in blocks between chunk centres (D-O85).
     */
    public static double defense(final OutpostRulesDef.Sites p, final double rise, final int steep, final double slope)
    {
        return 0.4 * clamp01(rise / Math.max(1e-9, p.riseBlocks)) + 0.3 * Math.max(0, Math.min(8, steep)) / 8.0
            + 0.3 * (1 - clamp01(slope / Math.max(1e-9, p.slopeBlocks)));
    }

    /**
     * 11.3: Score = (wR E_w R + wL E_w L + wB E_m B + wD E_m D) / ((wR + wL) E_w + (wB + wD) E_m); purpose "resource" when
     * the Works half of the numerator is larger, else "defense".
     */
    public static Result score(final OutpostRulesDef.Sites p, final Terms t, final double eWorks, final double eMarshal)
    {
        return score(p, t, eWorks, eMarshal, 1.0);
    }

    /**
     * Same, with the road-link weight wL multiplied by {@code linkWeight}, in the numerator and the denominator: the
     * government's outpost form (Phase 5b, design 12.1: the Shogunate's sekisho x 2, the Sultanate's derbend x 1.5; game
     * balance).
     */
    public static Result score(final OutpostRulesDef.Sites p, final Terms t, final double eWorks, final double eMarshal, final double linkWeight)
    {
        final double wl = p.link * Math.max(0, linkWeight);
        final double works = p.resource * eWorks * t.r() + wl * eWorks * t.l();
        final double marshal = p.border * eMarshal * t.b() + p.defense * eMarshal * t.d();
        final double den = (p.resource + wl) * eWorks + (p.border + p.defense) * eMarshal;
        final double score = den <= 0 ? 0 : (works + marshal) / den;
        return new Result(score, works, marshal, works > marshal ? "resource" : "defense");
    }

    /** 11.4: the chance to found on a council day when the best score reaches minScore. */
    public static double chance(final OutpostRulesDef.Sites p, final double foundingReach)
    {
        return Math.max(0, Math.min(p.chanceMax, p.chance * foundingReach));
    }

    static double clamp01(final double v)
    {
        return Math.max(0, Math.min(1, v));
    }
}
