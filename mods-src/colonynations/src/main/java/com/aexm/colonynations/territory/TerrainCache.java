package com.aexm.colonynations.territory;

/**
 * Terrain of each sampled chunk (spec 03 "terrain cost cache per chunk; marks whether the value is estimated or
 * real"): the index of its {@link TerrainRules} rule, its surface height at the centre, and whether the sample came
 * from the world generator's estimate or from the real, generated chunk. Pure.
 */
public final class TerrainCache
{
    public static final byte SAMPLED = 1;
    public static final byte REAL = 2;

    final Grid.Bytes rule = new Grid.Bytes();
    final Grid.Bytes flags = new Grid.Bytes();
    final Grid.Shorts height = new Grid.Shorts();
    private int sampled;
    private int real;
    /** The {@link TerrainRules#signature()} the rules indices were classified under. */
    public String signature = "";

    public boolean sampled(final int x, final int z)
    {
        return (flags.get(x, z) & SAMPLED) != 0;
    }

    public boolean real(final int x, final int z)
    {
        return (flags.get(x, z) & REAL) != 0;
    }

    /** Rule index, or -1 if the chunk was never sampled. */
    public int rule(final int x, final int z)
    {
        return sampled(x, z) ? (rule.get(x, z) & 0xFF) : -1;
    }

    public int height(final int x, final int z)
    {
        return height.get(x, z);
    }

    /**
     * Stores a sample. A real sample always replaces an estimate; an estimate never replaces a real sample.
     * Returns true if anything changed.
     */
    public boolean put(final int x, final int z, final int ruleIndex, final int surface, final boolean isReal)
    {
        final byte f = flags.get(x, z);
        final boolean had = (f & SAMPLED) != 0;
        final boolean hadReal = (f & REAL) != 0;
        if (hadReal && !isReal)
        {
            return false;
        }
        final boolean changed = !had || (rule.get(x, z) & 0xFF) != ruleIndex || height.get(x, z) != (short) surface || hadReal != isReal;
        rule.set(x, z, (byte) ruleIndex);
        height.set(x, z, (short) surface);
        flags.set(x, z, (byte) (SAMPLED | (isReal ? REAL : 0)));
        if (!had)
        {
            sampled++;
        }
        if (isReal && !hadReal)
        {
            real++;
        }
        return changed;
    }

    /**
     * Slope at a chunk: the largest height difference to a sampled side neighbour, divided by 16 blocks (rise per
     * block from chunk centre to chunk centre). 0 when no neighbour is sampled.
     */
    public double slope(final int x, final int z)
    {
        if (!sampled(x, z))
        {
            return 0;
        }
        final int h = height(x, z);
        int worst = 0;
        if (sampled(x + 1, z)) worst = Math.max(worst, Math.abs(height(x + 1, z) - h));
        if (sampled(x - 1, z)) worst = Math.max(worst, Math.abs(height(x - 1, z) - h));
        if (sampled(x, z + 1)) worst = Math.max(worst, Math.abs(height(x, z + 1) - h));
        if (sampled(x, z - 1)) worst = Math.max(worst, Math.abs(height(x, z - 1) - h));
        return worst / 16.0;
    }

    public int sampledCount()
    {
        return sampled;
    }

    public int realCount()
    {
        return real;
    }

    public void clear()
    {
        rule.clear();
        flags.clear();
        height.clear();
        sampled = 0;
        real = 0;
    }

    /** Used by the codec after loading regions directly. */
    void recount()
    {
        sampled = 0;
        real = 0;
        for (final long rk : flags.regionKeys())
        {
            for (final byte b : flags.region(rk))
            {
                if ((b & SAMPLED) != 0) sampled++;
                if ((b & REAL) != 0) real++;
            }
        }
    }
}
