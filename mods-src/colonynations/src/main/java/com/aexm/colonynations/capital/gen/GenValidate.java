package com.aexm.colonynations.capital.gen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * Capitals Phase 7 (design 15.21): checks V1 to V7 of a generated building (design 8.4), the Java port of
 * {@code tools/capitalgen/validate.py}. Each returns its failures; an attempt with any failure is rejected.
 */
public final class GenValidate
{
    private GenValidate()
    {
    }

    public static List<String> v1Floating(final GenModel m)
    {
        final List<String> out = new ArrayList<>();
        for (final long p : m.floating())
        {
            out.add("V1 floating block at " + GenModel.cell(p));
        }
        return out;
    }

    public static List<String> v2Required(final GenModel m, final String hutBlock, final String rack, final int racks, final int beds,
                                          final Map<String, Integer> work)
    {
        final List<String> out = new ArrayList<>();
        final List<Long> huts = new ArrayList<>();
        int rackCount = 0;
        int bedCount = 0;
        final Map<String, Integer> have = new TreeMap<>();
        for (final Map.Entry<Long, GenBlock> e : m.blocks.entrySet())
        {
            final GenBlock st = e.getValue();
            if (st.name.equals(hutBlock))
            {
                huts.add(e.getKey());
            }
            if (st.name.equals(rack))
            {
                rackCount++;
            }
            if (st.name.endsWith("_bed") && "head".equals(st.prop("part")))
            {
                bedCount++;
            }
            if (work.containsKey(st.name))
            {
                have.merge(st.name, 1, Integer::sum);
            }
        }
        if (huts.size() != 1)
        {
            out.add("V2 " + huts.size() + " hut blocks, want 1");
        }
        else if (m.anchor == null || huts.get(0) != GenModel.key(m.anchor))
        {
            out.add("V2 hut at " + GenModel.cell(huts.get(0)) + ", anchor " + GenModel.cell(m.anchor));
        }
        if (rackCount < racks)
        {
            out.add("V2 " + rackCount + " racks, want " + racks);
        }
        if (bedCount < beds)
        {
            out.add("V2 " + bedCount + " beds, want " + beds);
        }
        for (final Map.Entry<String, Integer> e : work.entrySet())
        {
            final int n = have.getOrDefault(e.getKey(), 0);
            if (n < e.getValue())
            {
                out.add("V2 " + n + " " + e.getKey() + ", want " + e.getValue());
            }
        }
        return out;
    }

    public static List<String> v3Light(final GenModel m)
    {
        final Map<Long, Integer> light = m.blockLight();
        final List<String> out = new ArrayList<>();
        int dark = 0;
        for (final int[] c : m.interiorCells())
        {
            if (light.getOrDefault(GenModel.key(c), 0) < GenModel.LIGHT_TARGET)
            {
                if (dark < 20)
                {
                    out.add("V3 dark interior cell " + GenModel.cell(c));
                }
                dark++;
            }
        }
        if (dark > 20)
        {
            out.add("V3 ... " + (dark - 20) + " more");
        }
        return out;
    }

    public static List<String> v4Paths(final GenModel m)
    {
        final var reach = m.reachable(m.entrances);
        final List<String> out = new ArrayList<>();
        if (reach.isEmpty())
        {
            out.add("V4 no walkable entrance");
            return out;
        }
        check(out, "work point", m.workPoints, reach);
        check(out, "rack front", m.racks, reach);
        check(out, "bed side", m.beds, reach);
        return out;
    }

    private static void check(final List<String> out, final String kind, final List<int[]> cells, final java.util.Set<Long> reach)
    {
        for (final int[] c : cells)
        {
            if (!reach.contains(GenModel.key(c)))
            {
                out.add("V4 " + kind + " " + GenModel.cell(c) + " not reached from an entrance");
            }
        }
    }

    /** plot = {long side, short side, height}; the model's longer ground side is compared with the long side. */
    public static List<String> v5Footprint(final GenModel m, final int[] plot)
    {
        final List<String> out = new ArrayList<>();
        final int ml = Math.max(m.w, m.d);
        final int ms = Math.min(m.w, m.d);
        if (ml > plot[0] || ms > plot[1] || m.h > plot[2])
        {
            out.add("V5 size " + m.w + "x" + m.h + "x" + m.d + " exceeds the plot " + plot[0] + "x" + plot[1] + ", height " + plot[2]);
        }
        if (m.anchor == null || !m.inside(m.anchor[0], m.anchor[1], m.anchor[2]))
        {
            out.add("V5 anchor " + GenModel.cell(m.anchor) + " outside the model");
        }
        return out;
    }

    /** Level L+1 contains level L: every required block of L at the same position from the anchor. */
    public static List<String> v6Upgrade(final GenModel lower, final GenModel upper, final Predicate<GenBlock> required)
    {
        final List<String> out = new ArrayList<>();
        if (lower.anchor == null || upper.anchor == null)
        {
            out.add("V6 missing anchor");
            return out;
        }
        final int ox = upper.anchor[0] - lower.anchor[0];
        final int oy = upper.anchor[1] - lower.anchor[1];
        final int oz = upper.anchor[2] - lower.anchor[2];
        for (final Map.Entry<Long, GenBlock> e : new TreeMap<>(lower.blocks).entrySet())
        {
            if (!required.test(e.getValue()))
            {
                continue;
            }
            final int x = GenModel.kx(e.getKey()) + ox;
            final int y = GenModel.ky(e.getKey()) + oy;
            final int z = GenModel.kz(e.getKey()) + oz;
            if (!e.getValue().equals(upper.get(x, y, z)))
            {
                out.add("V6 required " + e.getValue().name + " at " + GenModel.cell(e.getKey()) + " of level L is not at (" + x + ", " + y + ", " + z
                    + ") of level L+1");
            }
        }
        return out;
    }

    /** Every block costs 1 (design 8.4 V7). */
    public static List<String> v7Cost(final GenModel m, final int budget)
    {
        final int total = m.blocks.size();
        return total <= budget ? List.of() : List.of("V7 cost " + total + " over budget " + budget);
    }
}
