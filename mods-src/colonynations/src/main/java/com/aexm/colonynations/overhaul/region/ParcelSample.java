package com.aexm.colonynations.overhaul.region;

/**
 * One parcel's terrain estimate packed into a long (design 1.1 "Units"): the 03 terrain rule, the biome profile of
 * {@code region_gen/}, the climate (index into the server's climate list), whether the biome is emerald country
 * (Economy's set), the planned surface height and the water depth (surface minus ocean floor). Pure.
 * <p>
 * Bits: surface 0..15 (signed short), depth 16..23, rule 24..31, profile 32..39, climate 40..47, emerald 48.
 * {@link #MISSING} (bit 63) is never a packed sample.
 */
public final class ParcelSample
{
    public static final long MISSING = Long.MIN_VALUE;

    private ParcelSample()
    {
    }

    public static long pack(final int rule, final int profile, final int climate, final boolean emerald, final int surface, final int depth)
    {
        final long s = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, surface)) & 0xFFFFL;
        final long d = Math.max(0, Math.min(255, depth));
        return s | d << 16 | (long) (rule & 0xFF) << 24 | (long) (profile & 0xFF) << 32 | (long) (climate & 0xFF) << 40 | (emerald ? 1L << 48 : 0L);
    }

    public static int surface(final long s)
    {
        return (short) (s & 0xFFFF);
    }

    public static int depth(final long s)
    {
        return (int) (s >>> 16) & 0xFF;
    }

    public static int rule(final long s)
    {
        return (int) (s >>> 24) & 0xFF;
    }

    public static int profile(final long s)
    {
        return (int) (s >>> 32) & 0xFF;
    }

    public static int climate(final long s)
    {
        return (int) (s >>> 40) & 0xFF;
    }

    public static boolean emerald(final long s)
    {
        return (s >>> 48 & 1L) != 0;
    }
}
