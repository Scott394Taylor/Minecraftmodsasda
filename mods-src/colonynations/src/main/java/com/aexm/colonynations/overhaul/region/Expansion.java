package com.aexm.colonynations.overhaul.region;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * AI factions settle the neutral regions next to their own (spec 10 Phase 8 part 4; docs/overhaul/design.md 1.7, Scott's
 * choice D-V164). Under regions a planned town joins a faction only in a region bordering one it holds (D-V17), and the
 * site planner's towns stand about 1,500 blocks apart, so almost every town founded its own faction (the in-game soak of
 * 2026-12-09: 51 factions of one town each after 205 days). Here each AI faction, every {@code intervalDays} days
 * (staggered by faction), proposes its best neutral neighbour region; the server's site watcher plans a town for it at
 * the region's site through its usual checks (distance, colonies, terrain screen, explored land). Pure and deterministic.
 */
public final class Expansion
{
    /** Planned and rejected keys start with this ("x:" + dimension + "|" + region + "|" + faction). */
    public static final String KEY = "x:";

    /**
     * Config section {@code overhaul.expansion}: {@code enabled}; {@code intervalDays} between a faction's attempts (10);
     * {@code minDistance} in blocks from any other settlement (200; regions already keep one settlement per region); a
     * faction stops at Founding's settlement cap (maxSettlements x its founding reach).
     */
    public record Settings(boolean enabled, int intervalDays, int minDistance)
    {
        public static Settings defaults()
        {
            return new Settings(true, 10, 200);
        }

        public static Settings off()
        {
            return new Settings(false, 10, 200);
        }
    }

    public static volatile Settings settings = Settings.off();

    /** One proposal: {@code faction} settles {@code region} of {@code dimension} at its site (block coordinates). */
    public record Proposal(String faction, String dimension, String region, String key, int blockX, int blockZ)
    {
    }

    private Expansion()
    {
    }

    public static String key(final String dimension, final String region, final String faction)
    {
        return KEY + dimension + "|" + region + "|" + faction;
    }

    /** True on the days faction {@code id} tries to expand: once every {@code interval} days, staggered by its id. */
    public static boolean due(final String id, final long day, final int interval)
    {
        final int n = Math.max(1, interval);
        return Math.floorMod(day + Math.floorMod(id.hashCode(), n), n) == 0;
    }

    /**
     * The proposals of {@code day}: for each AI faction (not a minor faction, not ended) that is due and under its
     * settlement cap, the neutral region bordering one it holds with the highest suitability (then the nearest to its
     * capital, then the lower id), in each dimension with a store. {@code skip} leaves out keys already planned, rejected
     * or in flight, and {@code reserved} regions kept for minor factions; a region is proposed to one faction at most.
     */
    public static List<Proposal> proposals(final WorldState state, final Content content, final RegionRules.Stores stores, final long day,
                                           final Founding.Settings founding, final Predicate<String> skip,
                                           final java.util.function.BiPredicate<RegionStore, RegionRecord> reserved)
    {
        final Settings set = settings;
        final List<Proposal> out = new ArrayList<>();
        if (!set.enabled() || stores == null)
        {
            return out;
        }
        final java.util.Set<String> taken = new java.util.HashSet<>();
        final Map<String, Nation> sorted = new TreeMap<>(state.nations);
        for (final Nation n : sorted.values())
        {
            if (!expands(content, n, founding) || !due(n.id, day, set.intervalDays()))
            {
                continue;
            }
            final Settlement cap = state.settlement(n.capital);
            if (cap == null)
            {
                continue;
            }
            final RegionStore store = stores.store(cap.dimension);
            if (store == null)
            {
                continue;
            }
            final Proposal p = best(state, store, n, cap, skip, reserved, taken);
            if (p != null)
            {
                taken.add(p.dimension() + "|" + p.region());
                out.add(p);
            }
        }
        return out;
    }

