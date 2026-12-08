package com.aexm.colonynations.capital.gen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Capitals Phase 7 (design 15.21): one part of a building, the Java port of {@code Part} in
 * {@code tools/capitalgen/grammar.py}. Parts come from {@code capitalgen/forms.json} (written by gen_capitals.py from
 * archetypes.py), with {@code eaves} as the Python constructor settled it. Footprint cells are column keys
 * {@link GenModel#key(int, int, int)} with y = 0; a {@link TreeSet} of them iterates in Python's sorted (x, z) order.
 */
public final class GenPart
{
    public final String name;
    public final int level;
    public final String kind;
    public int x;
    public int z;
    public final int w;
    public final int d;
    public final int y;
    public final int storeys;
    public final int storeyH;
    public final String roof;
    public final String door;
    public final int windows;
    public final String arcade;
    public final String pattern;
    public final boolean living;
    public final boolean jamb;
    public final boolean eaves;
    public final double domeRatio;
    public final boolean colonnade;
    public final boolean crest;
    public final String gate;
    public final int wallH;
    public final boolean items;
    public final boolean well;

    private GenPart(final JsonObject o)
    {
        name = o.get("name").getAsString();
        level = o.get("level").getAsInt();
        kind = o.get("kind").getAsString();
        x = o.get("x").getAsInt();
        z = o.get("z").getAsInt();
        w = o.get("w").getAsInt();
        d = o.get("d").getAsInt();
        y = o.get("y").getAsInt();
        storeys = o.get("storeys").getAsInt();
        storeyH = o.get("storey_h").getAsInt();
        roof = str(o.get("roof"));
        door = str(o.get("door"));
        windows = o.get("windows").isJsonNull() ? 0 : o.get("windows").getAsInt();
        arcade = str(o.get("arcade"));
        pattern = str(o.get("pattern"));
        living = o.get("living").getAsBoolean();
        jamb = o.get("jamb").getAsBoolean();
        eaves = o.get("eaves").getAsBoolean();
        domeRatio = o.get("dome_ratio").getAsDouble();
        colonnade = o.get("colonnade").getAsBoolean();
        crest = o.get("crest").getAsBoolean();
        gate = str(o.get("gate"));
        wallH = o.get("wall_h").getAsInt();
        items = o.get("items").getAsBoolean();
        well = o.get("well").getAsBoolean();
    }

    private static String str(final JsonElement e)
    {
        return e == null || e.isJsonNull() ? null : e.getAsString();
    }

    /** Fresh parts of a form (each attempt shifts its own copies into the frame). */
    public static List<GenPart> of(final Iterable<JsonElement> parts)
    {
        final List<GenPart> out = new ArrayList<>();
        for (final JsonElement e : parts)
        {
            out.add(new GenPart(e.getAsJsonObject()));
        }
        return out;
    }

    public boolean isBuilding()
    {
        return "box".equals(kind) || "round".equals(kind);
    }

    // ------------------------------------------------------------------------------------------------ geometry

    public static long col(final int x, final int z)
    {
        return GenModel.key(x, 0, z);
    }

    public TreeSet<Long> footprint()
    {
        final TreeSet<Long> out = new TreeSet<>();
        if ("round".equals(kind))
        {
            final double r = (w - 1) / 2.0;
            final double cx = x + r;
            final double cz = z + r;
            for (int i = x; i < x + w; i++)
            {
                for (int k = z; k < z + d; k++)
                {
                    final double dx = i - cx;
                    final double dz = k - cz;
                    if (dx * dx + dz * dz <= r * r + r)
                    {
                        out.add(col(i, k));
                    }
                }
            }
            return out;
        }
        for (int i = x; i < x + w; i++)
        {
            for (int k = z; k < z + d; k++)
            {
                out.add(col(i, k));
            }
        }
        return out;
    }

    public TreeSet<Long> perimeter(final Set<Long> fp)
    {
        final TreeSet<Long> out = new TreeSet<>();
        for (final long c : fp)
        {
            final int cx = GenModel.kx(c);
            final int cz = GenModel.kz(c);
            for (final String side : GenGrammar.SIDE_ORDER)
            {
                final int[] s = GenGrammar.facing(side);
                if (!fp.contains(col(cx + s[0], cz + s[1])))
                {
                    out.add(c);
                    break;
                }
            }
        }
        return out;
    }

    public TreeSet<Long> perimeter()
    {
        return perimeter(footprint());
    }

    /** The y of the last wall course. */
    public int top()
    {
        if ("yard".equals(kind) || "pond".equals(kind))
        {
            return y + wallH;
        }
        if ("platform".equals(kind))
        {
            return y + storeyH - 1;
        }
        return y + storeys * storeyH - 1;
    }

    /** Perimeter cells on one side, in order along it (corners excluded), as {x, z}. */
    public List<int[]> sideCells(final String side)
    {
        final int x0 = x;
        final int x1 = x + w - 1;
        final int z0 = z;
        final int z1 = z + d - 1;
        final List<int[]> out = new ArrayList<>();
        switch (side)
        {
            case "north" -> {
                for (int i = x0 + 1; i < x1; i++)
                {
                    out.add(new int[] {i, z0});
                }
            }
            case "south" -> {
                for (int i = x0 + 1; i < x1; i++)
                {
                    out.add(new int[] {i, z1});
                }
            }
            case "west" -> {
                for (int k = z0 + 1; k < z1; k++)
                {
                    out.add(new int[] {x0, k});
                }
            }
            default -> {
                for (int k = z0 + 1; k < z1; k++)
                {
                    out.add(new int[] {x1, k});
                }
            }
        }
        return out;
    }

    /** {x, z} of the main door in the perimeter, or null. */
    public int[] doorCell()
    {
        if (door == null)
        {
            return null;
        }
        if ("round".equals(kind))
        {
            final int r = Math.floorDiv(w - 1, 2);
            final int[] s = GenGrammar.facing(door);
            return new int[] {x + r + s[0] * r, z + r + s[1] * r};
        }
        final List<int[]> cells = sideCells(door);
        return cells.get(cells.size() / 2);
    }

    public boolean isCorner(final int cx, final int cz)
    {
        return !"round".equals(kind) && (cx == x || cx == x + w - 1) && (cz == z || cz == z + d - 1);
    }
}
