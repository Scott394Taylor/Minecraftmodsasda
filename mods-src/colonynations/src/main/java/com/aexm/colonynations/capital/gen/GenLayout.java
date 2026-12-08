package com.aexm.colonynations.capital.gen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Capitals Phase 7 (design 15.21): what goes inside, the Java port of {@code tools/capitalgen/layout.py} (design 8.2
 * step 4, 8.3; rules in design 15.6). Places the hut block, work blocks, racks and beds of a level, keeping earlier
 * levels' items where they were (V6), then adds lights until every walkable cell under a roof is lit (V3).
 */
public final class GenLayout
{
    private static final int NEAR = 4;
    private static final String[] NOT_A_WALL = {"door", "pane", "glass", "ladder", "torch", "lantern", "bed", "rack", "lectern", "blockhut", "slab",
        "stairs"};

    private GenLayout()
    {
    }

    /** One placed item: its cells (in insertion order) and the free cell in front of it. */
    public record Placed(String kind, LinkedHashMap<Long, GenBlock> cells, int[] front)
    {
    }

    /** What one hut needs per level (forms.json "huts"). */
    public record HutSpec(String hut, int[] workers, String[] work, int[] beds, int[] racks, int[][] plots, int[] budget, String bed, boolean core)
    {
        public String hutBlock()
        {
            return "colonynations:blockhut" + folder();
        }

        public String folder()
        {
            return hut.replace("_", "");
        }

        public String schematic()
        {
            return "cn_" + hut;
        }

        /** {block name: how many} of the work blocks at a level. */
        public Map<String, Integer> workBlocks(final int level)
        {
            final Map<String, Integer> out = new TreeMap<>();
            for (int i = 0; i < workers[level - 1]; i++)
            {
                out.merge(work[i], 1, Integer::sum);
            }
            return out;
        }
    }

    static <T> List<T> shuffle(final List<T> items, final GenRandom r)
    {
        final List<T> out = new ArrayList<>(items);
        for (int i = out.size() - 1; i > 0; i--)
        {
            final int j = r.nextInt(i + 1);
            final T t = out.get(i);
            out.set(i, out.get(j));
            out.set(j, t);
        }
        return out;
    }

    /** {pos, facing, front} of the hut in the main part: pos and front as {x, y, z}, facing a side. */
    static Object[] hutPlace(final GenPart main)
    {
        final String side = main.arcade == null ? main.door : main.arcade;
        final int[] f = GenGrammar.facing(side);
        final int[] door;
        if (main.arcade != null)
        {
            final List<int[]> cells = main.sideCells(main.arcade);
            final int[] m = cells.get(cells.size() / 2);
            door = new int[] {m[0] - f[0] * 3, m[1] - f[1] * 3};
        }
        else
        {
            door = main.doorCell();
        }
        final boolean ns = "north".equals(side) || "south".equals(side);
        final int px = ns ? 1 : 0;
        final int pz = ns ? 0 : 1;
        final int hx = door[0] - f[0] * 2 + px;
        final int hz = door[1] - f[1] * 2 + pz;
        return new Object[] {new int[] {hx, main.y + 1, hz}, side, new int[] {hx + f[0], main.y + 1, hz + f[1]}};
    }

    private record Slot(GenPart part, int[] cell, String side)
    {
    }

    private static List<Slot> slots(final GenShell shell, final List<GenPart> present, final Set<Long> taken)
    {
        final List<Slot> out = new ArrayList<>();
        for (final GenShell.Room room : shell.rooms)
        {
            if (!room.part().items || !containsSame(present, room.part()))
            {
                continue;
            }
            final Set<Long> per = room.part().perimeter();
            final int gy = room.groundY();
            for (final long c : room.cells())
            {
                final int x = GenModel.kx(c);
                final int z = GenModel.kz(c);
                final long k = GenModel.key(x, gy, z);
                if (shell.reserved.contains(k) || taken.contains(k))
                {
                    continue;
                }
                for (final String side : GenGrammar.SIDE_ORDER)
                {
                    final int[] f = GenGrammar.facing(side);
                    if (per.contains(GenPart.col(x - f[0], z - f[1])))
                    {
                        out.add(new Slot(room.part(), new int[] {x, gy, z}, side));
                        break;
                    }
                }
            }
        }
        return out;
    }

