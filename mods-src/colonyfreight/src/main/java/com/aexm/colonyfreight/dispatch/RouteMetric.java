package com.aexm.colonyfreight.dispatch;

/**
 * Travel cost between two points in blocks-equivalent, used by {@link AssignmentScorer} for the route term.
 * Default: straight line. Phase 5: a companion mod (Colony Minds) may supply hazard- and road-aware costs through
 * {@code integration.Companions}; {@link #bounded} keeps such costs sane.
 */
@FunctionalInterface
public interface RouteMetric
{
    double cost(Pos a, Pos b);

    RouteMetric STRAIGHT = Pos::dist;

    /**
     * Wraps a provided metric so its answer is never below the straight line (no route is shorter) and never above
     * {@code maxFactor} times it, and falls back to the straight line on NaN, infinity or an exception.
     */
    static RouteMetric bounded(final RouteMetric provided, final double maxFactor)
    {
        final double factor = Math.max(1.0, maxFactor);
        return (a, b) -> {
            final double straight = a.dist(b);
            double c;
            try
            {
                c = provided.cost(a, b);
            }
            catch (final RuntimeException e)
            {
                return straight;
            }
            if (Double.isNaN(c) || Double.isInfinite(c))
            {
                return straight;
            }
            return Math.max(straight, Math.min(c, straight * factor));
        };
    }
}
