package com.aexm.colonynations.territory;

import com.aexm.colonynations.data.TerrainCostDef;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Terrain cost per chunk (spec 03 section 2.1; docs/territory/design.md section 2). Pure: built from the
 * {@code terrain_costs} data. A chunk is classified once, when it is sampled, into the index of the first matching
 * biome or depth rule; its cost is then worked out from that rule, its slope, the faction's naval capacity and roads:
 * <pre>
 *   ocean:  navalCost if the faction has naval capacity (and the rule has one), else cost
 *   river:  cost (crossing a river or lake)
 *   land:   max(scaled(rule, s), scaled(band, s) for every slope band with s &gt;= slopeMin), then min(that, road) on a road
 *   scaled(r, s) = r.cost + (r.maxCost - r.cost) x clamp((s - r.slopeMin) / (r.slopeFull - r.slopeMin), 0, 1)
 * </pre>
 * where s is the slope (largest height difference to a sampled side neighbour / 16 blocks).
 */
public final class TerrainRules
{
    public static final int WATER_NONE = 0;
    public static final int WATER_RIVER = 1;
    public static final int WATER_OCEAN = 2;

    private final List<TerrainCostDef> classifiers = new ArrayList<>();
    private final List<TerrainCostDef> slopeBands = new ArrayList<>();
    private final double roadCost;
    private final int fallback;
    private final String signature;

    public TerrainRules(final Collection<TerrainCostDef> defs)
    {
        final List<TerrainCostDef> sorted = new ArrayList<>(defs);
        sorted.sort(Comparator.comparingInt((TerrainCostDef d) -> d.priority).thenComparing(d -> d.id == null ? "" : d.id));
        double road = -1;
        int fb = -1;
        final StringBuilder sig = new StringBuilder();
        for (final TerrainCostDef d : sorted)
        {
            sig.append(d.id).append('|').append(d.type).append('|').append(d.tags).append('|').append(d.priority).append('|')
                .append(d.cost).append('|').append(d.maxCost).append('|').append(d.slopeMin).append('|').append(d.slopeFull).append('|')
                .append(d.water).append('|').append(d.navalCost).append('|').append(d.minDepth).append(';');
            switch (d.type == null ? "biome" : d.type)
            {
                case "slope" -> slopeBands.add(d);
                case "road" -> road = d.cost;
                case "depth" -> classifiers.add(d);
                default ->
                {
                    classifiers.add(d);
                    if ((d.tags == null || d.tags.isEmpty()) && fb < 0)
                    {
                        fb = classifiers.size() - 1;
                    }
                }
            }
        }
        if (fb < 0)
        {
            final TerrainCostDef plain = new TerrainCostDef();
            plain.id = "fallback";
            classifiers.add(plain);
            fb = classifiers.size() - 1;
        }
        this.roadCost = road;
        this.fallback = fb;
        this.signature = Integer.toHexString(sig.toString().hashCode());
    }

    /**
     * The least cost any chunk can have (any rule's base or naval cost, or a road): a lower bound used by
     * {@link CapitalPath}'s A* estimate, so the estimate never exceeds the true cost.
     */
    public double minCost()
    {
        return minCost(true);
    }

    /**
     * As {@link #minCost()}, leaving roads out when the faction has none (a tighter bound, so a capital search looks at
     * fewer chunks).
     */
    public double minCost(final boolean roads)
    {
        double min = roads && roadCost > 0 ? roadCost : Double.MAX_VALUE;
        for (final TerrainCostDef d : classifiers)
        {
            min = Math.min(min, d.cost);
            if (d.maxCost > 0)
            {
                min = Math.min(min, d.maxCost); // scaled() moves from cost towards maxCost
            }
            if (d.navalCost > 0)
            {
                min = Math.min(min, d.navalCost);
            }
        }
        return min == Double.MAX_VALUE || min <= 0 ? 0.01 : min;
    }

    /** Changes whenever the data changes; a cache classified under another signature is thrown away. */
    public String signature()
    {
        return signature;
    }

    public int ruleCount()
    {
        return classifiers.size();
    }

    public TerrainCostDef rule(final int index)
    {
        return classifiers.get(index);
    }

    /**
     * Classifies a sample: the first rule (by priority) whose biome tags match, or whose depth rule holds for the water
     * depth {@code surface - floor}; the fallback rule if none does.
     */
    public int classify(final Set<String> biomeTags, final int surface, final int floor)
    {
        final int depth = surface - floor;
        for (int i = 0; i < classifiers.size(); i++)
        {
            final TerrainCostDef d = classifiers.get(i);
            if ("depth".equals(d.type))
            {
                if (depth >= d.minDepth)
                {
                    return i;
                }
            }
            else if (d.tags != null && !d.tags.isEmpty())
            {
                for (final String t : d.tags)
                {
                    if (biomeTags.contains(t))
                    {
                        return i;
                    }
                }
            }
        }
        return fallback;
    }

    public int water(final int rule)
    {
        if (rule < 0 || rule >= classifiers.size())
        {
            return WATER_NONE;
        }
        final String w = classifiers.get(rule).water;
        return "ocean".equals(w) ? WATER_OCEAN : "river".equals(w) ? WATER_RIVER : WATER_NONE;
    }

    static double scaled(final TerrainCostDef d, final double slope)
    {
        if (d.maxCost <= d.cost)
        {
            return d.cost;
        }
        final double span = Math.max(1e-6, d.slopeFull - d.slopeMin);
        final double t = Math.max(0, Math.min(1, (slope - d.slopeMin) / span));
        return d.cost + (d.maxCost - d.cost) * t;
    }

    /** The cost of entering a chunk of rule {@code rule} with slope {@code slope} (formula in the class comment). */
    public double cost(final int rule, final double slope, final boolean naval, final boolean road)
    {
        final TerrainCostDef d = classifiers.get(rule < 0 || rule >= classifiers.size() ? fallback : rule);
        final int water = water(rule);
        if (water == WATER_OCEAN)
        {
            return naval && d.navalCost > 0 ? d.navalCost : d.cost;
        }
        if (water == WATER_RIVER)
        {
            return d.cost;
        }
        double c = scaled(d, slope);
        for (final TerrainCostDef band : slopeBands)
        {
            if (slope >= band.slopeMin)
            {
                c = Math.max(c, scaled(band, slope));
            }
        }
        if (road && roadCost > 0)
        {
            c = Math.min(c, roadCost);
        }
        return c;
    }
}