    private static boolean containsSame(final List<GenPart> list, final GenPart p)
    {
        for (final GenPart q : list)
        {
            if (q == p)
            {
                return true;
            }
        }
        return false;
    }

    private static boolean free(final GenModel m, final int[] cell, final Set<Long> taken)
    {
        return GenBlock.isAir(m.get(cell)) && !taken.contains(GenModel.key(cell)) && m.walkable(cell);
    }

    static GenBlock workState(final String name, final String facing)
    {
        return switch (name)
        {
            case "minecraft:lectern" -> new GenBlock(name, "facing", facing, "has_book", "false", "powered", "false");
            case "minecraft:barrel" -> new GenBlock(name, "facing", "up", "open", "false");
            case "minecraft:smoker", "minecraft:blast_furnace" -> new GenBlock(name, "facing", facing, "lit", "false");
            case "minecraft:composter" -> new GenBlock(name, "level", "0");
            case "minecraft:target" -> new GenBlock(name, "power", "0");
            case "minecraft:cauldron", "minecraft:smithing_table", "minecraft:cartography_table", "minecraft:crafting_table" -> new GenBlock(name);
            default -> new GenBlock(name, "facing", facing);
        };
    }

    /** Puts earlier items back, then adds this level's; returns every placed item (throws {@link GenException}). */
    public static List<Placed> placeItems(final GenModel m, final GenShell shell, final HutSpec hut, final String rack, final int level,
                                          final List<GenPart> present, final GenPart main, final List<Placed> earlier, final GenRandom r)
    {
        final List<Placed> placed = new ArrayList<>(earlier);
        final Set<Long> taken = new HashSet<>();
        for (final Placed p : placed)
        {
            for (final Map.Entry<Long, GenBlock> e : p.cells().entrySet())
            {
                final int[] c = cell(e.getKey());
                if (!GenBlock.isAir(m.get(c)))
                {
                    throw new GenException("item cell " + GenModel.cell(c) + " of an earlier level is taken at level " + level);
                }
                m.set(c, e.getValue());
                taken.add(e.getKey());
            }
            taken.add(GenModel.key(p.front()));
        }
        boolean hasHut = false;
        for (final Placed p : placed)
        {
            hasHut |= "hut".equals(p.kind());
        }
        if (!hasHut)
        {
            final Object[] hp = hutPlace(main);
            final int[] pos = (int[]) hp[0];
            final int[] front = (int[]) hp[2];
            final GenBlock st = new GenBlock(hut.hutBlock(), "facing", (String) hp[1]);
            if (!GenBlock.isAir(m.get(pos)) || !m.walkable(front))
            {
                throw new GenException("hut spot " + GenModel.cell(pos) + " not free");
            }
            m.set(pos, st);
            final LinkedHashMap<Long, GenBlock> cells = new LinkedHashMap<>();
            cells.put(GenModel.key(pos), st);
            placed.add(new Placed("hut", cells, front));
            taken.add(GenModel.key(pos));
            taken.add(GenModel.key(front));
        }
        final int i = level - 1;
        final String[] kinds = {"work", "rack", "bed"};
        final int[] want = {hut.workers()[i], hut.racks()[i], hut.beds()[i]};
        final List<GenPart> order = new ArrayList<>(present);
        order.sort(Comparator.comparingInt(p -> -p.level));
        for (int ki = 0; ki < kinds.length; ki++)
        {
            final String kind = kinds[ki];
            int have = 0;
            for (final Placed p : placed)
            {
                have += kind.equals(p.kind()) ? 1 : 0;
            }
            int need = want[ki] - have;
            if (need <= 0)
            {
                continue;
            }
            final List<Slot> slots = slots(shell, present, taken);
            // groups keyed (first ? 0 : 1, rank), each shuffled by the level's numbers, in key order
            final TreeMap<Long, List<Slot>> groups = new TreeMap<>();
            for (int rank = 0; rank < order.size(); rank++)
            {
                final GenPart part = order.get(rank);
                final boolean first = "bed".equals(kind) && part.living;
                for (final Slot s : slots)
                {
                    if (s.part() == part)
                    {
                        groups.computeIfAbsent((first ? 0L : 1L) * 1_000_000L + rank, k -> new ArrayList<>()).add(s);
                    }
                }
            }
            final List<Slot> candidates = new ArrayList<>();
            for (final List<Slot> g : groups.values())
            {
                candidates.addAll(shuffle(g, r));
            }
            for (final Slot s : candidates)
            {
                if (need <= 0)
                {
                    break;
                }
                final int[] f = GenGrammar.facing(s.side());
                final int[] cell = s.cell();
                if (taken.contains(GenModel.key(cell)))
                {
                    continue;
                }
                final int x = cell[0];
                final int y = cell[1];
                final int z = cell[2];
                final LinkedHashMap<Long, GenBlock> cells = new LinkedHashMap<>();
                final int[] front;
                if ("bed".equals(kind))
                {
                    final int[] foot = {x + f[0], y, z + f[1]};
                    front = new int[] {x + 2 * f[0], y, z + 2 * f[1]};
                    if (shell.reserved.contains(GenModel.key(foot)) || !free(m, foot, taken) || !free(m, front, Set.of()))
                    {
                        continue;
                    }
                    if (!free(m, cell, taken))
                    {
                        continue;
                    }
                    final String facing = GenGrammar.opposite(s.side());
                    cells.put(GenModel.key(cell), new GenBlock(hut.bed(), "facing", facing, "occupied", "false", "part", "head"));
                    cells.put(GenModel.key(foot), new GenBlock(hut.bed(), "facing", facing, "occupied", "false", "part", "foot"));
                }
                else
                {
                    front = new int[] {x + f[0], y, z + f[1]};
                    if (!free(m, cell, taken) || !free(m, front, Set.of()))
                    {
                        continue;
                    }
                    final GenBlock st;
                    if ("work".equals(kind))
                    {
                        int works = 0;
                        for (final Placed q : placed)
                        {
                            works += "work".equals(q.kind()) ? 1 : 0;
                        }
                        st = workState(hut.work()[works], s.side());
                    }
                    else
                    {
                        st = new GenBlock(rack, "facing", s.side(), "variant", "blockrackemptysingle");
                    }
                    cells.put(GenModel.key(cell), st);
                }
                for (final Map.Entry<Long, GenBlock> e : cells.entrySet())
                {
                    m.set(cell(e.getKey()), e.getValue());
                }
                final List<int[]> fronts = new ArrayList<>();
                for (final Placed p : placed)
                {
                    fronts.add(p.front());
                }
                fronts.add(front);
                final Set<Long> reach = m.reachable(m.entrances);
                boolean all = true;
                for (final int[] fr : fronts)
                {
                    all &= reach.contains(GenModel.key(fr));
                }
                if (all)
                {
                    placed.add(new Placed(kind, cells, front));
                    taken.addAll(cells.keySet());
                    taken.add(GenModel.key(front));
                    need--;
                }
                else
                {
                    for (final long c : cells.keySet())
                    {
                        m.set(cell(c), GenBlock.AIR);
                    }
                }
            }
            if (need > 0)
            {
                throw new GenException("level " + level + ": no room for " + need + " more " + kind);
            }
        }
        m.workPoints.clear();
        m.racks.clear();
        m.beds.clear();
        for (final Placed p : placed)
        {
            switch (p.kind())
            {
                case "hut", "work" -> m.workPoints.add(p.front());
                case "rack" -> m.racks.add(p.front());
                case "bed" -> m.beds.add(p.front());
                default -> {
                }
            }
        }
        return placed;
    }

