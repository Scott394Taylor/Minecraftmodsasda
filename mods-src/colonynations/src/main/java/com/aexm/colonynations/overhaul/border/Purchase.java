package com.aexm.colonynations.overhaul.border;

/**
 * Buying a chunk (spec 10 section 2.3; docs/overhaul/design.md sections 2.3 and 2.5): which chunks may be bought, their
 * price, and when an AI faction buys. The numbers are game balance, from {@code region_gen/culture.json}. Pure.
 */
public final class Purchase
{
    /**
     * {@code price(c) = ceil(basePrice x (1 + d / distanceScale)^2 x (1 + N / ownedScale))}, d = Chebyshev distance from
     * the Town Hall chunk, N = chunks the settlement holds; chunks farther than {@code radius} are not for sale. An AI
     * faction buys at most {@code aiPerDay} chunks a day per settlement, each only when its growth score is above
     * {@code aiScore} and its price under {@code aiFundsShare} of the faction's funds.
     */
    public record Params(double basePrice, double distanceScale, double ownedScale, int radius, double aiScore, double aiFundsShare,
                         int aiPerDay)
    {
        public static Params defaults()
        {
            return new Params(2, 4, 400, 6, 0.5, 0.1, 1);
        }
    }

    /** Whether a chunk can be bought by a settlement, and why not. */
    public enum Verdict
    {
        OK,
        /** The settlement has no border here yet (no first claim). */
        NO_BORDER,
        /** The settlement's border cannot grow: an outpost, or a settlement that does not hold its region (D-V26). */
        NOT_HOLDER,
        /** The chunk's region is not generated yet. */
        NOT_GENERATED,
        /** The chunk is held by a settlement (this one or another). */
        HELD,
        /** The chunk is outside the settlement's region. */
        OTHER_REGION,
        /** No chunk of the settlement's border (inside its region) is next to it. */
        NOT_TOUCHING,
        /** It is farther than the radius from the Town Hall chunk. */
        TOO_FAR;

        public String id()
        {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** A chunk an AI faction would buy: the chunk, its growth score and its price. */
    public record Offer(long chunk, double score, int price)
    {
    }

    private Purchase()
    {
    }

    /** Chebyshev distance in chunks. */
    public static int distance(final int x, final int z, final int hallX, final int hallZ)
    {
        return Math.max(Math.abs(x - hallX), Math.abs(z - hallZ));
    }

    /** The price in emeralds of a chunk {@code d} chunks (Chebyshev) from the Town Hall when the settlement holds {@code owned}. */
    public static int price(final Params p, final int d, final int owned)
    {
        final double f = 1 + Math.max(0, d) / Math.max(1e-9, p.distanceScale());
        final double raw = p.basePrice() * f * f * (1 + Math.max(0, owned) / Math.max(1e-9, p.ownedScale()));
        return (int) Math.ceil(raw - 1e-9);
    }

    /** Whether an AI faction with {@code funds} buys a chunk of this score and price. */
    public static boolean aiWants(final Params p, final double score, final int price, final double funds)
    {
        return score > p.aiScore() && price < p.aiFundsShare() * funds && price <= funds;
    }
}
