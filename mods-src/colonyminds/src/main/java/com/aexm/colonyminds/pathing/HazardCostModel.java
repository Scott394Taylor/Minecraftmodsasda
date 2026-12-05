package com.aexm.colonyminds.pathing;

/**
 * The hazard path-cost formula from docs/02-workstream-a-pathing.md, as pure Java so it can be unit tested
 * and run on MineColonies' pathfinding thread without touching the world.
 *
 * <pre>
 * extra = min(E_max, M × Σ wᵢ·hᵢ)
 * M     = (1 + 0.8·(1 − hp/maxHp)) × (1 − 0.25·armorFraction) × traitFactor
 * </pre>
 * Guards ignore the threat term (job factor 0).
 */
public final class HazardCostModel
{
    /** Default weights; the config can override each one. */
    public record Weights(
        double adjacentDanger,
        double lavaNear,
        double deepWater,
        double flowingWater,
        double fall,
        double suffocation,
        double crops,
        double dark,
        double storm,
        double threat,
        double memory,
        double maxExtra)
    {
        public static final Weights DEFAULT = new Weights(2.0, 6.0, 3.0, 2.0, 1.5, 2.0, 4.0, 1.0, 1.0, 8.0, 10.0, 20.0);
    }

    /**
     * Facts about one node, gathered by the path job from its own block cache.
     *
     * @param adjacentDangerCount dangerous blocks or lava among the 4 horizontal neighbours (0..4)
     * @param lavaWithin2         lava within 2 blocks horizontally
     * @param headUnderWater      feet and head blocks are both water
     * @param flowingWater        feet block is non-source water
     * @param dropBlocks          parent.y − y (positive when dropping)
     * @param fallingBlockAbove   a falling block (sand, gravel) hangs over air above the head
     * @param onCrops             ground is farmland or the feet block is a crop
     * @param darkAtNight         night and block light below 7 (only filled when the dark check is enabled)
     * @param openSkyInStorm      thunderstorm and the node is under open sky
     * @param threatSum           Σ max(0, 1 − d/r) × entryWeight/threatWeight over threats (see HazardContext)
     * @param memoryHeat          hazard-memory heat of the node's cell, 0..1
     */
    public record NodeFacts(
        int adjacentDangerCount,
        boolean lavaWithin2,
        boolean headUnderWater,
        boolean flowingWater,
        int dropBlocks,
        boolean fallingBlockAbove,
        boolean onCrops,
        boolean darkAtNight,
        boolean openSkyInStorm,
        double threatSum,
        double memoryHeat)
    {
    }

    private HazardCostModel()
    {
    }

    /**
     * Risk multiplier M.
     *
     * @param healthFraction hp / maxHp, 0..1
     * @param armorValue     vanilla armour points (0..20+)
     * @param traitFactor    1.4 cautious, 0.7 bold, 1.0 otherwise (scaled by trait intensity by the caller)
     */
    public static double riskMultiplier(final double healthFraction, final double armorValue, final double traitFactor)
    {
        final double hp = clamp01(healthFraction);
        final double armor = Math.min(1.0, Math.max(0.0, armorValue) / 20.0);
        return (1.0 + 0.8 * (1.0 - hp)) * (1.0 - 0.25 * armor) * traitFactor;
    }

    /** Σ wᵢ·hᵢ before the multiplier and cap. */
    public static double rawSum(final NodeFacts f, final Weights w, final boolean isGuard)
    {
        double sum = 0;
        sum += w.adjacentDanger() * Math.max(0, Math.min(4, f.adjacentDangerCount()));
        sum += f.lavaWithin2() ? w.lavaNear() : 0;
        sum += f.headUnderWater() ? w.deepWater() : 0;
        sum += f.flowingWater() ? w.flowingWater() : 0;
        final int unsafeDrop = Math.max(0, f.dropBlocks() - 3);
        sum += w.fall() * unsafeDrop * unsafeDrop;
        sum += f.fallingBlockAbove() ? w.suffocation() : 0;
        sum += f.onCrops() ? w.crops() : 0;
        sum += f.darkAtNight() ? w.dark() : 0;
        sum += f.openSkyInStorm() ? w.storm() : 0;
        sum += isGuard ? 0 : w.threat() * Math.max(0, f.threatSum());
        sum += w.memory() * clamp01(f.memoryHeat());
        return sum;
    }

    /** extra = min(E_max, M × Σ). Always ≥ 0, so A*'s distance heuristic stays admissible. */
    public static double extraCost(final NodeFacts facts, final Weights weights, final double riskMultiplier, final boolean isGuard)
    {
        final double raw = rawSum(facts, weights, isGuard) * Math.max(0, riskMultiplier);
        return Math.min(weights.maxExtra(), raw);
    }

    /** One threat's contribution: max(0, 1 − d/r). */
    public static double threatFalloff(final double distance, final double radius)
    {
        if (radius <= 0)
        {
            return 0;
        }
        return Math.max(0, 1.0 - distance / radius);
    }

    private static double clamp01(final double v)
    {
        return Math.max(0, Math.min(1, v));
    }
}
