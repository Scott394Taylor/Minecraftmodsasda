package com.aexm.colonynations.territory;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Influence sources and their strength (spec 03 section 2.2; docs/territory/design.md section 3). Pure.
 * <pre>
 *   S = B_tier x (capital ? capitalBonus : 1) x (1 + populationWeight x min(1, population / populationFull))
 *         x drive.strength x (0.75 + 0.5 x stability / 100)
 *   lambda = lambdaBase x drive.reach                      (reach scale, in cost units; 1 = one chunk of plains)
 *   I(c) = S_max x exp(-D(c) / lambda)                     (D: Dijkstra cost distance with start offsets, see FieldJob)
 *   Dmax(S) = lambda x ln(S / I_min)                       (beyond this a source cannot own a chunk)
 * </pre>
 */
public final class Influence
{
    private Influence()
    {
    }

    /** Tunable numbers (server config {@code territory}); every one is game balance. */
    public record Params(double lambdaBase, double minInfluence, double contestedMargin, double hysteresisMargin, int hysteresisEvaluations,
                         double snapShare, int maxRadius, double populationWeight, int populationFull, double capitalBonus,
                         double[] tierBase, double barrierCost, int smoothingMajority)
    {
        public static Params defaults()
        {
            return new Params(8.0, 0.25, 0.15, 0.10, 3, 0.5, 40, 0.5, 100, 1.5, new double[] {1.0, 1.5, 2.0, 3.0}, 3.0, 6);
        }
    }

    /** One settlement or outpost projecting influence; x and z are chunk coordinates. */
    public record Source(String id, int x, int z, double strength)
    {
    }

    /** Everything the propagation needs about one faction. */
    public static final class FactionInput
    {
        public final String id;
        public final double lambda;
        public final boolean naval;
        public final List<Source> sources = new ArrayList<>();
        /** Chunk keys ({@link Grid#key}) on this faction's built roads. */
        public final Set<Long> roads = new LinkedHashSet<>();
        /** MineColonies colony ids of this faction's real settlements: their claimed chunks are forced inside. */
        public final Set<Integer> colonies = new LinkedHashSet<>();

        public FactionInput(final String id, final double lambda, final boolean naval)
        {
            this.id = id;
            this.lambda = lambda;
            this.naval = naval;
        }

        public double strongest()
        {
            double m = 0;
            for (final Source s : sources)
            {
                m = Math.max(m, s.strength());
            }
            return m;
        }

        /** Changes whenever anything that shapes this faction's field changes (sources, strength band, roads, naval). */
        public String signature()
        {
            final StringBuilder b = new StringBuilder().append(lambda).append(naval);
            for (final Source s : sources)
            {
                // Strength rounded to 0.05: stability drifting a little does not trigger a recompute; crossing a band does.
                b.append('|').append(s.id()).append('@').append(s.x()).append(',').append(s.z()).append('=').append(Math.round(s.strength() * 20));
            }
            b.append('#').append(roads.hashCode()).append('#').append(colonies);
            return Integer.toHexString(b.toString().hashCode());
        }
    }

    public static double strength(final Params p, final int tier, final boolean capital, final int population, final double driveStrength,
                                  final double stability)
    {
        final double base = p.tierBase()[Math.max(0, Math.min(p.tierBase().length - 1, tier))];
        final double pop = 1 + p.populationWeight() * Math.min(1.0, Math.max(0, population) / (double) Math.max(1, p.populationFull()));
        final double stab = 0.75 + 0.5 * Math.max(0, Math.min(100, stability)) / 100.0;
        return base * (capital ? p.capitalBonus() : 1.0) * pop * driveStrength * stab;
    }

    public static double lambda(final Params p, final double driveReach)
    {
        return p.lambdaBase() * driveReach;
    }

    /** Largest cost distance at which strength {@code s} still reaches {@code minInfluence}; 0 if it never does. */
    public static double maxDistance(final double s, final double lambda, final double minInfluence)
    {
        return s <= minInfluence ? 0 : lambda * Math.log(s / minInfluence);
    }

    public static double at(final double s, final double distance, final double lambda)
    {
        return s * Math.exp(-distance / lambda);
    }
}
