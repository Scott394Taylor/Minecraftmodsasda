package com.aexm.colonynations.territory;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

/**
 * Scott's expansion border (2026-12-08, docs/territory/expansion-border.md). Pure.
 * <p>
 * "A faction's first settlement should limit a faction's ability to settle a settlement around the world. This will be
 * called the expansion border and is calculated by multiplying the settlement borders system by 5 and that is the limit
 * within which the second settlement can be settled. An outpost can be placed in the border twice the size of the
 * expansion border." And: "Every time a new settlement or outpost is settled, the expansion border increases with each
 * settlement's new borders."
 * <p>
 * Later (05:40Z): "Reduce the settlement range to within 15 chunks ... so outpost stay further than settlement", with
 * spec 05's 30-chunk outpost limit kept.
 * <p>
 * Reading (ours, flagged in the doc): each standing holding H of the faction (settlement or outpost, same dimension)
 * draws a circle of radius min({@code multiplier} (5) x r(H), {@code maxChunks} (15)) chunks around it, r(H) = the territory border radius
 * {@link TerritoryInputs#borderRadius} in chunks (x 16 blocks). A new settlement must stand inside at least one such
 * circle; a new outpost inside at least one circle of {@code outpostMultiplier} (2) x that radius, so 10 x r(H). The
 * union of the circles grows as settlements and outposts are added and as they grow. A faction with no standing holding
 * in the dimension is not limited there (its first settlement founds it).
 */
public final class ExpansionBorder
{
    /**
     * Config {@code factions.expansionBorder*}; the territory numbers come from config {@code territory}.
     * {@code maxChunks}: the largest expansion border around one holding, in chunks (Scott 2026-12-08: "Reduce the
     * settlement range to within 15 chunks ... so outpost stay further than settlement"); 0 = no cap.
     * {@code replacesOutpostDistance}: while on, the outpost border is the outpost's distance limit and
     * {@code outposts.maxDistanceChunks} (spec 05's 30 chunks) is not applied; off (Scott's choice) both apply.
     */
    public record Settings(boolean enabled, double multiplier, double outpostMultiplier, double maxChunks, boolean replacesOutpostDistance,
                           Influence.Params params, TerritoryInputs.DriveParams drive)
    {
        public static Settings defaults()
        {
            return new Settings(true, 5.0, 2.0, 15.0, false, Influence.Params.defaults(), TerritoryInputs.DriveParams.defaults());
        }

        public Settings withEnabled(final boolean on)
        {
            return new Settings(on, multiplier, outpostMultiplier, maxChunks, replacesOutpostDistance, params, drive);
        }

        public Settings withMaxChunks(final double max)
        {
            return new Settings(enabled, multiplier, outpostMultiplier, max, replacesOutpostDistance, params, drive);
        }

        public Settings withReplacesOutpostDistance(final boolean on)
        {
            return new Settings(enabled, multiplier, outpostMultiplier, maxChunks, on, params, drive);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    public enum Kind
    {
        SETTLEMENT,
        OUTPOST
    }

    /**
     * The holding whose circle comes closest to taking the spot in: {@code radiusChunks} its border radius,
     * {@code limitBlocks} its circle's radius in blocks, {@code distanceBlocks} the straight distance to the spot.
     */
    public record Zone(Settlement holding, double radiusChunks, double limitBlocks, double distanceBlocks)
    {
        public boolean inside()
        {
            return distanceBlocks <= limitBlocks + 1e-9;
        }
    }

    private ExpansionBorder()
    {
    }

    /**
     * The circle's radius in blocks around one holding: min(multiplier x border radius, maxChunks) x 16 for a new
     * settlement, that times outpostMultiplier for a new outpost.
     */
    public static double limitBlocks(final Content content, final Nation n, final Settlement h, final Kind kind, final Settings set)
    {
        double chunks = TerritoryInputs.borderRadius(content, n, h, set.params(), set.drive()) * set.multiplier();
        if (set.maxChunks() > 0)
        {
            chunks = Math.min(chunks, set.maxChunks());
        }
        return chunks * 16.0 * (kind == Kind.OUTPOST ? set.outpostMultiplier() : 1.0);
    }

    /**
     * The best zone for a spot: inside one if any (the one with the smallest distance / limit), else the nearest miss.
     * Null when the faction has no standing holding in that dimension.
     */
    public static Zone zone(final WorldState state, final Content content, final Nation n, final String dimension, final double x, final double z,
                            final Kind kind)
    {
        return zone(state, content, n, dimension, x, z, kind, null);
    }

    /** As {@link #zone(WorldState, Content, Nation, String, double, double, Kind)}, leaving out holding {@code exceptId} (a town that moves). */
    public static Zone zone(final WorldState state, final Content content, final Nation n, final String dimension, final double x, final double z,
                            final Kind kind, final String exceptId)
    {
        final Settings set = settings;
        if (state == null || n == null || dimension == null)
        {
            return null;
        }
        Zone best = null;
        double bestRatio = Double.MAX_VALUE;
        for (final String id : n.settlements)
        {
            final Settlement h = state.settlements.get(id);
            if (h == null || h.state == SettlementState.RUIN || !dimension.equals(h.dimension) || h.id.equals(exceptId))
            {
                continue;
            }
            final double limit = limitBlocks(content, n, h, kind, set);
            final double d = Math.hypot(h.x - x, h.z - z);
            final double ratio = limit <= 0 ? Double.MAX_VALUE / 2 + d : d / limit;
            if (best == null || ratio < bestRatio || (ratio == bestRatio && h.id.compareTo(best.holding().id) < 0))
            {
                best = new Zone(h, TerritoryInputs.borderRadius(content, n, h, set.params(), set.drive()), limit, d);
                bestRatio = ratio;
            }
        }
        return best;
    }

    /** The widest circle, in chunks, of the faction's standing holdings in a dimension (0 when it has none there). */
    public static double widestChunks(final WorldState state, final Content content, final Nation n, final String dimension, final Kind kind)
    {
        final Settings set = settings;
        double widest = 0;
        if (state == null || n == null || dimension == null)
        {
            return widest;
        }
        for (final String id : n.settlements)
        {
            final Settlement h = state.settlements.get(id);
            if (h != null && h.state != SettlementState.RUIN && dimension.equals(h.dimension))
            {
                widest = Math.max(widest, limitBlocks(content, n, h, kind, set) / 16.0);
            }
        }
        return widest;
    }

    /** True when the rule lets faction {@code n} settle (or found an outpost) at (x, z): off, no holding there, or inside. */
    public static boolean allows(final WorldState state, final Content content, final Nation n, final String dimension, final double x, final double z,
                                 final Kind kind)
    {
        return allows(state, content, n, dimension, x, z, kind, null);
    }

    /**
     * As above, leaving out holding {@code exceptId}: where a town of the faction may move to (the founding-sites
     * rescreen). A faction whose only holding it is is not limited.
     */
    public static boolean allows(final WorldState state, final Content content, final Nation n, final String dimension, final double x, final double z,
                                 final Kind kind, final String exceptId)
    {
        if (!settings.enabled())
        {
            return true;
        }
        final Zone zone = zone(state, content, n, dimension, x, z, kind, exceptId);
        return zone == null || zone.inside();
    }
}