    private static int[] cell(final long k)
    {
        return new int[] {GenModel.kx(k), GenModel.ky(k), GenModel.kz(k)};
    }

    /** {k, spot, facing} of the nearest air cell at head height next to a solid wall, or null. */
    private static Object[] wallSpot(final GenModel m, final int[] c)
    {
        final int reach = 6;
        Object[] best = null;
        for (final String side : GenGrammar.SIDE_ORDER)
        {
            final int[] f = GenGrammar.facing(side);
            for (int k = 0; k <= reach; k++)
            {
                final int[] q = {c[0] + f[0] * k, c[1] + 1, c[2] + f[1] * k};
                if (!m.inside(q[0], q[1], q[2]) || !GenBlock.isAir(m.get(q)))
                {
                    break;
                }
                final GenBlock b = m.get(q[0] + f[0], q[1], q[2] + f[1]);
                if (b != null && !GenBlock.isAir(b) && !GenModel.containsAny(b.name, NOT_A_WALL))
                {
                    if (best == null || k < (int) best[0])
                    {
                        best = new Object[] {k, q, GenGrammar.opposite(side)};
                    }
                    break;
                }
            }
        }
        return best;
    }

    private static int[] ceilingSpot(final GenModel m, final int[] c)
    {
        for (int yy = c[1] + 2; yy < m.h; yy++)
        {
            final GenBlock st = m.get(c[0], yy, c[2]);
            if (!GenBlock.isAir(st))
            {
                if (yy - 1 >= c[1] + 2 && !st.name.contains("slab") && !st.name.contains("stairs") && !st.name.contains("pane"))
                {
                    return new int[] {c[0], yy - 1, c[2]};
                }
                return null;
            }
        }
        return null;
    }

