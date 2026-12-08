package com.aexm.colonynations.territory;

/**
 * What border adjacency does (spec 03 section 4.1; docs/territory/design.md section 10.3 with worked examples). Every
 * number here is game balance, not a historical claim; all of them are server config ({@code territory.adjacency}).
 * Pure.
 * <pre>
 *   a = min(1, border / borderFull)                 how long the shared border is, 0..1
 *   c = min(1, contested / contestedFull)           how much of it is contested, 0..1
 *   e = emerald / (2 border)                        emerald share of the border chunks, 0..1 (Emerald Economy)
 *   pressure = min(1, 0.5 a + 0.5 c + emeraldWeight x e)   0..1; emeraldWeight 0 without the economy
 *   target T = +cap x pressure  with Open Borders or an Alliance in force
 *            = -cap x pressure  otherwise
 *   the border opinion modifier B moves towards T each day:
 *     growing away from 0 towards T:            by rate x pressure (the daily drift)
 *     larger than T, or on the other side of 0: by rate, and stops at 0 before it changes sign
 *   (without a border, pressure 0 and T = 0: B fades back to 0 by rate a day)
 *   dispute chance/day = min(disputeMax, contested x disputePerChunk)   (AI pairs; see BorderDay)
 *   proximity = wL a + wC c + wP exp(-capitalDistance / capitalScale) + wO min(1, outposts / outpostsFull)
 *   caravan risk x (1 - tradeRiskCut x a)
 *   border project value + projectValue x a   (trade road, bridge or harbour, market fair)
 * </pre>
 */
public final class BorderEffects
{
    /** Settings (config {@code territory.adjacency}). */
    public record Params(int borderFull, int contestedFull, double driftRate, double driftCap, double disputePerChunk, double disputeMax,
                         double wBorder, double wContested, double wCapital, double wOutposts, double capitalScale, int outpostsFull,
                         double tradeRiskCut, double projectValue)
    {
        public static Params defaults()
        {
            return new Params(64, 16, 0.5, 20, 0.002, 0.025, 0.35, 0.25, 0.30, 0.10, 40, 4, 0.25, 4);
        }
    }

    /**
     * Emerald Economy Phase 4b part 4 (economy design 5.3, "contested ground"): how much the emerald share of a shared
     * border adds to its pressure. 0 (no effect) unless the economy sets it; game balance, not a historical claim.
     */
    public static volatile double emeraldWeight = 0;

    private BorderEffects()
    {
    }

    /** e: share of the border's chunks (counted per edge, both sides) that are emerald country, 0..1. */
    public static double emeraldShare(final Adjacency.Counts c)
    {
        return c.border() <= 0 ? 0 : Math.min(1.0, Math.max(0, c.emerald()) / (2.0 * c.border()));
    }

    /** a: share of a "full" border, 0..1. */
    public static double borderShare(final Params p, final int border)
    {
        return Math.min(1.0, Math.max(0, border) / (double) Math.max(1, p.borderFull()));
    }

    /** c: share of "fully" contested, 0..1. */
    public static double contestedShare(final Params p, final int contested)
    {
        return Math.min(1.0, Math.max(0, contested) / (double) Math.max(1, p.contestedFull()));
    }

    /** Border pressure 0..1. */
    public static double pressure(final Params p, final Adjacency.Counts c)
    {
        final double base = 0.5 * borderShare(p, c.border()) + 0.5 * contestedShare(p, c.contested());
        final double w = emeraldWeight;
        return w <= 0 ? base : Math.min(1.0, base + w * emeraldShare(c));
    }

    /** Opinion drift per day; {@code friendly} = Open Borders or an Alliance in force between the two. */
    public static double drift(final Params p, final Adjacency.Counts c, final boolean friendly)
    {
        final double d = p.driftRate() * pressure(p, c);
        return friendly ? d : -d;
    }

    /** Where the border opinion modifier is heading: +-cap x pressure. */
    public static double target(final Params p, final Adjacency.Counts c, final boolean friendly)
    {
        final double t = p.driftCap() * pressure(p, c);
        return friendly ? t : -t;
    }

    /** The border opinion modifier after one day. */
    public static double nextModifier(final Params p, final double now, final Adjacency.Counts c, final boolean friendly)
    {
        final double target = target(p, c, friendly);
        final double rate = p.driftRate();
        if (now != 0 && (target == 0 || Math.signum(now) != Math.signum(target)))
        {
            return Math.abs(now) <= rate ? 0 : now - Math.signum(now) * rate; // back to 0 first
        }
        if (Math.abs(now) > Math.abs(target))
        {
            return Math.signum(now) * Math.max(Math.abs(target), Math.abs(now) - rate); // shrink to the target
        }
        return Math.signum(target) * Math.min(Math.abs(target), Math.abs(now) + Math.abs(drift(p, c, friendly))); // drift
    }

    /** Chance of a Border Dispute event between the two on a day. */
    public static double disputeChance(final Params p, final int contested)
    {
        return Math.min(p.disputeMax(), Math.max(0, contested) * p.disputePerChunk());
    }

    /**
     * The geographic proximity term of Balance of Power's threat (spec 04 section 2.2), 0..1: how close B is to A.
     * {@code outposts} = B's outposts within reach of A's border (spec 05; 0 until it exists).
     */
    public static double proximity(final Params p, final Adjacency.Counts c, final double capitalDistance, final int outposts)
    {
        final double cap = Double.isInfinite(capitalDistance) || capitalDistance < 0 ? 0 : Math.exp(-capitalDistance / Math.max(1e-9, p.capitalScale()));
        final double out = Math.min(1.0, Math.max(0, outposts) / (double) Math.max(1, p.outpostsFull()));
        final double sum = p.wBorder() * borderShare(p, c.border()) + p.wContested() * contestedShare(p, c.contested()) + p.wCapital() * cap
            + p.wOutposts() * out;
        final double weights = p.wBorder() + p.wContested() + p.wCapital() + p.wOutposts();
        return weights <= 0 ? 0 : Math.min(1.0, sum / weights);
    }

    /** Caravan risk multiplier between two factions that share a border. */
    public static double caravanRisk(final Params p, final int border)
    {
        return 1 - p.tradeRiskCut() * borderShare(p, border);
    }

    /** Extra value (utility points) an AI sees in a border project with a neighbour. */
    public static double projectBonus(final Params p, final int border)
    {
        return p.projectValue() * borderShare(p, border);
    }
}
