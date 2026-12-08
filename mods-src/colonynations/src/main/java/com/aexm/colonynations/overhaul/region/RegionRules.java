package com.aexm.colonynations.overhaul.region;

import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;

/**
 * Where a new settlement may stand while regions are on (overhaul design 1.2 and 17; D-V17, Scott 2026-12-08 08:40Z
 * "Regions replace it"). Pure.
 * <ul>
 *   <li>One settlement per region: a spot in a region that already has a standing settlement (not an outpost, not a
 *       ruin) is refused, for AI planning and for a player's new Town Hall ({@link Reason#SETTLED}).</li>
 *   <li>A faction with a holding in the dimension founds only in a region that shares a boundary with a region it
 *       holds, or that holds one of its outposts ({@link Reason#ADJACENT}, {@link Reason#OUTPOST}, else
 *       {@link Reason#NOT_ADJACENT}); its first settlement there may stand anywhere ({@link Reason#FIRST}).</li>
 *   <li>Where the spot has no region (its cell is not generated yet, {@link Reason#UNKNOWN}, or no region covers it,
 *       open ocean or land no site reaches, {@link Reason#NO_REGION}) the callers keep their old rule, Scott's
 *       expansion border (D-V24).</li>
 * </ul>
 * The region's settlement is read from the save, not from the store's last ownership refresh, so two towns planned in
 * the same tick cannot both take a region.
 */
public final class RegionRules
{
    public enum Reason
    {
        UNKNOWN,
        NO_REGION,
        FIRST,
        ADJACENT,
        OUTPOST,
        SETTLED,
        NOT_ADJACENT;

        /** False only for {@link #SETTLED} and {@link #NOT_ADJACENT}. */
        public boolean allowed()
        {
            return this != SETTLED && this != NOT_ADJACENT;
        }
    }

    /**
     * The answer for one spot: why, the spot's region (null for UNKNOWN and NO_REGION) and, for SETTLED, the settlement
     * that holds it.
     */
    public record Verdict(Reason reason, RegionRecord region, Settlement holder)
    {
        public boolean allowed()
        {
            return reason.allowed();
        }

        /** The regions decide this spot: false for UNKNOWN and NO_REGION, where the caller's old rule applies. */
        public boolean decides()
        {
            return region != null;
        }
    }

    /** The region stores the server keeps, per dimension id (null for a dimension with nothing generated). */
    public interface Stores
    {
        RegionStore store(String dimension);
    }

    /** Set by the server's region service while {@code overhaul.regions} is on; null otherwise (and in pure tests). */
    public static volatile Stores stores;

    private RegionRules()
    {
    }

    /** True while the regions decide where settlements may stand (the server set {@link #stores}). */
    public static boolean active()
    {
        return stores != null;
    }

    /**
     * True while the regions replace Scott's expansion border at a block (D-V17): regions on and the spot lies in a
     * region. Used for the outpost check, which then skips the border's doubled radius (outposts keep 05's
     * {@code maxDistanceChunks}).
     */
    public static boolean replacesBorder(final String dimension, final int blockX, final int blockZ)
    {
        final Stores s = stores;
        final RegionStore store = s == null ? null : s.store(dimension);
        return store != null && store.regionAt(blockX >> 4, blockZ >> 4) != null;
    }

    /**
     * The verdict for a new settlement of {@code faction} (null: no faction yet, so only one-per-region applies) at block
     * {@code blockX}, {@code blockZ}; {@code exceptId} is a settlement left out (the one being placed or moved, or null).
     * Null while regions are off, so callers keep their old rule.
     */
    public static Verdict settlement(final WorldState state, final String faction, final String dimension, final int blockX, final int blockZ,
                                     final String exceptId)
    {
        final Stores s = stores;
        if (s == null)
        {
            return null;
        }
        return check(s.store(dimension), state, faction, dimension, blockX >> 4, blockZ >> 4, exceptId);
    }

    /** {@link #settlement} on a given store and chunk. */
    public static Verdict check(final RegionStore store, final WorldState state, final String faction, final String dimension, final int chunkX,
                                final int chunkZ, final String exceptId)
    {
        if (store == null || !store.generated(chunkX, chunkZ))
        {
            return new Verdict(Reason.UNKNOWN, null, null);
        }
        final RegionRecord region = store.regionAt(chunkX, chunkZ);
        if (region == null)
        {
            return new Verdict(Reason.NO_REGION, null, null);
        }
        final Settlement holder = holder(store, state, dimension, region, exceptId);
        if (holder != null)
        {
            return new Verdict(Reason.SETTLED, region, holder);
        }
        if (faction == null)
        {
            return new Verdict(Reason.FIRST, region, null);
        }
        boolean any = false;
        final Set<String> held = new HashSet<>();
        for (final Settlement o : state.settlements.values())
        {
            if (!standing(o, dimension, exceptId) || !faction.equals(o.nation))
            {
                continue;
            }
            any = true;
            final RegionRecord r = store.regionAt(o.x >> 4, o.z >> 4);
            if (r == null)
            {
                continue;
            }
            if (Outposts.isOutpost(o))
            {
                if (r == region)
                {
                    return new Verdict(Reason.OUTPOST, region, null);
                }
            }
            else
            {
                held.add(r.id);
            }
        }
        if (!any)
        {
            return new Verdict(Reason.FIRST, region, null);
        }
        for (final String n : store.neighbours(region.id))
        {
            if (held.contains(n))
            {
                return new Verdict(Reason.ADJACENT, region, null);
            }
        }
        return new Verdict(Reason.NOT_ADJACENT, region, null);
    }

    /**
     * The settlement that holds a region: the store's recorded holder while it still stands there, else of the standing
     * non-outpost settlements of the dimension inside it the earliest founded (then the lower id), as the store's
     * ownership refresh picks it (design 1.2); null when none.
     */
    public static Settlement holder(final RegionStore store, final WorldState state, final String dimension, final RegionRecord region,
                                    final String exceptId)
    {
        // The store's holder stays while it stands there (the refresh keeps it), even if an older town sits inside too.
        final Settlement kept = region.settlement == null ? null : state.settlement(region.settlement);
        if (kept != null && standing(kept, dimension, exceptId) && !Outposts.isOutpost(kept) && store.regionAt(kept.x >> 4, kept.z >> 4) == region)
        {
            return kept;
        }
        Settlement best = null;
        final Comparator<Settlement> order = Comparator.<Settlement>comparingLong(o -> o.foundedDay).thenComparing(o -> o.id);
        for (final Settlement o : state.settlements.values())
        {
            if (!standing(o, dimension, exceptId) || Outposts.isOutpost(o) || store.regionAt(o.x >> 4, o.z >> 4) != region)
            {
                continue;
            }
            if (best == null || order.compare(o, best) < 0)
            {
                best = o;
            }
        }
        return best;
    }

    private static boolean standing(final Settlement o, final String dimension, final String exceptId)
    {
        return o != null && dimension.equals(o.dimension) && o.state != SettlementState.RUIN && (exceptId == null || !exceptId.equals(o.id));
    }
}
