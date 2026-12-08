package com.aexm.colonynations.capital.gen;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Capitals Phase 7 (docs/capitals/design.md 15.21): the Java port of {@code tools/capitalgen/model.py}. A box of
 * w x h x d cells holding block states (absent = air), with block light (design 8.3), walkable cells and paths, and the
 * support check of V1. Block facts are those of model.py (vanilla 1.21.1 light levels from the Minecraft Wiki "Light"
 * page, read 2026-12-07; anything unknown counts as an opaque full block). Cells are keyed by {@link #key}.
 */
public final class GenModel
{
    public static final int LIGHT_TARGET = 1;
    private static final String[] TRANSPARENT_PARTS = {"glass", "pane", "torch", "lantern", "_door", "trapdoor", "_fence", "fence_gate",
        "carpet", "_bed", "ladder", "_button", "pressure_plate", "flower_pot", "chain", "iron_bars", "rail", "blocksubstitution"};
    private static final String[] PASSABLE_PARTS = {"torch", "_door", "carpet", "_button", "pressure_plate", "rail", "blocksubstitution"};
    private static final int[][] SIX = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    public final int w;
    public final int h;
    public final int d;
    public final Map<Long, GenBlock> blocks = new HashMap<>();
    /** Hut anchor after the crop (x, y, z), or null. */
    public int[] anchor;
    public final List<int[]> entrances = new ArrayList<>();
    public final List<int[]> workPoints = new ArrayList<>();
    public final List<int[]> racks = new ArrayList<>();
    public final List<int[]> beds = new ArrayList<>();

    public GenModel(final int w, final int h, final int d)
    {
        this.w = w;
        this.h = h;
        this.d = d;
    }

    // ------------------------------------------------------------------------------------------------ keys

    private static final int OFF = 1 << 20;

    public static long key(final int x, final int y, final int z)
    {
        return ((long) (x + OFF) << 42) | ((long) (y + OFF) << 21) | (z + OFF);
    }

    public static int kx(final long k)
    {
        return (int) (k >>> 42) - OFF;
    }

    public static int ky(final long k)
    {
        return (int) ((k >>> 21) & 0x1FFFFF) - OFF;
    }

    public static int kz(final long k)
    {
        return (int) (k & 0x1FFFFF) - OFF;
    }

    public static long key(final int[] c)
    {
        return key(c[0], c[1], c[2]);
    }

    // ------------------------------------------------------------------------------------------------ block facts

    public static boolean transparent(final GenBlock st)
    {
        return GenBlock.isAir(st) || containsAny(st.name, TRANSPARENT_PARTS);
    }

    public static boolean passable(final GenBlock st)
    {
        if (GenBlock.isAir(st))
        {
            return true;
        }
        final String half = st.prop("half");
        if (st.name.endsWith("_door") && ("lower".equals(half) || "upper".equals(half)))
        {
            return true;
        }
        return containsAny(st.name, PASSABLE_PARTS);
    }

    /** Holds what stands on it: not air, not passable, not a lantern and not water. */
    public static boolean solid(final GenBlock st)
    {
        return !GenBlock.isAir(st) && !passable(st) && !st.name.contains("lantern") && !"minecraft:water".equals(st.name);
    }

    static boolean containsAny(final String s, final String[] parts)
    {
        for (final String p : parts)
        {
            if (s.contains(p))
            {
                return true;
            }
        }
        return false;
    }

    private static String attachRule(final String name)
    {
        return switch (name)
        {
            case "minecraft:torch" -> "below";
            case "minecraft:wall_torch", "minecraft:ladder" -> "behind";
            case "minecraft:lantern", "minecraft:soul_lantern" -> "below_or_above";
            default -> name.endsWith("_door") || name.endsWith("carpet") ? "below" : null;
        };
    }

    public static int emission(final GenBlock st)
    {
        if (GenBlock.isAir(st))
        {
            return 0;
        }
        return switch (st.name)
        {
            case "minecraft:torch", "minecraft:wall_torch" -> 14;
            case "minecraft:lantern", "minecraft:glowstone", "minecraft:sea_lantern" -> 15;
            case "minecraft:soul_lantern" -> 10;
            default -> 0;
        };
    }

    // ------------------------------------------------------------------------------------------------ cells

    public boolean inside(final int x, final int y, final int z)
    {
        return x >= 0 && x < w && y >= 0 && y < h && z >= 0 && z < d;
    }

    /** The state at a cell: null outside the model, air where nothing is set. */
    public GenBlock get(final int x, final int y, final int z)
    {
        if (!inside(x, y, z))
        {
            return null;
        }
        final GenBlock b = blocks.get(key(x, y, z));
        return b == null ? GenBlock.AIR : b;
    }

    public GenBlock get(final int[] c)
    {
        return get(c[0], c[1], c[2]);
    }

    private GenBlock getOrAir(final int x, final int y, final int z)
    {
        final GenBlock b = get(x, y, z);
        return b == null ? GenBlock.AIR : b;
    }

    public void set(final int x, final int y, final int z, final GenBlock st)
    {
        if (!inside(x, y, z))
        {
            throw new GenException("block outside the model at " + x + "," + y + "," + z);
        }
        if (GenBlock.isAir(st))
        {
            blocks.remove(key(x, y, z));
            return;
        }
        blocks.put(key(x, y, z), st);
    }

    public void set(final int[] c, final GenBlock st)
    {
        set(c[0], c[1], c[2], st);
    }

    // ------------------------------------------------------------------------------------------------ light (8.3)

    /** Block light per cell after propagation (cells outside the model are dark). */
    public Map<Long, Integer> blockLight()
    {
        final Map<Long, Integer> light = new HashMap<>();
        final ArrayDeque<Long> queue = new ArrayDeque<>();
        for (final Map.Entry<Long, GenBlock> e : blocks.entrySet())
        {
            final int em = emission(e.getValue());
            if (em > 0)
            {
                light.put(e.getKey(), em);
                queue.add(e.getKey());
            }
        }
        while (!queue.isEmpty())
        {
            final long k = queue.poll();
            final int lv = light.get(k);
            if (lv <= 1)
            {
                continue;
            }
            final int x = kx(k);
            final int y = ky(k);
            final int z = kz(k);
            for (final int[] s : SIX)
            {
                final int nx = x + s[0];
                final int ny = y + s[1];
                final int nz = z + s[2];
                if (!inside(nx, ny, nz) || !transparent(get(nx, ny, nz)))
                {
                    continue;
                }
                final long n = key(nx, ny, nz);
                if (light.getOrDefault(n, 0) < lv - 1)
                {
                    light.put(n, lv - 1);
                    queue.add(n);
                }
            }
        }
        return light;
    }

    // ------------------------------------------------------------------------------------------------ paths (8.3)

    public boolean walkable(final int x, final int y, final int z)
    {
        if (!inside(x, y, z) || y < 1)
        {
            return false;
        }
        final GenBlock below = get(x, y - 1, z);
        final GenBlock head = y + 1 < h ? get(x, y + 1, z) : GenBlock.AIR;
        return solid(below) && passable(get(x, y, z)) && passable(head);
    }

    public boolean walkable(final int[] c)
    {
        return walkable(c[0], c[1], c[2]);
    }

    public boolean roofed(final int x, final int y, final int z)
    {
        for (int yy = y + 2; yy < h; yy++)
        {
            if (solid(get(x, yy, z)))
            {
                return true;
            }
        }
        return false;
    }

    /** Walkable cells reached from the start cells (4 directions, one block up or down). */
    public Set<Long> reachable(final List<int[]> starts)
    {
        final Set<Long> seen = new HashSet<>();
        final ArrayDeque<Long> queue = new ArrayDeque<>();
        for (final int[] p : starts)
        {
            if (walkable(p) && seen.add(key(p)))
            {
                queue.add(key(p));
            }
        }
        while (!queue.isEmpty())
        {
            final long k = queue.poll();
            final int x = kx(k);
            final int y = ky(k);
            final int z = kz(k);
            for (final int[] dxz : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
            {
                for (final int dy : new int[] {0, 1, -1})
                {
                    final int nx = x + dxz[0];
                    final int ny = y + dy;
                    final int nz = z + dxz[1];
                    final long n = key(nx, ny, nz);
                    if (seen.contains(n) || !walkable(nx, ny, nz))
                    {
                        continue;
                    }
                    if (dy == 1 && y + 2 < h && !passable(get(x, y + 2, z)))
                    {
                        continue;
                    }
                    if (dy == -1 && !passable(get(nx, y + 1, nz)))
                    {
                        continue;
                    }
                    seen.add(n);
                    queue.add(n);
                }
            }
        }
        return seen;
    }

    /** Walkable cells under a roof, in y, z, x order. */
    public List<int[]> interiorCells()
    {
        final List<int[]> out = new ArrayList<>();
        for (int y = 1; y < h; y++)
        {
            for (int z = 0; z < d; z++)
            {
                for (int x = 0; x < w; x++)
                {
                    if (walkable(x, y, z) && roofed(x, y, z))
                    {
                        out.add(new int[] {x, y, z});
                    }
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ support (V1)

    public boolean supported(final long pos, final GenBlock st)
    {
        final int x = kx(pos);
        final int y = ky(pos);
        final int z = kz(pos);
        final String rule = attachRule(st.name);
        if (rule == null)
        {
            return true;
        }
        if (st.name.endsWith("_door") && "upper".equals(st.prop("half")))
        {
            final GenBlock below = get(x, y - 1, z);
            return below != null && below.name.equals(st.name);
        }
        return switch (rule)
        {
            case "below" -> solid(getOrAir(x, y - 1, z));
            case "below_or_above" -> "true".equals(st.prop("hanging")) ? solid(getOrAir(x, y + 1, z)) : solid(getOrAir(x, y - 1, z));
            case "behind" -> {
                final String facing = st.prop("facing") == null ? "north" : st.prop("facing");
                final int[] f = GenGrammar.facing(facing);
                yield solid(getOrAir(x - f[0], y, z - f[1]));
            }
            default -> true;
        };
    }

    /** Blocks not held: unsupported attached blocks, and solid blocks not joined by faces to the ground layer. */
    public List<Long> floating()
    {
        final Set<Long> seen = new HashSet<>();
        final ArrayDeque<Long> queue = new ArrayDeque<>();
        for (final Map.Entry<Long, GenBlock> e : blocks.entrySet())
        {
            if (ky(e.getKey()) == 0 && !GenBlock.isAir(e.getValue()))
            {
                seen.add(e.getKey());
                queue.add(e.getKey());
            }
        }
        while (!queue.isEmpty())
        {
            final long k = queue.poll();
            for (final int[] s : SIX)
            {
                final long n = key(kx(k) + s[0], ky(k) + s[1], kz(k) + s[2]);
                if (seen.contains(n) || !blocks.containsKey(n))
                {
                    continue;
                }
                seen.add(n);
                queue.add(n);
            }
        }
        final List<Long> out = new ArrayList<>();
        for (final Map.Entry<Long, GenBlock> e : blocks.entrySet())
        {
            if (!seen.contains(e.getKey()) || !supported(e.getKey(), e.getValue()))
            {
                out.add(e.getKey());
            }
        }
        out.sort(GenModel::compareKeys);
        return out;
    }

    /** Orders cell keys as Python orders (x, y, z) tuples. */
    public static int compareKeys(final long a, final long b)
    {
        int c = Integer.compare(kx(a), kx(b));
        if (c == 0)
        {
            c = Integer.compare(ky(a), ky(b));
        }
        return c != 0 ? c : Integer.compare(kz(a), kz(b));
    }

    public static String cell(final long k)
    {
        return "(" + kx(k) + ", " + ky(k) + ", " + kz(k) + ")";
    }

    public static String cell(final int[] c)
    {
        return c == null ? "None" : "(" + c[0] + ", " + c[1] + ", " + c[2] + ")";
    }
}
