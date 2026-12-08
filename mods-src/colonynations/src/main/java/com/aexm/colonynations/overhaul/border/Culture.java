package com.aexm.colonynations.overhaul.border;

import java.util.Map;

/**
 * Culture per day, the thresholds that turn it into chunks and the score that picks the next chunk (spec 10 section
 * 2.2; docs/overhaul/design.md section 2.2). All numbers are game balance, from {@code region_gen/culture.json}. Pure.
 */
public final class Culture
{
    /**
     * The values of design 2.2. Culture sources: {@code townHall}, {@code templeLevel} per level of a religious building,
     * {@code festival} on a festival day, {@code core} per core building, {@code monument} more for a Monument,
     * {@code luxury} per luxury workshop (08's capital hut {@code luxury_workshop}), {@code happinessWeight} x max(0, (H -
     * {@code happinessFloor}) / {@code happinessSpan}), {@code capital} for the faction capital, times {@code governor}
     * with a Culture governor (design 6.2; 1 + half of it from a governor of one settlement), religious buildings' part x
     * 1.5 with a Faith governor. Thresholds T(n) = {@code thresholdBase} x (1 + n / {@code thresholdScale}).
     * Score = {@code wResource} R - {@code wCost} K - d / {@code distanceScale} + {@code wConcave} G, G = clamp((owned
     * 8-neighbours - {@code concaveFrom}) / {@code concaveSpan}, 0, 1). {@code ruleResources}: R by terrain rule id
     * (terrain_costs), {@code fallbackResource} for a chunk not sampled or a rule not listed.
     */
    public record Params(double townHall, double templeLevel, double festival, double core, double monument, double luxury,
                         double happinessWeight, double happinessFloor, double happinessSpan, double capital, double governor,
                         double thresholdBase, double thresholdScale, double wResource, double wCost, double distanceScale,
                         double wConcave, int concaveFrom, int concaveSpan, Map<String, Double> ruleResources, double fallbackResource)
    {
        public static Params defaults()
        {
            return new Params(1, 1, 3, 2, 2, 1, 2, 5, 5, 3, 1.25, 2.0, 200, 1.0, 0.6, 16, 0.8, 3, 5, Map.of(), 0.5);
        }

        public double resource(final String rule)
        {
            final Double r = rule == null ? null : ruleResources.get(rule);
            return r == null ? fallbackResource : r;
        }
    }

    /**
     * What a settlement has on a day: the sum of the levels of its religious buildings, whether today is a festival of
     * its faction's state religion, its core buildings (08) and whether one is a Monument, luxury workshops, happiness H
     * 0..10, faction capital; the share 0..1 of a Culture governor's effect (design 6.2: 1 from its province's governor,
     * 0.5 from one governing the settlement alone) and of a Faith governor's (religious buildings' culture x 1.5).
     */
    public record Inputs(int templeLevels, boolean festival, int core, boolean monument, int luxury, double happiness, boolean capital,
                         double governor, double faith)
    {
        /** With or without a Culture governor's full effect and no Faith governor. */
        public Inputs(final int templeLevels, final boolean festival, final int core, final boolean monument, final int luxury,
                      final double happiness, final boolean capital, final boolean governor)
        {
            this(templeLevels, festival, core, monument, luxury, happiness, capital, governor ? 1 : 0, 0);
        }
    }

    private Culture()
    {
    }

    /** C(s) of design 2.2. */
    public static double perDay(final Params p, final Inputs in)
    {
        double c = p.townHall()
            + p.templeLevel() * Math.max(0, in.templeLevels())
                * (1 + com.aexm.colonynations.overhaul.order.Governors.FAITH_TEMPLE * Math.max(0, Math.min(1, in.faith())))
            + (in.festival() ? p.festival() : 0)
            + p.core() * Math.max(0, in.core())
            + (in.monument() ? p.monument() : 0)
            + p.luxury() * Math.max(0, in.luxury())
            + p.happinessWeight() * Math.max(0, (in.happiness() - p.happinessFloor()) / Math.max(1e-9, p.happinessSpan()))
            + (in.capital() ? p.capital() : 0);
        if (in.governor() > 0)
        {
            c *= 1 + (p.governor() - 1) * Math.min(1, in.governor());
        }
        return c;
    }

    /** T(n): culture the (n + 1)th chunk costs once n were acquired by culture. */
    public static double threshold(final Params p, final int n)
    {
        return p.thresholdBase() * (1 + n / Math.max(1e-9, p.thresholdScale()));
    }

    /** Culture needed for the first n chunks: base x (n + n(n - 1) / (2 x scale)). */
    public static double needed(final Params p, final int n)
    {
        return p.thresholdBase() * (n + n * (double) (n - 1) / (2 * Math.max(1e-9, p.thresholdScale())));
    }

    /** G: how much a chunk fills a gap, from the owned chunks among its 8 neighbours. */
    public static double concave(final Params p, final int owned8)
    {
        return Math.max(0, Math.min(1, (owned8 - p.concaveFrom()) / (double) Math.max(1, p.concaveSpan())));
    }

    /** Score of a frontier chunk: resource r, cost share k, distance d (chunks) from the Town Hall chunk, concave fill g. */
    public static double score(final Params p, final double r, final double k, final double d, final double g)
    {
        return p.wResource() * r - p.wCost() * k - d / Math.max(1e-9, p.distanceScale()) + p.wConcave() * g;
    }
}
