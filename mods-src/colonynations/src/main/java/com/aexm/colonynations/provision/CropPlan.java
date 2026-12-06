package com.aexm.colonynations.provision;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What an AI town's farm field grows when nobody chose a seed for it (a field needs a seed before its farmer can claim
 * it; in a player colony the player picks it in the field window). Pure Java, unit tested.
 * <pre>
 *   demand = items the town's buildings ask for right now (open requests), turned into the seed that grows them
 *   if any:  the seed with the most demand per field already growing it   (demand / (fields + 1))
 *   else:    the staple with the fewest fields: wheat, potato, carrot, beetroot (in that order on ties)
 * </pre>
 * Only empty fields get a seed; a seed set earlier (by the town or a player) is never changed.
 */
public final class CropPlan
{
    public static final List<String> STAPLES = List.of("minecraft:wheat_seeds", "minecraft:potato", "minecraft:carrot", "minecraft:beetroot_seeds");

    /** Harvested item to the seed that grows it. */
    public static final Map<String, String> SEED_OF;

    static
    {
        final Map<String, String> m = new LinkedHashMap<>();
        m.put("minecraft:wheat", "minecraft:wheat_seeds");
        m.put("minecraft:wheat_seeds", "minecraft:wheat_seeds");
        m.put("minecraft:bread", "minecraft:wheat_seeds");
        m.put("minecraft:hay_block", "minecraft:wheat_seeds");
        m.put("minecraft:potato", "minecraft:potato");
        m.put("minecraft:baked_potato", "minecraft:potato");
        m.put("minecraft:carrot", "minecraft:carrot");
        m.put("minecraft:golden_carrot", "minecraft:carrot");
        m.put("minecraft:beetroot", "minecraft:beetroot_seeds");
        m.put("minecraft:beetroot_seeds", "minecraft:beetroot_seeds");
        m.put("minecraft:beetroot_soup", "minecraft:beetroot_seeds");
        m.put("minecraft:pumpkin", "minecraft:pumpkin_seeds");
        m.put("minecraft:pumpkin_pie", "minecraft:pumpkin_seeds");
        m.put("minecraft:melon_slice", "minecraft:melon_seeds");
        m.put("minecraft:melon", "minecraft:melon_seeds");
        SEED_OF = Map.copyOf(m);
    }

    private CropPlan()
    {
    }

    /**
     * @param demand  requested item id to amount (open requests of the town's buildings)
     * @param planted seed id to the number of the town's fields already growing it
     * @return the seed item id for an empty field
     */
    public static String choose(final Map<String, Integer> demand, final Map<String, Integer> planted)
    {
        final Map<String, Integer> wanted = new LinkedHashMap<>();
        for (final Map.Entry<String, Integer> e : demand.entrySet())
        {
            final String seed = SEED_OF.get(e.getKey());
            if (seed != null && e.getValue() != null && e.getValue() > 0)
            {
                wanted.merge(seed, e.getValue(), Integer::sum);
            }
        }
        String best = null;
        double bestScore = 0;
        for (final Map.Entry<String, Integer> e : wanted.entrySet())
        {
            final double score = e.getValue() / (double) (planted.getOrDefault(e.getKey(), 0) + 1);
            if (best == null || score > bestScore)
            {
                best = e.getKey();
                bestScore = score;
            }
        }
        if (best != null)
        {
            return best;
        }
        String staple = STAPLES.get(0);
        int fewest = Integer.MAX_VALUE;
        for (final String s : STAPLES)
        {
            final int n = planted.getOrDefault(s, 0);
            if (n < fewest)
            {
                fewest = n;
                staple = s;
            }
        }
        return staple;
    }
}
