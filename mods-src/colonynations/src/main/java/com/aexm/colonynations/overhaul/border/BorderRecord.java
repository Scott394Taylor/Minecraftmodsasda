package com.aexm.colonynations.overhaul.border;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * One settlement's culture border (spec 10 section 2; docs/overhaul/design.md sections 2 and 14.1), saved in
 * {@code WorldState.overhaul.borders} by settlement id. Record version 1. The chunk sets are stored compactly
 * ({@link ChunkSetCodec}) around a fixed origin, the settlement's chunk when the record was made.
 * <ul>
 *   <li>{@code chunks}: chunks inside the region the settlement holds; culture grows the border from these.</li>
 *   <li>{@code overflow}: chunks outside it (D-V4): a colony claim outside the region, a chunk 03 gave the faction in a
 *       region it does not hold (migration, design 15 step 3), and every chunk of an outpost or of a settlement that does
 *       not hold its region. Kept, never grown from.</li>
 * </ul>
 */
public final class BorderRecord
{
    public static final int VERSION = 1;

    public int version = VERSION;
    public String settlement;
    public String dimension;
    public String faction;
    public int originX;
    public int originZ;
    public String chunks = "";
    public String overflow = "";
    /** Culture points kept towards the next chunk. */
    public double points;
    /** Chunks acquired by culture so far (n of design 2.2; bought chunks are not counted). */
    public int acquired;
    /** Chunks bought (design 2.3; counted in the price's N, not in n). */
    public int bought;
    /** Culture of the days when the region had no neutral chunk next to the border (design 2.2 "Region limit"). */
    public double surplus;
    /** The last counted day's culture that went to surplus (0 when it went to the points), for pressure (design 4.1). */
    public double lastSurplus;
    /** Culture of the last day it was counted, and that day (-1: never). */
    public double lastCulture;
    public long lastDay = -1;
    /** The first claim (or the migration) is done. */
    public boolean claimed;

    transient Set<Long> inside;
    transient Set<Long> outside;

    public BorderRecord()
    {
    }

    public BorderRecord(final String settlement, final String dimension, final String faction, final int originX, final int originZ)
    {
        this.settlement = settlement;
        this.dimension = dimension;
        this.faction = faction;
        this.originX = originX;
        this.originZ = originZ;
    }

    /** Chunks inside the held region (decoded on first use). */
    public Set<Long> inside()
    {
        if (inside == null)
        {
            inside = new LinkedHashSet<>(ChunkSetCodec.decode(chunks, originX, originZ));
        }
        return inside;
    }

    /** Overflow chunks (decoded on first use). */
    public Set<Long> outside()
    {
        if (outside == null)
        {
            outside = new LinkedHashSet<>(ChunkSetCodec.decode(overflow, originX, originZ));
        }
        return outside;
    }

    public int size()
    {
        return inside().size() + outside().size();
    }

    /** Writes the chunk sets back into the saved strings. */
    public void encode()
    {
        chunks = ChunkSetCodec.encode(inside(), originX, originZ);
        overflow = ChunkSetCodec.encode(outside(), originX, originZ);
    }

    public void repair()
    {
        if (version < 1) version = VERSION;
        if (chunks == null) chunks = "";
        if (overflow == null) overflow = "";
        if (!Double.isFinite(points) || points < 0) points = 0;
        if (!Double.isFinite(surplus) || surplus < 0) surplus = 0;
        if (!Double.isFinite(lastCulture)) lastCulture = 0;
        if (!Double.isFinite(lastSurplus) || lastSurplus < 0) lastSurplus = 0;
        if (acquired < 0) acquired = 0;
        if (bought < 0) bought = 0;
        inside = null;
        outside = null;
    }
}