    private static int dist(final int[] a, final int[] b)
    {
        return Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]);
    }

    /** {cell, light} for a light serving cell c, or null. */
    private static Object[] spot(final GenModel m, final GenBlocks.Look look, final int[] c)
    {
        if (look.torchLike())
        {
            final Object[] ws = wallSpot(m, c);
            if (ws != null)
            {
                return new Object[] {ws[1], look.wallLight((String) ws[2])};
            }
        }
        final int[] cs = ceilingSpot(m, c);
        if (cs != null)
        {
            return new Object[] {cs, look.hangingLight()};
        }
        final Object[] ws = wallSpot(m, c);
        if (ws != null)
        {
            return new Object[] {ws[1], look.wallLight((String) ws[2])};
        }
        return null;
    }

    private static final Comparator<int[]> YZX = Comparator.<int[]>comparingInt(c -> c[1]).thenComparingInt(c -> c[2]).thenComparingInt(c -> c[0]);

    /** Adds lights until V3 holds; returns how many were added. */
    public static int lightUp(final GenModel m, final GenBlocks.Look look)
    {
        final int limit = 400;
        final List<int[]> interior = m.interiorCells();
        int added = 0;
        final Set<Long> tried = new HashSet<>();
        while (true)
        {
            final Map<Long, Integer> light = m.blockLight();
            final List<int[]> dark = new ArrayList<>();
            for (final int[] c : interior)
            {
                if (light.getOrDefault(GenModel.key(c), 0) < GenModel.LIGHT_TARGET && !tried.contains(GenModel.key(c)))
                {
                    dark.add(c);
                }
            }
            dark.sort(YZX);
            if (dark.isEmpty())
            {
                int left = 0;
                int[] first = null;
                for (final int[] c : interior)
                {
                    if (light.getOrDefault(GenModel.key(c), 0) < GenModel.LIGHT_TARGET)
                    {
                        left++;
                        if (first == null)
                        {
                            first = c;
                        }
                    }
                }
                if (left > 0)
                {
                    throw new GenException(left + " interior cells stay dark, first " + GenModel.cell(first));
                }
                return added;
            }
            final int[] c = dark.get(0);
            Object[] spot = spot(m, look, c);
            if (spot == null)
            {
                final List<int[]> near = new ArrayList<>();
                for (final int[] q : interior)
                {
                    if (!(q[0] == c[0] && q[1] == c[1] && q[2] == c[2]) && dist(q, c) <= NEAR)
                    {
                        near.add(q);
                    }
                }
                near.sort(Comparator.<int[]>comparingInt(q -> dist(q, c)).thenComparing(YZX));
                for (final int[] q : near)
                {
                    spot = spot(m, look, q);
                    if (spot != null)
                    {
                        break;
                    }
                }
            }
            if (spot == null)
            {
                tried.add(GenModel.key(c));
                continue;
            }
            m.set((int[]) spot[0], (GenBlock) spot[1]);
            added++;
            if (added > limit)
            {
                throw new GenException("too many lights");
            }
        }
    }
}
