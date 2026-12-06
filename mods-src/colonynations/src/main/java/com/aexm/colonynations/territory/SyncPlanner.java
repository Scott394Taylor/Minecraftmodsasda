package com.aexm.colonynations.territory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * What the server sends one player of the territory layer (spec 03 section 3.4; design.md section 8.2). Pure, one per
 * player, called once a tick on the server thread.
 * <ul>
 *   <li><b>Palette first.</b> The factions this player may see (the service decides who: their own and the ones they
 *       have met) get indices 1..n. When the list, a colour, a name or the player's dimension changes, a
 *       {@link Palette} message goes out and every region is checked again from scratch (the client drops its regions
 *       when a palette arrives, so indices never mix).</li>
 *   <li><b>Region snapshots, then deltas.</b> A region is encoded with {@link RegionCodec} as this player sees it
 *       ({@link TerritoryView}); it is sent when its code differs from the one sent last, and an empty message
 *       tells the client to forget a region that has nothing left to show or has left the sync radius.</li>
 *   <li><b>What is checked.</b> Regions the engine changed (the service passes them in) come first; a sweep over the
 *       regions within the radius, nearest first, catches the rest (contested flags, a player who moved). After a
 *       full sweep the planner rests {@code restTicks} before the next one, so an idle player costs almost nothing.</li>
 *   <li><b>Budget.</b> At most {@code checks} regions are looked at in a tick, and only while the player's
 *       {@link ByteBudget} has tokens.</li>
 * </ul>
 */
public final class SyncPlanner
{
    /** Bytes counted for a region message besides its code (payload id, dimension, coordinates, length). */
    public static final int REGION_OVERHEAD = 48;

    public sealed interface Msg permits Palette, Region
    {
    }

    /** The factions of the palette, in index order (entry 0 is index 1), for {@code dimension}. */
    public record Palette(String dimension, List<String> factions) implements Msg
    {
    }

    /** One region's code; an empty {@code data} tells the client to forget the region. */
    public record Region(String dimension, int rx, int rz, byte[] data) implements Msg
    {
    }

    private final ByteBudget budget;
    private String dimension;
    private int signature;
    private boolean started;
    private final Map<String, Integer> palette = new HashMap<>();
    private final Map<Long, Integer> sent = new HashMap<>();
    private final ArrayDeque<Long> dirty = new ArrayDeque<>();
    private final Set<Long> dirtySet = new LinkedHashSet<>();
    private ExploredSet explored;
    private final Set<String> unseen = new LinkedHashSet<>();
    private List<Long> sweep = List.of();
    private int cursor;
    private int rest;
    private long regionMessages;
    private long checked;

    public SyncPlanner(final int bytesPerSecond, final int burst)
    {
        this.budget = new ByteBudget(bytesPerSecond, burst);
    }

    /**
     * One tick.
     *
     * @param map       the territory of the player's dimension, or null when it has none
     * @param dim       the player's dimension
     * @param factions  the faction ids this player may see, in a stable order
     * @param signature changes whenever anything the palette carries changes (ids, colours, names, relations)
     * @param crx       the player's region x
     * @param crz       the player's region z
     * @param radius    sync radius in regions (Chebyshev)
     * @param checks    most regions looked at this tick
     * @param restTicks ticks to wait between sweeps
     * @param changed   regions the engine changed since the last tick in this dimension (may be empty)
     */
    public List<Msg> tick(final TerritoryMap map, final String dim, final List<String> factions, final int signature, final int crx, final int crz,
                          final int radius, final int checks, final int restTicks, final Collection<Long> changed)
    {
        budget.tick(1);
        final List<Msg> out = new ArrayList<>();
        if (!started || !Objects.equals(dim, dimension) || signature != this.signature)
        {
            started = true;
            dimension = dim;
            this.signature = signature;
            palette.clear();
            for (int i = 0; i < factions.size() && i < RegionCodec.MAX_PALETTE; i++)
            {
                palette.put(factions.get(i), i + 1);
            }
            sent.clear();
            dirty.clear();
            dirtySet.clear();
            sweep = List.of();
            cursor = 0;
            rest = 0;
            out.add(new Palette(dim, List.copyOf(factions.subList(0, Math.min(factions.size(), RegionCodec.MAX_PALETTE)))));
            return out;
        }
        for (final long rk : changed)
        {
            if (dirtySet.add(rk))
            {
                dirty.add(rk);
            }
        }
        boolean rebuilt = false;
        int left = checks;
        while (left > 0 && budget.canSend())
        {
            final Long next;
            if (!dirty.isEmpty())
            {
                next = dirty.poll();
                dirtySet.remove(next);
            }
            else if (cursor < sweep.size())
            {
                next = sweep.get(cursor++);
            }
            else
            {
                if (rebuilt || rest > 0)
                {
                    if (!rebuilt)
                    {
                        rest--;
                    }
                    break;
                }
                sweep = sweepOrder(map, crx, crz, radius);
                cursor = 0;
                rebuilt = true;
                rest = restTicks;
                if (sweep.isEmpty())
                {
                    break;
                }
                continue;
            }
            left--;
            checked++;
            final Region msg = check(map, next, crx, crz, radius);
            if (msg != null)
            {
                out.add(msg);
                budget.spend(msg.data.length + REGION_OVERHEAD);
                regionMessages++;
            }
        }
        return out;
    }

