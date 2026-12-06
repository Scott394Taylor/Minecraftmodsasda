package com.aexm.colonynations.territory;

import java.util.ArrayList;
import java.util.List;

/**
 * Who holds each chunk (spec 03 section 1 "per-chunk state"): owner, runner-up, both influences, the contested flag
 * and the hysteresis counter. Factions are stored as an index into {@link #factions} plus one (0 = nobody); the list
 * only grows, so indices stay valid across saves. Pure.
 */
public final class TerritoryMap
{
    public static final byte CONTESTED = 1;

    public final List<String> factions = new ArrayList<>();
    final Grid.Shorts owner = new Grid.Shorts();
    final Grid.Shorts runnerUp = new Grid.Shorts();
    final Grid.Shorts pending = new Grid.Shorts();
    final Grid.Bytes pendingCount = new Grid.Bytes();
    final Grid.Bytes flags = new Grid.Bytes();
    final Grid.Floats top = new Grid.Floats(0f);
    final Grid.Floats second = new Grid.Floats(0f);

    /** Index (plus one) of a faction, adding it if new. */
    public int index(final String faction)
    {
        final int i = factions.indexOf(faction);
        if (i >= 0)
        {
            return i + 1;
        }
        factions.add(faction);
        return factions.size();
    }

    public String faction(final int index)
    {
        return index <= 0 || index > factions.size() ? null : factions.get(index - 1);
    }

    public int ownerIndex(final int x, final int z)
    {
        return owner.get(x, z);
    }

    /** The faction holding the chunk, or null. */
    public String ownerAt(final int x, final int z)
    {
        return faction(owner.get(x, z));
    }

    public String runnerUpAt(final int x, final int z)
    {
        return faction(runnerUp.get(x, z));
    }

    public boolean contested(final int x, final int z)
    {
        return (flags.get(x, z) & CONTESTED) != 0;
    }

    public float topInfluence(final int x, final int z)
    {
        return top.get(x, z);
    }

    public float secondInfluence(final int x, final int z)
    {
        return second.get(x, z);
    }

    /** Evaluations in a row a challenger has led the holder by the hysteresis margin, and who. */
    public int pendingCount(final int x, final int z)
    {
        return pendingCount.get(x, z);
    }

    public String pendingAt(final int x, final int z)
    {
        return faction(pending.get(x, z));
    }

    public List<Long> regionKeys()
    {
        return owner.regionKeys();
    }

    /** Every chunk key held by a faction. */
    public List<Long> chunksOf(final String faction)
    {
        final int idx = factions.indexOf(faction) + 1;
        final List<Long> out = new ArrayList<>();
        if (idx <= 0)
        {
            return out;
        }
        for (final long rk : owner.regionKeys())
        {
            final short[] cells = owner.region(rk);
            for (int i = 0; i < cells.length; i++)
            {
                if (cells[i] == idx)
                {
                    out.add(Grid.key(Grid.cellX(Grid.x(rk), i), Grid.cellZ(Grid.z(rk), i)));
                }
            }
        }
        return out;
    }

    /** Chunk counts held, indexed like {@link #factions}. */
    public int[] counts()
    {
        final int[] c = new int[factions.size()];
        for (final long rk : owner.regionKeys())
        {
            for (final short s : owner.region(rk))
            {
                if (s > 0 && s <= c.length)
                {
                    c[s - 1]++;
                }
            }
        }
        return c;
    }

    public int contestedCount()
    {
        int n = 0;
        for (final long rk : flags.regionKeys())
        {
            for (final byte b : flags.region(rk))
            {
                if ((b & CONTESTED) != 0) n++;
            }
        }
        return n;
    }

    public void clear()
    {
        owner.clear();
        runnerUp.clear();
        pending.clear();
        pendingCount.clear();
        flags.clear();
        top.clear();
        second.clear();
    }
}
