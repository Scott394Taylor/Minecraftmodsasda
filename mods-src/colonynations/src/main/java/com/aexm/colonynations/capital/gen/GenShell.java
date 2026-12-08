package com.aexm.colonynations.capital.gen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Capitals Phase 7 (design 15.21): the role cells of one level in the level-5 frame, the Java port of {@code Shell} in
 * {@code tools/capitalgen/grammar.py}. A role is a string array such as {"roof", "stairs", "north", "bottom"}.
 */
public final class GenShell
{
    /** One room for item slots: its part, ground y and interior column keys. */
    public record Room(GenPart part, int groundY, TreeSet<Long> cells)
    {
    }

    public final Map<Long, String[]> cells = new LinkedHashMap<>();
    /** Column keys ({@link GenPart#col}) that belong to the building. */
    public final Set<Long> columns = new HashSet<>();
    public final List<int[]> entrances = new ArrayList<>();
    public final Set<Long> reserved = new HashSet<>();
    public final List<Room> rooms = new ArrayList<>();
    public final List<int[]> doorways = new ArrayList<>();

    public void set(final int x, final int y, final int z, final String... role)
    {
        cells.put(GenModel.key(x, y, z), role);
        columns.add(GenPart.col(x, z));
    }

    public void clear(final int x, final int y, final int z)
    {
        cells.remove(GenModel.key(x, y, z));
        columns.add(GenPart.col(x, z));
    }

    public String[] get(final int x, final int y, final int z)
    {
        return cells.get(GenModel.key(x, y, z));
    }

    public void reserve(final int x, final int y, final int z)
    {
        reserved.add(GenModel.key(x, y, z));
    }
}
