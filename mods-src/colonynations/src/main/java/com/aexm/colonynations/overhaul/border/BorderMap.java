package com.aexm.colonynations.overhaul.border;

import com.aexm.colonynations.territory.Grid;
import com.aexm.colonynations.territory.TerritoryEngine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The culture borders of one dimension (spec 10 section 2; docs/overhaul/design.md sections 2.1, 2.2 and 15): which
 * settlement holds each chunk, the first claim, colony claims forced in, growth by culture inside the held region, and
 * the migration of 03's owners. It is the {@link TerritoryEngine.OwnerSource} the territory engine writes its owner map
 * from, so every reader of 03's {@code ownerAt} keeps working. Pure: regions and terrain come through
 * {@link Regions} and {@link Land}; the server calls {@link #update} for one settlement at a time, within its budget.
 */
public final class BorderMap implements TerritoryEngine.OwnerSource
{
    /** The dimension's regions, as far as they are generated. */
    public interface Regions
    {
        /** The cell holding the chunk is generated (its region, or its lack of one, is known). */
        boolean generated(int chunkX, int chunkZ);

        /** Id of the region holding the chunk; null for no region (or a cell not generated). */
        String regionAt(int chunkX, int chunkZ);

        /** Asks for the cell holding the chunk to be generated (a chunk looked at in a cell not generated yet). */
        default void need(final int chunkX, final int chunkZ)
        {
        }
    }

    /** Terrain of a chunk for the growth score: its resource value R and its cost share K (design 2.2), each 0..1. */
    public interface Land
    {
        double resource(int chunkX, int chunkZ);

        double cost(int chunkX, int chunkZ);
    }

    /**
     * A standing settlement of the dimension as the server sees it today: id, faction, centre chunk, outpost, the id of
     * the region its centre lies in (null: none, or not generated), whether it holds that region (the region's
     * settlement, RegionRules.holder), and the chunks its colony claims (empty for a simulated town).
     */
    public record Holding(String id, String faction, int chunkX, int chunkZ, boolean outpost, String region, boolean holder,
                          Collection<Long> claims)
    {
    }

    /** {@code initialRing} (Chebyshev radius of the first claim, 4 = 9 x 9), {@code outpostRing}, {@code maxPerDay}. */
    public record Settings(int initialRing, int outpostRing, int maxPerDay)
    {
        public static Settings defaults()
        {
            return new Settings(4, 2, 24);
        }

        /** Chunks around the first claim searched for replacements (design 2.1), beyond the ring. */
        public int searchExtra()
        {
            return 12;
        }
    }

    /** What {@link #update} did. */
    public enum Result
    {
        /** Cells around the settlement are not generated yet; asked for, nothing claimed. */
        WAITING,
        /** Nothing changed. */
        SAME,
        /** Chunks changed hands. */
        CHANGED
    }

    /** One chunk taken by culture: which, the culture threshold paid and the score it won with. */
    public record Taken(long chunk, double threshold, double score)
    {
    }

    /** Result of {@link #migrate}: chunks per faction before and after, overflow per faction, chunks no settlement could keep. */
    public record Migration(Map<String, Integer> before, Map<String, Integer> after, Map<String, Integer> overflow, List<Long> missing)
    {
    }

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    public final String dimension;
    private final Map<Long, String> owner = new HashMap<>();
    private final Map<String, BorderRecord> records = new LinkedHashMap<>();
    /** Chunks taken by culture in the last {@link #update}, for tests and the command. */
    private final List<Taken> lastTaken = new ArrayList<>();

    /** The borders of {@code dimension} from the saved records (other dimensions' are left out). */
    public BorderMap(final String dimension, final Collection<BorderRecord> saved)
    {
        this.dimension = dimension;
        final List<BorderRecord> sorted = new ArrayList<>();
        for (final BorderRecord r : saved)
        {
            if (r != null && dimension.equals(r.dimension) && r.settlement != null)
            {
                sorted.add(r);
            }
        }
        sorted.sort(Comparator.comparing(r -> r.settlement));
        for (final BorderRecord r : sorted)
        {
            records.put(r.settlement, r);
            boolean dropped = false;
            for (final Set<Long> set : List.of(r.inside(), r.outside()))
            {
                dropped |= set.removeIf(k -> owner.putIfAbsent(k, r.settlement) != null);
            }
            if (dropped)
            {
                r.encode();
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ owner source

    @Override
    public Collection<Long> regionKeys()
    {
        final Set<Long> out = new TreeSet<>();
        for (final long k : owner.keySet())
        {
            out.add(Grid.regionKey(Grid.x(k), Grid.z(k)));
        }
        return out;
    }

    @Override
    public String ownerAt(final int chunkX, final int chunkZ)
    {
        final String s = owner.get(Grid.key(chunkX, chunkZ));
        if (s == null)
        {
            return null;
        }
        final BorderRecord r = records.get(s);
        return r == null ? null : r.faction;
    }

    /** Settlement holding a chunk, or null. */
    public String settlementAt(final int chunkX, final int chunkZ)
    {
        return owner.get(Grid.key(chunkX, chunkZ));
    }

    public BorderRecord record(final String settlement)
    {
        return records.get(settlement);
    }

    public Collection<BorderRecord> records()
    {
        return records.values();
    }

    public int size()
    {
        return owner.size();
    }

    /** Chunks per faction. */
    public Map<String, Integer> counts()
    {
        final Map<String, Integer> out = new LinkedHashMap<>();
        for (final BorderRecord r : records.values())
        {
            if (r.faction != null)
            {
                out.merge(r.faction, r.size(), Integer::sum);
            }
        }
        return out;
    }

    public List<Taken> lastTaken()
    {
        return lastTaken;
    }

    // ------------------------------------------------------------------------------------------------ release

    /** A settlement is gone (ruin, removed, moved to another dimension): its chunks become neutral. */
    public boolean release(final String settlement)
    {
        final BorderRecord r = records.remove(settlement);
        if (r == null)
        {
            return false;
        }
        r.inside().forEach(k -> owner.remove(k, settlement));
        r.outside().forEach(k -> owner.remove(k, settlement));
        return true;
    }

    /** Releases every record whose settlement is not in {@code standing}; returns the ids released. */
    public List<String> releaseAllBut(final Set<String> standing)
    {
        final List<String> out = new ArrayList<>();
        for (final String id : new ArrayList<>(records.keySet()))
        {
            if (!standing.contains(id))
            {
                release(id);
                out.add(id);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ one settlement

    /**
     * Brings one settlement's border up to date for {@code day}: makes its record, follows its faction, sorts its chunks
     * into inside and overflow, forces its centre and colony claims in, makes the first claim and, once a day for a
     * region holder, grows the border by {@code culture} (C of design 2.2). {@code records} out of the save are kept in
     * {@code store} (WorldState.overhaul.borders) by the caller.
     */
    public Result update(final Holding h, final Regions regions, final Land land, final Culture.Params p, final double culture,
                         final Settings st, final long day, final Map<String, BorderRecord> store)
    {
        lastTaken.clear();
        BorderRecord r = records.get(h.id());
        boolean changed = false;
        if (r == null)
        {
            r = new BorderRecord(h.id(), dimension, h.faction(), h.chunkX(), h.chunkZ());
            records.put(h.id(), r);
            store.put(h.id(), r);
        }
        if (h.faction() != null && !h.faction().equals(r.faction))
        {
            r.faction = h.faction();
            changed = true; // the owner map changes with the faction
        }
        final boolean known = h.outpost() || regions.generated(h.chunkX(), h.chunkZ());
        if (!known)
        {
            regions.need(h.chunkX(), h.chunkZ());
        }
        final String region = growsIn(h);
        if (known)
        {
            changed |= sort(r, region, regions);
        }
        changed |= take(r, Grid.key(h.chunkX(), h.chunkZ()), region, regions);
        for (final long k : h.claims())
        {
            changed |= take(r, k, region, regions);
        }
        if (!known)
        {
            finish(r, changed);
            return changed ? Result.CHANGED : Result.WAITING;
        }
        if (!r.claimed)
        {
            final Boolean claim = claim(r, h, region, regions, st);
            if (claim == null)
            {
                finish(r, changed);
                return changed ? Result.CHANGED : Result.WAITING;
            }
            changed |= claim;
            r.claimed = true;
        }
        if (region != null && r.lastDay != day)
        {
            r.lastDay = day;
            r.lastCulture = culture;
            changed |= grow(r, h, region, regions, land, p, culture, st);
        }
        finish(r, changed);
        return changed ? Result.CHANGED : Result.SAME;
    }

    private static void finish(final BorderRecord r, final boolean changed)
    {
        if (changed)
        {
            r.encode();
        }
    }

    /** The region a settlement's border may grow in: its own, when it holds it and is not an outpost; else null. */
    private static String growsIn(final Holding h)
    {
        return h.outpost() || !h.holder() ? null : h.region();
    }

    /** Puts each chunk in the right set: inside when it lies in {@code region}, else overflow. True if any moved. */
    private boolean sort(final BorderRecord r, final String region, final Regions regions)
    {
        boolean moved = false;
        for (final long k : new ArrayList<>(r.inside()))
        {
            if (region == null || regions.generated(Grid.x(k), Grid.z(k)) && !region.equals(regions.regionAt(Grid.x(k), Grid.z(k))))
            {
                r.inside().remove(k);
                r.outside().add(k);
                moved = true;
            }
        }
        if (region != null)
        {
            for (final long k : new ArrayList<>(r.outside()))
            {
                if (region.equals(regions.regionAt(Grid.x(k), Grid.z(k))))
                {
                    r.outside().remove(k);
                    r.inside().add(k);
                    moved = true;
                }
            }
        }
        return moved;
    }

    /**
     * Forces chunk {@code k} into {@code r}'s border (a settlement centre or a colony claim, design 2.1: "colony claims
     * always sit inside borders"), taking it from another settlement if one held it. True if it changed hands.
     */
    private boolean take(final BorderRecord r, final long k, final String region, final Regions regions)
    {
        final String held = owner.get(k);
        if (r.settlement.equals(held))
        {
            return false;
        }
        if (held != null)
        {
            final BorderRecord other = records.get(held);
            if (other != null)
            {
                other.inside().remove(k);
                other.outside().remove(k);
                other.encode();
            }
        }
        owner.put(k, r.settlement);
        if (region != null && region.equals(regions.regionAt(Grid.x(k), Grid.z(k))))
        {
            r.inside().add(k);
        }
        else
        {
            r.outside().add(k);
        }
        return true;
    }

    private void add(final BorderRecord r, final long k, final boolean inside)
    {
        owner.put(k, r.settlement);
        (inside ? r.inside() : r.outside()).add(k);
    }

    /**
     * The first claim (design 2.1). A region holder takes the (2 x ring + 1)^2 chunks around its centre that are neutral
     * and in its region, and replaces each other one by the nearest neutral chunk of its region (distance, then chunk
     * key), so the count stays. An outpost takes the neutral chunks of its own ring ({@code outpostRing}); a settlement
     * that holds no region the neutral chunks of the ring, both as overflow, without replacements. Null while cells
     * around a holder are not generated (asked for); else whether anything was taken.
     */
    private Boolean claim(final BorderRecord r, final Holding h, final String region, final Regions regions, final Settings st)
    {
        final int cx = h.chunkX();
        final int cz = h.chunkZ();
        if (region == null)
        {
            final int ring = h.outpost() ? st.outpostRing() : st.initialRing();
            boolean any = false;
            for (int dx = -ring; dx <= ring; dx++)
            {
                for (int dz = -ring; dz <= ring; dz++)
                {
                    final long k = Grid.key(cx + dx, cz + dz);
                    if (!owner.containsKey(k))
                    {
                        add(r, k, false);
                        any = true;
                    }
                }
            }
            return any;
        }
        final int ring = st.initialRing();
        final int reach = ring + st.searchExtra();
        boolean waiting = false;
        for (int dx = -reach; dx <= reach; dx += 1)
        {
            for (int dz = -reach; dz <= reach; dz += 1)
            {
                if (!regions.generated(cx + dx, cz + dz))
                {
                    regions.need(cx + dx, cz + dz);
                    waiting = true;
                }
            }
        }
        if (waiting)
        {
            return null;
        }
        final int target = (2 * ring + 1) * (2 * ring + 1);
        int have = 0;
        int missing = 0;
        boolean any = false;
        for (int dx = -ring; dx <= ring; dx++)
        {
            for (int dz = -ring; dz <= ring; dz++)
            {
                final long k = Grid.key(cx + dx, cz + dz);
                final String held = owner.get(k);
                if (r.settlement.equals(held))
                {
                    have++;
                }
                else if (held == null && region.equals(regions.regionAt(cx + dx, cz + dz)))
                {
                    add(r, k, true);
                    have++;
                    any = true;
                }
                else
                {
                    missing++;
                }
            }
        }
        if (missing > 0)
        {
            final List<Long> candidates = new ArrayList<>();
            for (int dx = -reach; dx <= reach; dx++)
            {
                for (int dz = -reach; dz <= reach; dz++)
                {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) <= ring)
                    {
                        continue;
                    }
                    final long k = Grid.key(cx + dx, cz + dz);
                    if (!owner.containsKey(k) && region.equals(regions.regionAt(cx + dx, cz + dz)))
                    {
                        candidates.add(k);
                    }
                }
            }
            candidates.sort(Comparator.<Long>comparingLong(k -> dist2(k, cx, cz)).thenComparingLong(k -> k));
            for (int i = 0; i < candidates.size() && have < target; i++)
            {
                add(r, candidates.get(i), true);
                have++;
                any = true;
            }
        }
        return any;
    }

    private static long dist2(final long k, final int cx, final int cz)
    {
        final long dx = Grid.x(k) - cx;
        final long dz = Grid.z(k) - cz;
        return dx * dx + dz * dz;
    }

    /**
     * Growth by culture (design 2.2): the day's culture goes to the points, or to surplus when no neutral chunk of the
     * region touches the border; while the points reach T(n) and fewer than {@code maxPerDay} were taken today, the
     * frontier chunk with the highest score is taken. Frontier chunks in cells not generated are asked for and skipped
     * (the day's culture then waits in the points, it is not surplus).
     */
    private boolean grow(final BorderRecord r, final Holding h, final String region, final Regions regions, final Land land,
                         final Culture.Params p, final double culture, final Settings st)
    {
        final boolean[] pending = {false};
        final Set<Long> frontier = new LinkedHashSet<>();
        for (final long k : r.inside())
        {
            frontierAdd(frontier, k, region, regions, pending);
        }
        if (frontier.isEmpty() && !pending[0])
        {
            r.surplus += Math.max(0, culture);
            r.lastSurplus = Math.max(0, culture);
            return false;
        }
        r.lastSurplus = 0;
        r.points += Math.max(0, culture);
        boolean any = false;
        int taken = 0;
        while (taken < st.maxPerDay() && !frontier.isEmpty())
        {
            final double t = Culture.threshold(p, r.acquired);
            if (r.points + 1e-9 < t)
            {
                break;
            }
            long best = 0;
            double bestScore = Double.NEGATIVE_INFINITY;
            for (final long k : frontier)
            {
                final double s = score(r, h, k, land, p);
                if (s > bestScore || s == bestScore && k < best)
                {
                    best = k;
                    bestScore = s;
                }
            }
            frontier.remove(best);
            add(r, best, true);
            r.points = Math.max(0, r.points - t);
            r.acquired++;
            taken++;
            any = true;
            lastTaken.add(new Taken(best, t, bestScore));
            frontierAdd(frontier, best, region, regions, pending);
        }
        return any;
    }

    private void frontierAdd(final Set<Long> frontier, final long k, final String region, final Regions regions, final boolean[] pending)
    {
        final int x = Grid.x(k);
        final int z = Grid.z(k);
        for (final int[] d : SIDES)
        {
            final int nx = x + d[0];
            final int nz = z + d[1];
            final long nk = Grid.key(nx, nz);
            if (owner.containsKey(nk) || frontier.contains(nk))
            {
                continue;
            }
            if (!regions.generated(nx, nz))
            {
                regions.need(nx, nz);
                pending[0] = true;
                continue;
            }
            if (region.equals(regions.regionAt(nx, nz)))
            {
                frontier.add(nk);
            }
        }
    }

    /** Score of a frontier chunk for {@code r} (design 2.2). */
    double score(final BorderRecord r, final Holding h, final long k, final Land land, final Culture.Params p)
    {
        final int x = Grid.x(k);
        final int z = Grid.z(k);
        int owned = 0;
        for (int dx = -1; dx <= 1; dx++)
        {
            for (int dz = -1; dz <= 1; dz++)
            {
                if ((dx != 0 || dz != 0) && r.settlement.equals(owner.get(Grid.key(x + dx, z + dz))))
                {
                    owned++;
                }
            }
        }
        final double d = Math.sqrt(dist2(k, h.chunkX(), h.chunkZ()));
        return Culture.score(p, land.resource(x, z), land.cost(x, z), d, Culture.concave(p, owned));
    }

    /** The neutral chunks of {@code region} touching {@code settlement}'s border (the next candidates for culture). */
    public Set<Long> frontier(final String settlement, final String region, final Regions regions)
    {
        final BorderRecord r = records.get(settlement);
        final Set<Long> out = new LinkedHashSet<>();
        if (r == null || region == null)
        {
            return out;
        }
        final boolean[] pending = {false};
        for (final long k : r.inside())
        {
            frontierAdd(out, k, region, regions, pending);
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ buying

    /**
     * Whether {@code h}'s settlement may buy chunk {@code k} (design 2.3): it has made its first claim and holds its
     * region; the chunk is neutral, generated, in that region, within {@code radius} chunks (Chebyshev) of the Town Hall
     * chunk and next to (4 sides) a chunk of the border inside the region.
     */
    public Purchase.Verdict canBuy(final Holding h, final Regions regions, final long k, final Purchase.Params p)
    {
        final BorderRecord r = records.get(h.id());
        if (r == null || !r.claimed)
        {
            return Purchase.Verdict.NO_BORDER;
        }
        final String region = growsIn(h);
        if (region == null)
        {
            return Purchase.Verdict.NOT_HOLDER;
        }
        final int x = Grid.x(k);
        final int z = Grid.z(k);
        if (owner.containsKey(k))
        {
            return Purchase.Verdict.HELD;
        }
        if (!regions.generated(x, z))
        {
            regions.need(x, z);
            return Purchase.Verdict.NOT_GENERATED;
        }
        if (!region.equals(regions.regionAt(x, z)))
        {
            return Purchase.Verdict.OTHER_REGION;
        }
        if (Purchase.distance(x, z, h.chunkX(), h.chunkZ()) > p.radius())
        {
            return Purchase.Verdict.TOO_FAR;
        }
        for (final int[] d : SIDES)
        {
            if (r.inside().contains(Grid.key(x + d[0], z + d[1])))
            {
                return Purchase.Verdict.OK;
            }
        }
        return Purchase.Verdict.NOT_TOUCHING;
    }

    /** The price of chunk {@code k} for {@code h}'s settlement now (design 2.3: N = the chunks it holds). */
    public int price(final Holding h, final long k, final Purchase.Params p)
    {
        final BorderRecord r = records.get(h.id());
        return Purchase.price(p, Purchase.distance(Grid.x(k), Grid.z(k), h.chunkX(), h.chunkZ()), r == null ? 0 : r.size());
    }

    /**
     * Adds a bought chunk to {@code h}'s border, once paid: it counts in N (the chunks held, so the next price) but not
     * in n (the culture thresholds). False, and nothing changes, unless {@link #canBuy} says OK.
     */
    public boolean buy(final Holding h, final Regions regions, final long k, final Purchase.Params p)
    {
        if (canBuy(h, regions, k, p) != Purchase.Verdict.OK)
        {
            return false;
        }
        final BorderRecord r = records.get(h.id());
        add(r, k, true);
        r.bought++;
        r.encode();
        return true;
    }

    /**
     * The chunk an AI faction with {@code funds} emeralds would buy for {@code h}'s settlement now (design 2.3): of the
     * chunks it may buy, those whose growth score (2.2) is above {@code aiScore} and whose price is under
     * {@code aiFundsShare} of the funds; the highest score, then the lower chunk key. Null when there is none.
     */
    public Purchase.Offer offer(final Holding h, final Regions regions, final Land land, final Culture.Params cp, final Purchase.Params p,
                                final double funds)
    {
        final BorderRecord r = records.get(h.id());
        final String region = growsIn(h);
        if (r == null || !r.claimed || region == null)
        {
            return null;
        }
        Purchase.Offer best = null;
        for (final long k : frontier(h.id(), region, regions))
        {
            final int d = Purchase.distance(Grid.x(k), Grid.z(k), h.chunkX(), h.chunkZ());
            if (d > p.radius())
            {
                continue;
            }
            final double s = score(r, h, k, land, cp);
            final int price = Purchase.price(p, d, r.size());
            if (!Purchase.aiWants(p, s, price, funds))
            {
                continue;
            }
            if (best == null || s > best.score() || s == best.score() && k < best.chunk())
            {
                best = new Purchase.Offer(k, s, price);
            }
        }
        return best;
    }

    // ------------------------------------------------------------------------------------------------ migration

    /**
     * Design 15 step 3: each chunk 03 gives faction F ({@code owners03}, chunk to faction) goes to F's settlement whose
     * region contains it (inside), else to F's nearest settlement in the dimension (overflow; squared distance between
     * chunks, then the lower id); with no settlement of F here it is missing. Contested chunks are already 03's owner's.
     * Settlements that got at least one chunk count as claimed (no ring added on top). Then the colony claims and centres
     * are forced in by the daily {@link #update}, which only adds. Expects an empty map.
     */
    public Migration migrate(final Map<Long, String> owners03, final List<Holding> holdings, final Regions regions,
                             final Map<String, BorderRecord> store)
    {
        final Map<String, Integer> before = new LinkedHashMap<>();
        final Map<String, Integer> overflow = new LinkedHashMap<>();
        final Map<String, Holding> holderOf = new HashMap<>();
        final Map<String, List<Holding>> byFaction = new HashMap<>();
        for (final Holding h : holdings)
        {
            if (h.faction() == null)
            {
                continue;
            }
            byFaction.computeIfAbsent(h.faction(), f -> new ArrayList<>()).add(h);
            final String region = growsIn(h);
            if (region != null)
            {
                holderOf.putIfAbsent(region, h);
            }
            if (!records.containsKey(h.id()))
            {
                final BorderRecord r = new BorderRecord(h.id(), dimension, h.faction(), h.chunkX(), h.chunkZ());
                records.put(h.id(), r);
                store.put(h.id(), r);
            }
        }
        final List<Long> missing = new ArrayList<>();
        final List<Long> keys = new ArrayList<>(owners03.keySet());
        keys.sort(Long::compare);
        for (final long k : keys)
        {
            final String f = owners03.get(k);
            if (f == null)
            {
                continue;
            }
            before.merge(f, 1, Integer::sum);
            if (owner.containsKey(k))
            {
                if (!f.equals(ownerAt(Grid.x(k), Grid.z(k))))
                {
                    missing.add(k);
                }
                continue;
            }
            final int x = Grid.x(k);
            final int z = Grid.z(k);
            final String region = regions.regionAt(x, z);
            final Holding holder = region == null ? null : holderOf.get(region);
            if (holder != null && f.equals(holder.faction()))
            {
                add(records.get(holder.id()), k, true);
                continue;
            }
            Holding near = null;
            long best = Long.MAX_VALUE;
            for (final Holding h : byFaction.getOrDefault(f, List.of()))
            {
                final long d = dist2(k, h.chunkX(), h.chunkZ());
                if (d < best || d == best && near != null && h.id().compareTo(near.id()) < 0)
                {
                    best = d;
                    near = h;
                }
            }
            if (near == null)
            {
                missing.add(k);
                continue;
            }
            add(records.get(near.id()), k, false);
            overflow.merge(f, 1, Integer::sum);
        }
        for (final BorderRecord r : records.values())
        {
            if (r.size() > 0)
            {
                r.claimed = true;
            }
            r.encode();
        }
        final Map<String, Integer> after = new LinkedHashMap<>();
        for (final long k : keys)
        {
            final String f = owners03.get(k);
            if (f != null && f.equals(ownerAt(Grid.x(k), Grid.z(k))))
            {
                after.merge(f, 1, Integer::sum);
            }
        }
        return new Migration(before, after, overflow, missing);
    }
}
