package com.aexm.colonynations.economy.barter;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.data.ValuationDef;
import com.aexm.colonynations.settlement.Resource;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The shared valuation table (docs/economy/design.md 8.1): what one item is worth in emeralds, and what one resource
 * unit (16 items) is worth. Built from the {@code valuations/} files merged in id order; an item with no entry falls
 * back to its trade good's {@code basePrice}. Pure and immutable.
 * <p>
 * The unit value of a resource is 16 x its reference item's value (D-E15: the reference items are the ones joint
 * projects already used, wheat, oak log, cobblestone, coal, white wool and pumpkin pie, so project costs do not
 * change). Joint projects ({@code project/Projects}) read it through {@link #current()}, which the data loader sets
 * after each reload; until then (and in pure tests) it is {@link #BUILT_IN}.
 */
public final class Valuation
{
    public static final double EMERALD = 1.0;
    public static final String EMERALD_ID = "minecraft:emerald";
    /** Items per resource unit (the trade goods' {@code perUnit}). */
    public static final int UNIT = 16;

    /** Reference item values per resource before any data loads; equal to the shipped table. */
    private static final Map<Resource, Double> BUILT_IN_REFERENCE = new EnumMap<>(Resource.class);

    static
    {
        BUILT_IN_REFERENCE.put(Resource.FOOD, 0.05);
        BUILT_IN_REFERENCE.put(Resource.WOOD, 0.10);
        BUILT_IN_REFERENCE.put(Resource.STONE, 0.02);
        BUILT_IN_REFERENCE.put(Resource.ORE, 0.07);
        BUILT_IN_REFERENCE.put(Resource.GOODS, 0.10);
        BUILT_IN_REFERENCE.put(Resource.LUXURY, 0.25);
    }

    public static final Valuation BUILT_IN = new Valuation(Map.of(EMERALD_ID, EMERALD), Map.of(), BUILT_IN_REFERENCE);

    private static volatile Valuation current = BUILT_IN;

    private final Map<String, Double> items;
    private final Map<String, Double> tags;
    private final Map<Resource, Double> reference;

    private Valuation(final Map<String, Double> items, final Map<String, Double> tags, final Map<Resource, Double> reference)
    {
        this.items = Collections.unmodifiableMap(items);
        this.tags = Collections.unmodifiableMap(tags);
        this.reference = Collections.unmodifiableMap(reference);
    }

    /** The table from loaded content. */
    public static Valuation of(final Content content)
    {
        return of(content.valuations.values(), content.tradeGoods.values());
    }

    public static Valuation of(final Collection<ValuationDef> files, final Collection<TradeGoodDef> goods)
    {
        final Map<String, Double> items = new LinkedHashMap<>();
        items.put(EMERALD_ID, EMERALD);
        for (final TradeGoodDef g : goods)
        {
            if (g.item != null && g.basePrice > 0)
            {
                items.put(g.item, g.basePrice);
            }
        }
        final Map<String, Double> tags = new LinkedHashMap<>();
        final Map<String, String> refItems = new LinkedHashMap<>();
        for (final ValuationDef f : files)
        {
            items.putAll(f.items);
            tags.putAll(f.tags);
            refItems.putAll(f.resources);
        }
        items.put(EMERALD_ID, EMERALD);
        final Map<Resource, Double> reference = new EnumMap<>(BUILT_IN_REFERENCE);
        for (final Map.Entry<String, String> e : refItems.entrySet())
        {
            final Resource r = Resource.byId(e.getKey());
            final Double v = items.get(e.getValue());
            if (r != null && v != null && v > 0)
            {
                reference.put(r, v);
            }
        }
        return new Valuation(items, tags, reference);
    }

    public static Valuation current()
    {
        return current;
    }

    /** Set by the data loader after a reload (null resets to {@link #BUILT_IN}). */
    public static void setCurrent(final Valuation v)
    {
        current = v == null ? BUILT_IN : v;
    }

    /** Emeralds one item is worth, or 0 when the table does not know it (tags are matched in game code). */
    public double item(final String itemId)
    {
        final Double v = itemId == null ? null : items.get(itemId);
        return v == null ? 0 : v;
    }

    /** Emeralds one item of a tag is worth, or 0. */
    public double tag(final String tag)
    {
        final Double v = tag == null ? null : tags.get(tag.startsWith("#") ? tag : "#" + tag);
        return v == null ? 0 : v;
    }

    public boolean knows(final String itemId)
    {
        return itemId != null && items.containsKey(itemId);
    }

    /** Value of one item of the resource's reference good. */
    public double referencePrice(final Resource r)
    {
        return reference.getOrDefault(r, 0.1);
    }

    /** v_k: emeralds one resource unit (16 items of the reference good) is worth (design 8.1). */
    public double unitValue(final Resource r)
    {
        return UNIT * referencePrice(r);
    }

    /** V(B) = sum of q_i x v_i over a bundle of item id -> count (design 8.2). Unknown items count 0. */
    public double value(final Map<String, Integer> bundle)
    {
        double v = 0;
        for (final Map.Entry<String, Integer> e : bundle.entrySet())
        {
            if (e.getValue() != null && e.getValue() > 0)
            {
                v += e.getValue() * item(e.getKey());
            }
        }
        return v;
    }

    /** r_ij = v_i / v_j: items of j one item of i is worth; NaN when either is unknown. */
    public double rate(final String i, final String j)
    {
        final double vi = item(i);
        final double vj = item(j);
        return vi > 0 && vj > 0 ? vi / vj : Double.NaN;
    }

    public Map<String, Double> items()
    {
        return items;
    }
}
