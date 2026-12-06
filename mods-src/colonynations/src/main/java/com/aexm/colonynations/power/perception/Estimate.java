package com.aexm.colonynations.power.perception;

/**
 * What an observer believes about a target's Balance of Power (spec 04 section 2.1; docs/power/design.md section 10).
 * Each value is the middle of the estimate with the range [low, high] the observer's intelligence allows; without a
 * leader's bias the true value always lies in that range. {@code exact} = the observer's own faction (band 0).
 * {@code mobilized} is the military pillar's mobilized half as estimated (NaN when the target has none), the input of
 * the threat score's offense term.
 */
public record Estimate(String observer, String target, Intel intel, boolean exact, double band, double bias, long day,
                       Range bop, Range military, Range diplomacy, Range economics, double mobilized)
{
    /** One estimated value: middle, lowest and highest the observer thinks possible (0..100). */
    public record Range(double mid, double low, double high)
    {
        public double width()
        {
            return high - low;
        }

        public boolean contains(final double v)
        {
            return v >= low - 1e-9 && v <= high + 1e-9;
        }
    }
}