    private static Proposal best(final WorldState state, final RegionStore store, final Nation n, final Settlement cap, final Predicate<String> skip,
                                 final java.util.function.BiPredicate<RegionStore, RegionRecord> reserved, final java.util.Set<String> taken)
    {
        final String dim = cap.dimension;
        final java.util.Set<String> held = new java.util.TreeSet<>();
        for (final String id : n.settlements)
        {
            final Settlement s = state.settlement(id);
            if (s == null || s.state == SettlementState.RUIN || !dim.equals(s.dimension) || Outposts.isOutpost(s))
            {
                continue;
            }
            final RegionRecord r = store.regionAt(s.x >> 4, s.z >> 4);
            if (r != null)
            {
                held.add(r.id);
            }
        }
        final List<RegionRecord> candidates = new ArrayList<>();
        for (final String h : held)
        {
            for (final String id : store.neighbours(h))
            {
                final RegionRecord r = store.region(id);
                if (r == null || held.contains(id) || taken.contains(dim + "|" + id) || candidates.contains(r))
                {
                    continue;
                }
                if (RegionRules.holder(store, state, dim, r, null) != null || (reserved != null && reserved.test(store, r))
                    || skip.test(key(dim, id, n.id)))
                {
                    continue;
                }
                final int bx = r.siteX * 16 + 8;
                final int bz = r.siteZ * 16 + 8;
                if (com.aexm.colonynations.overhaul.diplomacy.Promises.forbids(state, n.id, dim, bx, bz))
                {
                    continue;
                }
                candidates.add(r);
            }
        }
        if (candidates.isEmpty())
        {
            return null;
        }
        candidates.sort(Comparator.comparingDouble((RegionRecord r) -> -r.suit)
            .thenComparingLong(r -> dist2(r, cap))
            .thenComparing(r -> r.id));
        final RegionRecord r = candidates.get(0);
        return new Proposal(n.id, dim, r.id, key(dim, r.id, n.id), r.siteX * 16 + 8, r.siteZ * 16 + 8);
    }

    private static long dist2(final RegionRecord r, final Settlement cap)
    {
        final long dx = r.siteX - (cap.x >> 4);
        final long dz = r.siteZ - (cap.z >> 4);
        return dx * dx + dz * dz;
    }

    /** An AI faction (not minor, not ended) under Founding's settlement cap, maxSettlements x its founding reach. */
    public static boolean expands(final Content content, final Nation n, final Founding.Settings founding)
    {
        if (n == null || !n.isAi() || n.ended() || n.minor)
        {
            return false;
        }
        final double reach = Founding.foundingReach(content, n, founding);
        return n.settlements.size() < Math.max(1, Math.round(founding.maxSettlements() * reach));
    }

    /**
     * Whether faction {@code n} may still found its expansion town at block ({@code x}, {@code z}) once the site checks are
     * done: it {@link #expands}, keeps its promises, and the region rules say ADJACENT (a neutral region bordering one it
     * holds) or OUTPOST (the region of its own outpost). The screen may have moved the site into another neighbour region.
     */
    public static boolean mayStill(final WorldState state, final Content content, final Nation n, final String dimension, final int x, final int z,
                                   final Founding.Settings founding)
    {
        if (!expands(content, n, founding) || com.aexm.colonynations.overhaul.diplomacy.Promises.forbids(state, n.id, dimension, x, z))
        {
            return false;
        }
        final RegionRules.Verdict v = RegionRules.settlement(state, n.id, dimension, x, z, null);
        return v != null && (v.reason() == RegionRules.Reason.ADJACENT || v.reason() == RegionRules.Reason.OUTPOST);
    }

    /** The faction id of an expansion key, or null for another key. */
    public static String factionOf(final String key)
    {
        if (key == null || !key.startsWith(KEY))
        {
            return null;
        }
        final int i = key.lastIndexOf('|');
        return i < 0 ? null : key.substring(i + 1);
    }
}