    /**
     * Visibility mode "explored only" (spec 03 section 3.3): only chunks in {@code set} are shown; null shows every
     * chunk. The service passes the regions the player newly explored as changed, so they are checked at once.
     */
    public void setExplored(final ExploredSet set)
    {
        this.explored = set;
    }

    /**
     * Factions found on chunks the player explored that are not in the palette (only while {@link #setExplored} is
     * set); emptied by the call. The service adds them to the palette, which then goes out again.
     */
    public Set<String> drainUnseen()
    {
        if (unseen.isEmpty())
        {
            return Set.of();
        }
        final Set<String> out = new LinkedHashSet<>(unseen);
        unseen.clear();
        return out;
    }

    /** Counts a palette message's bytes against the budget (the service knows its encoded size). */
    public void spend(final int bytes)
    {
        budget.spend(bytes);
    }

    private Region check(final TerritoryMap map, final long rk, final int crx, final int crz, final int radius)
    {
        final int rx = Grid.x(rk);
        final int rz = Grid.z(rk);
        final boolean inside = Math.max(Math.abs(rx - crx), Math.abs(rz - crz)) <= radius;
        final int[] cells = inside && map != null ? TerritoryView.cells(map, rk, palette, explored, explored == null ? null : unseen) : null;
        if (cells == null)
        {
            return sent.remove(rk) != null ? new Region(dimension, rx, rz, new byte[0]) : null;
        }
        final byte[] code = RegionCodec.encode(cells);
        final int hash = Arrays.hashCode(code);
        final Integer before = sent.put(rk, hash);
        return before != null && before == hash ? null : new Region(dimension, rx, rz, code);
    }

    /** Regions of the map within the radius plus regions sent before (so ones that left get forgotten), nearest first. */
    private List<Long> sweepOrder(final TerritoryMap map, final int crx, final int crz, final int radius)
    {
        final Set<Long> keys = new LinkedHashSet<>(sent.keySet());
        if (map != null)
        {
            for (final long rk : map.regionKeys())
            {
                if (Math.max(Math.abs(Grid.x(rk) - crx), Math.abs(Grid.z(rk) - crz)) <= radius)
                {
                    keys.add(rk);
                }
            }
        }
        final List<Long> list = new ArrayList<>(keys);
        list.sort(Comparator.comparingInt((Long rk) -> Math.max(Math.abs(Grid.x(rk) - crx), Math.abs(Grid.z(rk) - crz))).thenComparingLong(rk -> rk));
        return list;
    }

    public long sentBytes()
    {
        return budget.sent();
    }

    public long regionMessages()
    {
        return regionMessages;
    }

    public long checked()
    {
        return checked;
    }

    /** Regions the client holds right now, as far as this planner knows. */
    public int regionsHeld()
    {
        return sent.size();
    }

    /** The palette index of a faction for this player, or 0. */
    public int index(final String faction)
    {
        return palette.getOrDefault(faction, 0);
    }
}
