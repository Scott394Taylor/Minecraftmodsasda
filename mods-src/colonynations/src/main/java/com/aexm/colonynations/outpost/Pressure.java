package com.aexm.colonynations.outpost;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Outposts Phase 3b (docs/outposts/design.md 10.2): how many of faction B's standing outposts press on faction A.
 * <pre>
 *   outpostsNear(B, A) = B's standing outposts within pressureChunks (16) of a chunk A owns
 *                        (territory off: within effects.fallbackChunks (30) chunks of one of A's settlements)
 * </pre>
 * The number fills the outposts term of spec 04's offense ({@code ThreatDay.pair}) and of the border proximity
 * ({@code TerritoryAdjacency.view}). One table per day: each outpost scans the chunks within the radius once (a circle,
 * about 800 owner lookups at 16 chunks), so a threat pair costs two map lookups. Pure: the territory owners come from the
 * server through {@link #owners}.
 */
public final class Pressure
{
    /** Owner of a chunk in a dimension (the territory module's map), or null when unowned or unknown. */
    @FunctionalInterface
    public interface Owners
    {
        String at(String dimension, int chunkX, int chunkZ);
    }

    /** Set by the server while the territory module runs; null = the settlement-distance fallback. */
    public static volatile Owners owners;

    private static long tableDay = Long.MIN_VALUE;
    private static int tableOutposts = -1;
    private static boolean tableTerritory;
    private static Map<String, Map<String, Integer>> table = new HashMap<>();

    private Pressure()
    {
    }

    /** Forgets the table and the owners (server stop, tests). */
    public static synchronized void clear()
    {
        owners = null;
        tableDay = Long.MIN_VALUE;
        tableOutposts = -1;
        table = new HashMap<>();
    }

    /** Recomputes on the next call (an outpost was founded or lost, or borders moved at dawn). */
    public static synchronized void invalidate()
    {
        tableDay = Long.MIN_VALUE;
    }

    /** B's ({@code source}) outposts near A ({@code target}); 0 while the module is off. */
    public static synchronized int near(final WorldState state, final Content content, final String source, final String target)
    {
        if (!Outposts.settings.enabled() || state == null || source == null || target == null || source.equals(target))
        {
            return 0;
        }
        final Owners o = owners;
        if (tableDay != state.day || tableOutposts != state.outposts.size() || tableTerritory != (o != null))
        {
            table = compute(state, content, o, Outposts.settings.pressureChunks());
            tableDay = state.day;
            tableOutposts = state.outposts.size();
            tableTerritory = o != null;
        }
        final Map<String, Integer> row = table.get(source);
        return row == null ? 0 : row.getOrDefault(target, 0);
    }

    /** The whole table: owner faction -> pressed faction -> outposts. */
    public static Map<String, Map<String, Integer>> compute(final WorldState state, final Content content, final Owners owners, final int radius)
    {
        final Map<String, Map<String, Integer>> out = new HashMap<>();
        final double fallback = content == null ? 30 : content.outpostRules().effects.fallbackChunks;
        for (final Settlement s : state.settlements.values())
        {
            if (!Outposts.isOutpost(s) || s.state == SettlementState.RUIN || s.nation == null)
            {
                continue;
            }
            final Nation n = state.nation(s.nation);
            if (n == null || n.ended())
            {
                continue;
            }
            final Set<String> pressed = owners != null ? owned(owners, s, radius) : settled(state, s, fallback);
            pressed.remove(s.nation);
            for (final String t : pressed)
            {
                out.computeIfAbsent(s.nation, k -> new HashMap<>()).merge(t, 1, Integer::sum);
            }
        }
        return out;
    }

    /** Factions owning a chunk within {@code radius} chunks (Euclidean, centre chunk included) of the outpost's chunk. */
    static Set<String> owned(final Owners owners, final Settlement s, final int radius)
    {
        final Set<String> out = new HashSet<>();
        final int cx = s.x >> 4;
        final int cz = s.z >> 4;
        final int r2 = radius * radius;
        for (int dx = -radius; dx <= radius; dx++)
        {
            for (int dz = -radius; dz <= radius; dz++)
            {
                if (dx * dx + dz * dz > r2)
                {
                    continue;
                }
                final String owner = owners.at(s.dimension, cx + dx, cz + dz);
                if (owner != null)
                {
                    out.add(owner);
                }
            }
        }
        return out;
    }

    /** Factions with a standing settlement in the same dimension within {@code chunks} chunks of the outpost. */
    static Set<String> settled(final WorldState state, final Settlement o, final double chunks)
    {
        final Set<String> out = new HashSet<>();
        final double blocks = chunks * 16;
        for (final Settlement s : state.settlements.values())
        {
            if (s == o || s.nation == null || s.state == SettlementState.RUIN || s.dimension == null || !s.dimension.equals(o.dimension))
            {
                continue;
            }
            if (Math.hypot(s.x - o.x, s.z - o.z) <= blocks)
            {
                out.add(s.nation);
            }
        }
        return out;
    }
}
