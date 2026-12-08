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
 * Reading (ours, flagged in the doc): each standing holding H of the faction (settlement or outpost, same dimension)
 * draws a circle of radius {@code multiplier} (5) x its border radius r(H) around it, r(H) = the territory border radius
 * {@link TerritoryInputs#borderRadius} in chunks (x 16 blocks). A new settlement must stand inside at least one such
 * circle; a new outpost inside at least one circle of {@code outpostMultiplier} (2) x that radius, so 10 x r(H). The
 * union of the circles grows as settlements and outposts are added and as they grow. A faction with no standing holding
 * in the dimension is not limited there (its first settlement founds it).
 */
public final class ExpansionBorder
{
    /**
     * Config {@code factions.expansionBorder*}; the territory numbers come from config {@code territory}.
     * {@code replacesOutpostDistance}: while on, the outpost border is the outpost's distance limit and
     * {@code outposts.maxDistanceChunks} (spec 05's 30 chunks) is not applied.
     */
    public record Settings(boolean enabled, double multiplier, double outpostMultiplier, boolean replacesOutpostDistance, Influence.Params params,
                           TerritoryInputs.DriveParams drive)
    {
        public static Settings defaults()
        {
            return new Settings(true, 5.0, 2.0, true, Influence.Params.defaults(), TerritoryInputs.DriveParams.defaults());
        }

        public Settings withEnabled(final boolean on)
        {
            return new Settings(on, multiplier, outpostMultiplier, replacesOutpostDistance, params, drive);
        }

        public Settings withReplacesOutpostDistance(final boolean on)
        {
            return new Settings(enabled, multiplier, outpostMultiplier, on, params, drive);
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

    /** The circle's radius in blocks around one holding for a new settlement or outpost. */
    public static double limitBlocks(final Content content, final Nation n, final Settlement h, final Kind kind, final Settings set)
    {
        final double r = TerritoryInputs.borderRadius(content, n, h, set.params(), set.drive());
        return r * 16.0 * set.multiplier() * (kind == Kind.OUTPOST ? set.outpostMultiplier() : 1.0);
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
