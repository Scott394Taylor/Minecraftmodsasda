package com.aexm.colonyminds.pathing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One colony's decaying hazard memory (docs/02-workstream-a-pathing.md, A2).
 * <p>
 * Written on the server thread only. Path jobs read {@link #snapshot()}, an immutable map published through a
 * volatile field, so the pathfinding thread never sees a map being modified.
 */
public final class HazardMap
{
    public static final int CAUSE_FIRE = 1;
    public static final int CAUSE_DROWN = 2;
    public static final int CAUSE_FALL = 4;
    public static final int CAUSE_MOB = 8;
    public static final int CAUSE_EXPLOSION = 16;
    public static final int CAUSE_STUCK = 32;
    public static final int CAUSE_OTHER = 64;

    public static final int MAX_CELLS = 4096;
    public static final float PRUNE_BELOW = 0.05f;
    public static final float SAVE_ABOVE = 0.1f;

    /** Mutable cell. */
    public static final class Cell
    {
        public float heat;
        public long updated;
        public int causes;
        public int incidents;
        /** Up to 64 distinct reporters, by citizen id modulo 64. */
        public long reporters;

        public float heatAt(final long now, final long halfLifeTicks)
        {
            if (halfLifeTicks <= 0 || now <= updated)
            {
                return heat;
            }
            return (float) (heat * Math.pow(0.5, (double) (now - updated) / halfLifeTicks));
        }

        public int reporterCount()
        {
            return Long.bitCount(reporters);
        }
    }

    private record SavedCell(long key, float heat, long updated, int causes, int incidents, long reporters)
    {
        static final Codec<SavedCell> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("k").forGetter(SavedCell::key),
            Codec.FLOAT.fieldOf("h").forGetter(SavedCell::heat),
            Codec.LONG.fieldOf("t").forGetter(SavedCell::updated),
            Codec.INT.fieldOf("c").forGetter(SavedCell::causes),
            Codec.INT.fieldOf("n").forGetter(SavedCell::incidents),
            Codec.LONG.fieldOf("r").forGetter(SavedCell::reporters)
        ).apply(i, SavedCell::new));
    }

    private final Map<Long, Cell> cells = new HashMap<>();
    private volatile Map<Long, Float> snapshot = Map.of();
    private boolean dirty;
    private long lastPublish;

    /** Cell key for a block position: 2×2×2 cells. */
    public static long cellKey(final int x, final int y, final int z)
    {
        return BlockPos.asLong(x >> 1, y >> 1, z >> 1);
    }

    public void record(final BlockPos pos, final float heatAdded, final int cause, final int citizenId, final long now, final long halfLife)
    {
        final long key = cellKey(pos.getX(), pos.getY(), pos.getZ());
        Cell cell = cells.get(key);
        if (cell == null)
        {
            if (cells.size() >= MAX_CELLS)
            {
                evictColdest(now, halfLife);
            }
            cell = new Cell();
            cells.put(key, cell);
        }
        cell.heat = Math.min(1f, cell.heatAt(now, halfLife) + heatAdded);
        cell.updated = now;
        cell.causes |= cause;
        cell.incidents++;
        cell.reporters |= 1L << Math.floorMod(citizenId, 64);
        dirty = true;
    }

    /** Area changed (block placed/broken, building built): forget cells within {@code radiusCells}. */
    public void clearAround(final BlockPos pos, final int radiusCells)
    {
        final int cx = pos.getX() >> 1;
        final int cy = pos.getY() >> 1;
        final int cz = pos.getZ() >> 1;
        for (int dx = -radiusCells; dx <= radiusCells; dx++)
        {
            for (int dy = -radiusCells; dy <= radiusCells; dy++)
            {
                for (int dz = -radiusCells; dz <= radiusCells; dz++)
                {
                    if (cells.remove(BlockPos.asLong(cx + dx, cy + dy, cz + dz)) != null)
                    {
                        dirty = true;
                    }
                }
            }
        }
    }

    /** Prunes cold cells and republishes the snapshot if dirty and at least {@code minIntervalTicks} passed. */
    public void maybePublish(final long now, final long halfLife, final long minIntervalTicks)
    {
        if (!dirty || now - lastPublish < minIntervalTicks)
        {
            return;
        }
        final Map<Long, Float> next = new HashMap<>();
        cells.entrySet().removeIf(e -> e.getValue().heatAt(now, halfLife) < PRUNE_BELOW);
        cells.forEach((k, c) -> next.put(k, c.heatAt(now, halfLife)));
        snapshot = Map.copyOf(next);
        dirty = false;
        lastPublish = now;
    }

    /** Immutable, safe to read from any thread. */
    public Map<Long, Float> snapshot()
    {
        return snapshot;
    }

    public Map<Long, Cell> cells()
    {
        return cells;
    }

    private void evictColdest(final long now, final long halfLife)
    {
        Long coldest = null;
        float min = Float.MAX_VALUE;
        for (final Map.Entry<Long, Cell> e : cells.entrySet())
        {
            final float h = e.getValue().heatAt(now, halfLife);
            if (h < min)
            {
                min = h;
                coldest = e.getKey();
            }
        }
        if (coldest != null)
        {
            cells.remove(coldest);
        }
    }

    public static final Codec<HazardMap> CODEC = SavedCell.CODEC.listOf().xmap(list -> {
        final HazardMap map = new HazardMap();
        for (final SavedCell s : list)
        {
            final Cell c = new Cell();
            c.heat = s.heat();
            c.updated = s.updated();
            c.causes = s.causes();
            c.incidents = s.incidents();
            c.reporters = s.reporters();
            map.cells.put(s.key(), c);
        }
        map.dirty = true;
        return map;
    }, map -> {
        final List<SavedCell> out = new ArrayList<>();
        map.cells.forEach((k, c) -> {
            if (c.heat >= SAVE_ABOVE)
            {
                out.add(new SavedCell(k, c.heat, c.updated, c.causes, c.incidents, c.reporters));
            }
        });
        return out;
    });
}
