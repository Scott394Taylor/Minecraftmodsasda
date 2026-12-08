package com.aexm.colonynations.overhaul.region;

import com.aexm.colonynations.util.Rng;

import java.util.List;

/**
 * Neutral names for regions and provinces (design 1.1 "Names"): a first part and a second part from the
 * {@code region_gen/} name lists, chosen by hash of the world seed and the id, so a name never depends on exploration
 * order. Names may repeat in a big world. When a faction settles a region it takes the settlement's culture name
 * (section 1.2, done by the server). Pure.
 */
public final class RegionNames
{
    private final List<String> regionFirst;
    private final List<String> regionSecond;
    private final List<String> provinceFirst;
    private final List<String> provinceSecond;

    public RegionNames(final List<String> regionFirst, final List<String> regionSecond, final List<String> provinceFirst,
                       final List<String> provinceSecond)
    {
        this.regionFirst = orDefault(regionFirst, "Ash", "Elm", "Fern", "Grey", "Moss");
        this.regionSecond = orDefault(regionSecond, "vale", "ford", "mere", "moor", "wick");
        this.provinceFirst = orDefault(provinceFirst, "North", "South", "East", "West", "High");
        this.provinceSecond = orDefault(provinceSecond, " March", " Reach", " Downs", " Weald", " Fells");
    }

    private static List<String> orDefault(final List<String> list, final String... fallback)
    {
        return list == null || list.isEmpty() ? List.of(fallback) : List.copyOf(list);
    }

    public String region(final long seed, final String id)
    {
        return pick(seed, id, "region", regionFirst, regionSecond);
    }

    public String province(final long seed, final String id)
    {
        return pick(seed, id, "province", provinceFirst, provinceSecond);
    }

    private static String pick(final long seed, final String id, final String salt, final List<String> first, final List<String> second)
    {
        final long h = Rng.hash(seed, id.hashCode(), id.length(), salt);
        final int a = (int) Long.remainderUnsigned(h, first.size());
        final int b = (int) Long.remainderUnsigned(Rng.mix(h), second.size());
        return first.get(a) + second.get(b);
    }

    public String signature()
    {
        return Integer.toHexString((regionFirst + "|" + regionSecond + "|" + provinceFirst + "|" + provinceSecond).hashCode());
    }
}
