package com.aexm.colonyfreight.network;

/**
 * The Depot reorder rule (docs/02 section 3):
 * <pre>
 * reorderPoint = d * L + z * sqrt(L) * sigma_d
 * trigger when onHand + inTransit &lt;= max(m, reorderPoint)
 * orderQty     = M - (onHand + inTransit), rounded up to whole stacks (or down, config)
 * </pre>
 * Colony Freight keeps at most one open replenishment order per Depot and item, so "in transit" is the open
 * order and a second order is never placed while one is open. The order is capped at what the Distribution
 * Center (the Warehouses) holds, so a Depot never asks crafters or the player for stock; with nothing there it
 * waits. Urgent (Normal class instead of Low) when on hand is below half of the minimum.
 */
public final class Replenishment
{
    public enum Action
    {
        /** Stock position is above the trigger. */
        STOCKED,
        /** An order is open; nothing new is placed. */
        IN_TRANSIT,
        /** Below the trigger but the Distribution Center has none of the item. */
        WAIT_STOCK,
        /** Place one order of {@link Decision#qty()}. */
        ORDER
    }

    /**
     * @param reorderPoint d * L + z * sqrt(L) * sigma (items, unrounded)
     * @param trigger      max(min, reorderPoint)
     */
    public record Decision(Action action, int qty, boolean urgent, double reorderPoint, double trigger)
    {
    }

    /** Settings: safety factor z (default 1.0) and whether order sizes round up to whole stacks. */
    public record Settings(double z, boolean roundUp)
    {
        public static Settings defaults()
        {
            return new Settings(1.0, true);
        }
    }

    private Replenishment()
    {
    }

    public static double reorderPoint(final double perDay, final double sigma, final double leadDays, final double z)
    {
        final double l = Math.max(0, leadDays);
        return perDay * l + z * Math.sqrt(l) * sigma;
    }

    /**
     * @param min          m, items
     * @param max          M, items (at least m)
     * @param onHand       items in the Depot racks
     * @param inTransit    items of the open order (0 when none)
     * @param openOrder    an order for this item is still open
     * @param demand       district demand at this Depot
     * @param leadDays     measured lead time from the Distribution Center, days
     * @param stackSize    the item's max stack size
     * @param available    what the Distribution Center holds of the item
     */
    public static Decision decide(final int min, final int max, final int onHand, final int inTransit, final boolean openOrder,
                                  final DemandStats.Demand demand, final double leadDays, final int stackSize, final int available,
                                  final Settings settings)
    {
        final double rp = reorderPoint(demand.perDay(), demand.sigma(), leadDays, settings.z());
        final double trigger = Math.max(min, rp);
        final boolean urgent = onHand < min / 2.0;
        if (openOrder)
        {
            return new Decision(Action.IN_TRANSIT, 0, urgent, rp, trigger);
        }
        final int position = onHand + inTransit;
        if (position > trigger)
        {
            return new Decision(Action.STOCKED, 0, false, rp, trigger);
        }
        final int raw = Math.max(max, min) - position;
        if (raw <= 0)
        {
            return new Decision(Action.STOCKED, 0, false, rp, trigger);
        }
        final int stack = Math.max(1, stackSize);
        int qty = settings.roundUp() ? ((raw + stack - 1) / stack) * stack : (raw / stack) * stack;
        if (qty <= 0)
        {
            qty = raw;
        }
        if (available <= 0)
        {
            return new Decision(Action.WAIT_STOCK, 0, urgent, rp, trigger);
        }
        return new Decision(Action.ORDER, Math.min(qty, available), urgent, rp, trigger);
    }
}
