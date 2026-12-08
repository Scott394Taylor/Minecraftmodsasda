package com.aexm.colonynations.capital.gen;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Capitals Phase 7 (design 15.21): the shape grammar, the Java port of {@code tools/capitalgen/grammar.py} (design 8.2
 * step 3). Parts write roles into a {@link GenShell}; {@link #materialize} turns roles into blocks with the building's
 * {@link GenBlocks.Look}. Every loop runs in the Python order where the order can change the result (sorted cells,
 * sides north, south, west, east), and integer division and remainders follow Python's floor rules.
 */
public final class GenGrammar
{
    /** Python's SIDES dict order. */
    public static final String[] SIDE_ORDER = {"north", "south", "west", "east"};

    private GenGrammar()
    {
    }

    /** {dx, dz} of a side. */
    public static int[] facing(final String side)
    {
        return switch (side)
        {
            case "north" -> new int[] {0, -1};
            case "south" -> new int[] {0, 1};
            case "west" -> new int[] {-1, 0};
            case "east" -> new int[] {1, 0};
            default -> throw new GenException("unknown side " + side);
        };
    }

    public static String opposite(final String side)
    {
        return switch (side)
        {
            case "north" -> "south";
            case "south" -> "north";
            case "west" -> "east";
            case "east" -> "west";
            default -> throw new GenException("unknown side " + side);
        };
    }

    private static int kx(final long c)
    {
        return GenModel.kx(c);
    }

    private static int kz(final long c)
    {
        return GenModel.kz(c);
    }

    private static long col(final int x, final int z)
    {
        return GenPart.col(x, z);
    }

    // ------------------------------------------------------------------------------------------------ roofs

    /** Height of the roof surface over each column, by roof kind (0 = the eave line). */
    static TreeMap<Long, Integer> heights(final GenPart part, final Set<Long> fp)
    {
        final int x0 = part.x;
        final int x1 = part.x + part.w - 1;
        final int z0 = part.z;
        final int z1 = part.z + part.d - 1;
        final TreeMap<Long, Integer> h = new TreeMap<>();
        if ("gable".equals(part.roof))
        {
            final boolean alongX = part.w >= part.d;
            for (final long c : fp)
            {
                final int x = kx(c);
                final int z = kz(c);
                h.put(c, alongX ? Math.min(z - z0, z1 - z) : Math.min(x - x0, x1 - x));
            }
        }
        else if ("hip".equals(part.roof) || "tiers".equals(part.roof))
        {
            for (final long c : fp)
            {
                final int x = kx(c);
                final int z = kz(c);
                h.put(c, Math.min(Math.min(x - x0, x1 - x), Math.min(z - z0, z1 - z)));
            }
        }
        else if ("dome".equals(part.roof) && "box".equals(part.kind))
        {
            final double r = (Math.min(part.w, part.d) - 1) / 2.0;
            final double cx = part.x + (part.w - 1) / 2.0;
            final double cz = part.z + (part.d - 1) / 2.0;
            for (final long c : fp)
            {
                final double dx = kx(c) - cx;
                final double dz = kz(c) - cz;
                final double rad = Math.sqrt(dx * dx + dz * dz);
                h.put(c, rad > r + 0.5 ? 0 : Math.max(0, dome(r, rad, part.domeRatio)));
            }
        }
        else if ("cone".equals(part.roof) || "dome".equals(part.roof))
        {
            final double r = (part.w - 1) / 2.0;
            final double cx = part.x + r;
            final double cz = part.z + r;
            for (final long c : fp)
            {
                final double dx = kx(c) - cx;
                final double dz = kz(c) - cz;
                final double rad = Math.sqrt(dx * dx + dz * dz);
                if ("cone".equals(part.roof))
                {
                    h.put(c, Math.max(0, (int) Math.floor(r - rad + 0.5)));
                }
                else
                {
                    h.put(c, Math.max(0, dome(r, rad, part.domeRatio)));
                }
            }
        }
        else
        {
            for (final long c : fp)
            {
                h.put(c, 0);
            }
        }
        return h;
    }

    /** {@code int(round(sqrt(max(0, (r + 0.5)^2 - rad^2)) * ratio))} with Python's round half to even. */
    private static int dome(final double r, final double rad, final double ratio)
    {
        final double a = r + 0.5;
        return (int) Math.rint(Math.sqrt(Math.max(0.0, a * a - rad * rad)) * ratio);
    }

    static TreeMap<Long, Integer> roof(final GenShell shell, final GenPart part, final Set<Long> fp, final int baseY0)
    {
        TreeMap<Long, Integer> h = heights(part, fp);
        int baseY = baseY0;
        final boolean alongX = part.w >= part.d;
        if (part.eaves)
        {
            final TreeSet<Long> ring = new TreeSet<>();
            for (final long c : fp)
            {
                for (final String side : SIDE_ORDER)
                {
                    final int[] s = facing(side);
                    final long n = col(kx(c) + s[0], kz(c) + s[1]);
                    if (!fp.contains(n))
                    {
                        ring.add(n);
                    }
                }
            }
            final TreeMap<Long, Integer> raised = new TreeMap<>();
            for (final Map.Entry<Long, Integer> e : h.entrySet())
            {
                raised.put(e.getKey(), e.getValue() + 1);
            }
            h = raised;
            for (final long c : ring)
            {
                final int x = kx(c);
                final int z = kz(c);
                h.put(c, 0);
                if ("gable".equals(part.roof))
                {
                    Long end = fp.contains(col(x + 1, z)) ? Long.valueOf(col(x + 1, z)) : fp.contains(col(x - 1, z)) ? Long.valueOf(col(x - 1, z)) : null;
                    if (!alongX)
                    {
                        end = fp.contains(col(x, z + 1)) ? Long.valueOf(col(x, z + 1)) : fp.contains(col(x, z - 1)) ? Long.valueOf(col(x, z - 1)) : null;
                    }
                    if (end != null && ((alongX && part.z <= z && z < part.z + part.d) || (!alongX && part.x <= x && x < part.x + part.w)))
                    {
                        h.put(c, h.get(end));
                    }
                }
            }
            baseY -= 1;
        }
        final Set<Long> cols = h.keySet();
        for (final Map.Entry<Long, Integer> e : new ArrayList<>(h.entrySet()))
        {
            final int x = kx(e.getKey());
            final int z = kz(e.getKey());
            final int hv = e.getValue();
            final List<String> lower = new ArrayList<>();
            int lo = hv;
            for (final String side : SIDE_ORDER)
            {
                final int[] s = facing(side);
                final long n = col(x + s[0], z + s[1]);
                final Integer got = h.get(n);
                final int nh = got == null ? -1 : got;
                lo = Math.min(lo, cols.contains(n) ? Math.max(nh, 0) : 0);
                final boolean slopeSide = part.w >= part.d ? ("north".equals(side) || "south".equals(side)) : ("east".equals(side) || "west".equals(side));
                if (nh < hv && (!"gable".equals(part.roof) || slopeSide))
                {
                    lower.add(side);
                }
            }
            for (int y = baseY + lo; y < baseY + hv; y++)
            {
                shell.set(x, y, z, "roof", "full");
            }
            final String[] role;
            if (lower.size() == 1)
            {
                role = new String[] {"roof", "stairs", opposite(lower.get(0)), "bottom"};
            }
            else if (lower.size() == 2 && "gable".equals(part.roof) && (pair(lower, "north", "south") || pair(lower, "east", "west")))
            {
                role = new String[] {"roof", "slab", "bottom"};
            }
            else
            {
                role = new String[] {"roof", "full"};
            }
            shell.set(x, baseY + hv, z, role);
        }
        if ("gable".equals(part.roof))
        {
            final List<int[]> ends = new ArrayList<>();
            if (alongX)
            {
                for (int z = part.z; z < part.z + part.d; z++)
                {
                    ends.add(new int[] {part.x, z});
                }
                for (int z = part.z; z < part.z + part.d; z++)
                {
                    ends.add(new int[] {part.x + part.w - 1, z});
                }
            }
            else
            {
                for (int x = part.x; x < part.x + part.w; x++)
                {
                    ends.add(new int[] {x, part.z});
                }
                for (int x = part.x; x < part.x + part.w; x++)
                {
                    ends.add(new int[] {x, part.z + part.d - 1});
                }
            }
            for (final int[] c : ends)
            {
                final Integer hv = h.get(col(c[0], c[1]));
                if (hv == null)
                {
                    throw new GenException("gable end " + c[0] + "," + c[1] + " has no roof height");
                }
                final int topY = baseY + hv;
                for (int y = part.top() + 1; y < topY; y++)
                {
                    shell.set(c[0], y, c[1], "wall", "full");
                }
            }
        }
        if (part.crest)
        {
            int max = Integer.MIN_VALUE;
            for (final int v : h.values())
            {
                max = Math.max(max, v);
            }
            final int y0 = baseY + max + 1;
            final List<int[]> run = new ArrayList<>();
            if (alongX)
            {
                final int zc = part.z + Math.floorDiv(part.d, 2);
                for (int x = part.x + 1; x < part.x + part.w - 1; x++)
                {
                    run.add(new int[] {x, zc});
                }
            }
            else
            {
                final int xc = part.x + Math.floorDiv(part.w, 2);
                for (int z = part.z + 1; z < part.z + part.d - 1; z++)
                {
                    run.add(new int[] {xc, z});
                }
            }
            for (int i = 0; i < run.size(); i++)
            {
                final int[] c = run.get(i);
                shell.set(c[0], y0, c[1], "wall", "full");
                shell.set(c[0], y0 + 2, c[1], "wall", "full");
                if (i % 2 == 0)
                {
                    shell.set(c[0], y0 + 1, c[1], "wall", "full");
                }
            }
        }
        return h;
    }

    private static boolean pair(final List<String> two, final String a, final String b)
    {
        return (two.get(0).equals(a) && two.get(1).equals(b)) || (two.get(0).equals(b) && two.get(1).equals(a));
    }

    // ------------------------------------------------------------------------------------------------ parts

    static TreeSet<Long> box(final GenShell shell, final GenPart part)
    {
        final TreeSet<Long> fp = part.footprint();
        final TreeSet<Long> per = part.perimeter(fp);
        final int y0 = part.y;
        final int top = part.top();
        for (final long c : fp)
        {
            final int x = kx(c);
            final int z = kz(c);
            final boolean onPer = per.contains(c);
            shell.set(x, y0, z, onPer ? "foundation" : "floor", "full");
            for (int y = y0 + 1; y < top + 1; y++)
            {
                if (onPer)
                {
                    if (part.isCorner(x, z))
                    {
                        shell.set(x, y, z, "frame", "log", "y");
                    }
                    else
                    {
                        shell.set(x, y, z, "wall", "full");
                    }
                }
                else if (Math.floorMod(y - y0, part.storeyH) == 0)
                {
                    shell.set(x, y, z, "floor", "full");
                }
                else
                {
                    shell.clear(x, y, z);
                }
            }
        }
        // Windows: every `windows` cells on each side, one per storey at the storey's second course.
        if (part.windows != 0 && "box".equals(part.kind))
        {
            for (final String side : SIDE_ORDER)
            {
                final List<int[]> cells = part.sideCells(side);
                final String axis = "north".equals(side) || "south".equals(side) ? "x" : "z";
                for (int i = 0; i < cells.size(); i++)
                {
                    if (i == 0 || i == cells.size() - 1 || Math.floorMod(i, part.windows) != Math.floorDiv(part.windows, 2))
                    {
                        continue;
                    }
                    for (int s = 0; s < part.storeys; s++)
                    {
                        shell.set(cells.get(i)[0], y0 + s * part.storeyH + 2, cells.get(i)[1], "window", axis);
                    }
                }
            }
        }
        else if (part.windows != 0 && "round".equals(part.kind))
        {
            final int r = Math.floorDiv(part.w - 1, 2);
            final int cx = part.x + r;
            final int cz = part.z + r;
            final int[] dc = part.doorCell();
            for (final long c : per)
            {
                final int x = kx(c);
                final int z = kz(c);
                final boolean isDoor = dc != null && dc[0] == x && dc[1] == z;
                if ((x == cx) != (z == cz) && !isDoor)
                {
                    final String axis = x != cx ? "z" : "x";
                    for (int s = 0; s < part.storeys; s++)
                    {
                        shell.set(x, y0 + s * part.storeyH + 2, z, "window", axis);
                    }
                }
            }
        }
        // Patterned upper facade (merchant_republic, C96).
        if ("diamond".equals(part.pattern))
        {
            for (final String side : SIDE_ORDER)
            {
                final List<int[]> cells = part.sideCells(side);
                for (int i = 0; i < cells.size(); i++)
                {
                    final int x = cells.get(i)[0];
                    final int z = cells.get(i)[1];
                    for (int y = y0 + part.storeyH + 1; y < top + 1; y++)
                    {
                        final String[] role = shell.get(x, y, z);
                        if (role != null && role.length > 0 && "wall".equals(role[0]) && (Math.floorMod(i + y, 4) == 0 || Math.floorMod(i - y, 4) == 0))
                        {
                            shell.set(x, y, z, "wall2", "full");
                        }
                    }
                }
            }
        }
        // Arcade (loggia) on one side of the ground storey (merchant_republic, C96).
        if (part.arcade != null)
        {
            final String side = part.arcade;
            final List<int[]> cells = part.sideCells(side);
            final int mid = cells.size() / 2;
            final int[] in = facing(opposite(side));
            final int dx = in[0];
            final int dz = in[1];
            for (int i = 0; i < cells.size(); i++)
            {
                final int x = cells.get(i)[0];
                final int z = cells.get(i)[1];
                for (int y = y0 + 1; y < y0 + part.storeyH; y++)
                {
                    if (Math.floorMod(i - mid, 2) == 1)
                    {
                        shell.set(x, y, z, "frame", "log", "y");
                    }
                    else if (y == y0 + part.storeyH - 1)
                    {
                        shell.set(x, y, z, "trim", "slab", "top");
                    }
                    else
                    {
                        shell.clear(x, y, z);
                    }
                }
                shell.set(x, y0, z, "floor", "full");
                for (final int k : new int[] {1, 2})
                {
                    shell.reserve(x + dx * k, y0 + 1, z + dz * k);
                }
                final int wx = x + dx * 3;
                final int wz = z + dz * 3;
                for (int y = y0 + 1; y < y0 + part.storeyH; y++)
                {
                    shell.set(wx, y, wz, "wall", "full");
                }
            }
            final int[] m = cells.get(cells.size() / 2);
            final int ix = m[0] + dx * 3;
            final int iz = m[1] + dz * 3;
            shell.set(ix, y0 + 1, iz, "door", side, "lower");
            shell.set(ix, y0 + 2, iz, "door", side, "upper");
            shell.doorways.add(new int[] {ix, y0 + 1, iz});
            shell.reserve(ix + dx, y0 + 1, iz + dz);
            shell.reserve(ix - dx, y0 + 1, iz - dz);
        }
        // Interior colonnade (polis Tholos, C120).
        if (part.colonnade && "round".equals(part.kind))
        {
            final double r = (part.w - 1) / 2.0;
            final double cx = part.x + r;
            final double cz = part.z + r;
            final double ring = r - 2.5;
            for (final long c : fp)
            {
                final int x = kx(c);
                final int z = kz(c);
                final double dx = x - cx;
                final double dz = z - cz;
                final double rad = Math.sqrt(dx * dx + dz * dz);
                if (Math.abs(rad - ring) < 0.5 && Math.floorMod(x + z, 2) == 0)
                {
                    for (int y = y0 + 1; y < top + 1; y++)
                    {
                        shell.set(x, y, z, "frame", "log", "y");
                    }
                    shell.reserve(x, y0 + 1, z);
                }
            }
        }
        // Tiered eaves (shogunate keep, C166).
        if ("tiers".equals(part.roof) && "box".equals(part.kind))
        {
            for (int s = 1; s < part.storeys; s++)
            {
                final int y = y0 + s * part.storeyH;
                for (final String side : SIDE_ORDER)
                {
                    final int[] f = facing(side);
                    for (final int[] c : part.sideCells(side))
                    {
                        shell.set(c[0] + f[0], y, c[1] + f[1], "roof", "stairs", opposite(side), "bottom");
                    }
                }
                for (final int cx : new int[] {part.x - 1, part.x + part.w})
                {
                    for (final int cz : new int[] {part.z - 1, part.z + part.d})
                    {
                        shell.set(cx, y, cz, "roof", "slab", "bottom");
                    }
                }
                final int[][] corners = {{part.x, part.z - 1}, {part.x + part.w - 1, part.z - 1}, {part.x, part.z + part.d},
                    {part.x + part.w - 1, part.z + part.d}, {part.x - 1, part.z}, {part.x - 1, part.z + part.d - 1}, {part.x + part.w, part.z},
                    {part.x + part.w, part.z + part.d - 1}};
                for (final int[] c : corners)
                {
                    shell.set(c[0], y, c[1], "roof", "slab", "bottom");
                }
            }
        }
        // Piers in a box (sultanate Bedesten, C154).
        if (part.colonnade && "box".equals(part.kind))
        {
            final int xa = part.x + 3;
            final int xb = part.x + part.w - 4;
            final int za = part.z + 3;
            final int zb = part.z + part.d - 4;
            final int xm = Math.floorDiv(xa + xb, 2);
            final int zm = Math.floorDiv(za + zb, 2);
            final int[][] piers = {{xa, za}, {xm, za}, {xb, za}, {xa, zm}, {xb, zm}, {xa, zb}, {xm, zb}, {xb, zb}};
            for (final int[] p : piers)
            {
                for (int y = y0 + 1; y < y0 + part.storeyH; y++)
                {
                    shell.set(p[0], y, p[1], "frame", "log", "y");
                }
                reserveAround(shell, p[0], y0 + 1, p[1]);
            }
        }
        // A well (ecclesiastical_principality, C24).
        if (part.well)
        {
            final int wx = part.x + Math.floorDiv(part.w, 2);
            final int wz = part.z + Math.floorDiv(part.d, 2);
            shell.set(wx, y0, wz, "water");
            reserveAround(shell, wx, y0 + 1, wz);
        }
        // Ladder in the first inside corner for upper storeys.
        if (part.storeys > 1 && "box".equals(part.kind) && part.arcade == null)
        {
            final int lx = part.x + 1;
            final int lz = part.z + 1;
            for (int y = y0 + 1; y < top; y++)
            {
                shell.set(lx, y, lz, "ladder", "east");
            }
            shell.reserve(lx, y0 + 1, lz);
            shell.reserve(lx + 1, y0 + 1, lz);
            shell.reserve(lx, y0 + 1, lz + 1);
        }
        roof(shell, part, fp, top + 1);
        // Main door.
        final int[] dc = part.doorCell();
        if (dc != null && !part.door.equals(part.arcade))
        {
            door(shell, part, dc, part.door);
        }
        if (part.arcade != null)
        {
            final List<int[]> cells = part.sideCells(part.arcade);
            final int[] m = cells.get(cells.size() / 2);
            final int[] f = facing(part.arcade);
            apron(shell, m[0] + f[0], y0, m[1] + f[1]);
            shell.entrances.add(new int[] {m[0] + f[0], y0 + 1, m[1] + f[1]});
        }
        final TreeSet<Long> room = new TreeSet<>(fp);
        room.removeAll(per);
        final int rooms = "box".equals(part.kind) ? part.storeys : 1;
        if (rooms > 0)
        {
            shell.rooms.add(new GenShell.Room(part, y0 + 1, room));
        }
        return fp;
    }

    /** The cell and its four sides (Python: list(SIDES.values()) + [(0, 0)]). */
    private static void reserveAround(final GenShell shell, final int x, final int y, final int z)
    {
        for (final String side : SIDE_ORDER)
        {
            final int[] f = facing(side);
            shell.reserve(x + f[0], y, z + f[1]);
        }
        shell.reserve(x, y, z);
    }

    static void apron(final GenShell shell, final int x, final int y0, final int z)
    {
        shell.set(x, y0, z, "foundation", "full");
        shell.clear(x, y0 + 1, z);
        shell.clear(x, y0 + 2, z);
    }

    static void door(final GenShell shell, final GenPart part, final int[] cell, final String side)
    {
        final int x = cell[0];
        final int z = cell[1];
        final int y0 = part.y;
        shell.set(x, y0 + 1, z, "door", side, "lower");
        shell.set(x, y0 + 2, z, "door", side, "upper");
        shell.doorways.add(new int[] {x, y0 + 1, z});
        final int[] f = facing(side);
        final int ox = x + f[0];
        final int oz = z + f[1];
        apron(shell, ox, y0, oz);
        shell.entrances.add(new int[] {ox, y0 + 1, oz});
        shell.reserve(x - f[0], y0 + 1, z - f[1]);
        if (part.jamb)
        {
            final boolean ns = "north".equals(side) || "south".equals(side);
            final int px = ns ? 1 : 0;
            final int pz = ns ? 0 : 1;
            for (int y = y0 + 1; y < y0 + 4; y++)
            {
                shell.set(ox + px, y, oz + pz, "trim", "full");
                shell.set(ox - px, y, oz - pz, "trim", "full");
            }
            shell.set(ox, y0 + 3, oz, "trim", "full");
            shell.set(ox + px, y0, oz + pz, "foundation", "full");
            shell.set(ox - px, y0, oz - pz, "foundation", "full");
        }
    }

    static TreeSet<Long> yard(final GenShell shell, final GenPart part)
    {
        final TreeSet<Long> fp = part.footprint();
        final TreeSet<Long> per = part.perimeter(fp);
        final int y0 = part.y;
        for (final long c : fp)
        {
            final int x = kx(c);
            final int z = kz(c);
            shell.set(x, y0, z, "foundation", "full");
            for (int y = y0 + 1; y < y0 + part.wallH + 1; y++)
            {
                if (per.contains(c))
                {
                    if (y == y0 + part.wallH)
                    {
                        shell.set(x, y, z, "trim", "slab", "bottom");
                    }
                    else if (part.isCorner(x, z))
                    {
                        shell.set(x, y, z, "frame", "log", "y");
                    }
                    else
                    {
                        shell.set(x, y, z, "wall", "full");
                    }
                }
                else
                {
                    shell.clear(x, y, z);
                }
            }
        }
        if (part.gate != null)
        {
            final List<int[]> cells = part.sideCells(part.gate);
            final int mid = cells.size() / 2;
            final int[] f = facing(part.gate);
            for (final int[] c : slice(cells, mid - 1, mid + 1))
            {
                for (int y = y0 + 1; y < y0 + part.wallH + 1; y++)
                {
                    shell.clear(c[0], y, c[1]);
                }
                shell.set(c[0], y0, c[1], "foundation", "full");
                apron(shell, c[0] + f[0], y0, c[1] + f[1]);
            }
            final int[] g = cells.get(mid);
            shell.entrances.add(new int[] {g[0] + f[0], y0 + 1, g[1] + f[1]});
        }
        return fp;
    }

    /** Python's list[start:stop] for these indices (negative start counts from the end; both clamped). */
    static <T> List<T> slice(final List<T> list, final int start, final int stop)
    {
        final int n = list.size();
        int a = start < 0 ? Math.max(0, n + start) : Math.min(start, n);
        int b = stop < 0 ? Math.max(0, n + stop) : Math.min(stop, n);
        if (b < a)
        {
            b = a;
        }
        return new ArrayList<>(list.subList(a, b));
    }

    static TreeSet<Long> platform(final GenShell shell, final GenPart part)
    {
        final TreeSet<Long> fp = part.footprint();
        final int hgt = part.storeyH;
        for (final long c : fp)
        {
            for (int y = part.y; y < part.y + hgt; y++)
            {
                shell.set(kx(c), y, kz(c), "foundation", "full");
            }
        }
        final String side = part.door != null ? part.door : "south";
        final List<int[]> cells = part.sideCells(side);
        final int mid = cells.size() / 2;
        final int half = Math.max(1, Math.floorDiv(part.windows, 2));
        final List<int[]> run = slice(cells, Math.max(0, mid - half), mid + half + 1);
        final int[] f = facing(side);
        for (final int[] c : run)
        {
            for (int k = 0; k < hgt; k++)
            {
                final int sx = c[0] + f[0] * (hgt - k);
                final int sz = c[1] + f[1] * (hgt - k);
                for (int y = part.y; y < part.y + k; y++)
                {
                    shell.set(sx, y, sz, "foundation", "full");
                }
                shell.set(sx, part.y + k, sz, "trim", "stairs", opposite(side), "bottom");
            }
        }
        final int[] m = cells.get(mid);
        final int ex = m[0] + f[0] * (hgt + 1);
        final int ez = m[1] + f[1] * (hgt + 1);
        apron(shell, ex, part.y, ez);
        shell.entrances.add(new int[] {ex, part.y + 1, ez});
        return fp;
    }

    static TreeSet<Long> pond(final GenShell shell, final GenPart part)
    {
        final TreeSet<Long> fp = part.footprint();
        final TreeSet<Long> per = part.perimeter(fp);
        for (final long c : fp)
        {
            final int x = kx(c);
            final int z = kz(c);
            if (per.contains(c))
            {
                shell.set(x, part.y, z, "trim", "slab", "bottom");
                if (part.y > 0)
                {
                    shell.set(x, part.y - 1, z, "foundation", "full");
                }
            }
            else
            {
                shell.set(x, part.y, z, "water");
            }
            shell.clear(x, part.y + 1, z);
        }
        return fp;
    }

    /** A doorway through the wall two boxes (or yards) share, in the middle of a straight shared run of 3 or more. */
    static void connect(final GenShell shell, final GenPart a, final GenPart b)
    {
        if (!a.kind.equals(b.kind) || !("box".equals(a.kind) || "yard".equals(a.kind)) || a.y != b.y)
        {
            return;
        }
        final TreeSet<Long> pa = a.perimeter();
        final TreeSet<Long> pb = b.perimeter();
        final List<Long> shared = new ArrayList<>();
        for (final long c : pa)
        {
            if (pb.contains(c) && !a.isCorner(kx(c), kz(c)) && !b.isCorner(kx(c), kz(c)))
            {
                shared.add(c);
            }
        }
        if (shared.size() < 3)
        {
            return;
        }
        final Set<Integer> xs = new TreeSet<>();
        final Set<Integer> zs = new TreeSet<>();
        for (final long c : shared)
        {
            xs.add(kx(c));
            zs.add(kz(c));
        }
        if (xs.size() != 1 && zs.size() != 1)
        {
            return;
        }
        final long c = shared.get(shared.size() / 2);
        final int x = kx(c);
        final int z = kz(c);
        final int y0 = a.y;
        shell.clear(x, y0 + 1, z);
        shell.clear(x, y0 + 2, z);
        shell.set(x, y0, z, "floor", "full");
        shell.doorways.add(new int[] {x, y0 + 1, z});
        for (final String side : SIDE_ORDER)
        {
            final int[] f = facing(side);
            shell.reserve(x + f[0], y0 + 1, z + f[1]);
        }
    }

    private static int rank(final String kind)
    {
        return switch (kind)
        {
            case "platform" -> 0;
            case "yard" -> 1;
            case "pond" -> 2;
            case "box", "round" -> 3;
            default -> throw new GenException("unknown part kind " + kind);
        };
    }

    /** The parts of level <= L, grounds first, then buildings in list order (a stable sort). */
    public static List<GenPart> present(final Collection<GenPart> parts, final int level)
    {
        final List<GenPart> out = new ArrayList<>();
        for (final GenPart p : parts)
        {
            if (p.level <= level)
            {
                out.add(p);
            }
        }
        return out;
    }

    /** The role shell of one level. */
    public static GenShell build(final List<GenPart> parts, final int level)
    {
        final GenShell shell = new GenShell();
        final List<GenPart> present = present(parts, level);
        present.sort(Comparator.comparingInt(p -> rank(p.kind)));
        for (final GenPart p : present)
        {
            switch (p.kind)
            {
                case "box", "round" -> box(shell, p);
                case "yard" -> yard(shell, p);
                case "platform" -> platform(shell, p);
                case "pond" -> pond(shell, p);
                default -> throw new GenException("unknown part kind " + p.kind);
            }
        }
        // Interiors again (a later roof or eave never fills an earlier room), then the doorways.
        for (final GenPart p : present)
        {
            if (!p.isBuilding())
            {
                continue;
            }
            final TreeSet<Long> fp = p.footprint();
            final TreeSet<Long> per = p.perimeter(fp);
            for (final long c : fp)
            {
                if (per.contains(c))
                {
                    continue;
                }
                for (int y = p.y + 1; y < p.top() + 1; y++)
                {
                    final String[] role = shell.get(kx(c), y, kz(c));
                    if (role != null && "roof".equals(role[0]))
                    {
                        shell.clear(kx(c), y, kz(c));
                    }
                }
            }
        }
        for (int i = 0; i < present.size(); i++)
        {
            for (int j = i + 1; j < present.size(); j++)
            {
                connect(shell, present.get(i), present.get(j));
            }
        }
        return shell;
    }

    /** Blocks from roles (step 5) in a model of the level-5 frame {w, h, d}. */
    public static GenModel materialize(final GenShell shell, final GenBlocks.Look look, final int[] frame)
    {
        final GenModel m = new GenModel(frame[0], frame[1], frame[2]);
        for (final Map.Entry<Long, String[]> e : shell.cells.entrySet())
        {
            final String[] role = e.getValue();
            final GenBlock st = switch (role[0])
            {
                case "foundation", "wall", "wall2", "floor" -> look.get(role[0]).full();
                case "frame" -> "log".equals(role[1]) ? look.get("frame").full(role[2]) : look.get("frame").full();
                case "roof", "trim" -> {
                    final GenBlocks.Material mat = look.get(role[0]);
                    if ("stairs".equals(role[1]))
                    {
                        yield mat.stairs(role[2], role[3]);
                    }
                    yield "slab".equals(role[1]) ? mat.slab(role[2]) : mat.full();
                }
                case "window" -> look.window(role[1]);
                case "door" -> look.door(role[1], role[2]);
                case "ladder" -> new GenBlock("minecraft:ladder", "facing", role[1], "waterlogged", "false");
                case "water" -> new GenBlock("minecraft:water", "level", "0");
                default -> throw new GenException("unknown role " + String.join(",", role));
            };
            if (st != null && !st.equals(GenBlock.AIR))
            {
                m.set(GenModel.kx(e.getKey()), GenModel.ky(e.getKey()), GenModel.kz(e.getKey()), st);
            }
        }
        m.entrances.clear();
        m.entrances.addAll(shell.entrances);
        return m;
    }
}
