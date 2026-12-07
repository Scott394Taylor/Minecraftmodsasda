package com.aexm.colonyfreight.core;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.dispatch.DispatcherProfile;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Round-robin, time-budgeted colony scans (docs/06-performance.md).
 * <p>
 * Each server tick scans due colonies until {@code tickBudgetMicros} is used up. A colony with a Dispatcher is
 * due every {@link DispatcherProfile#intervalTicks()} ticks and may be reordered; without one it is due every
 * {@code scanIntervalTicks} and only the board/KPIs are refreshed. One colony scan is never split, so a single
 * very large colony can overrun the budget once per interval; the measured time is shown by /colonyfreight status.
 */
public final class FreightScheduler
{
    private static final Deque<IColony> QUEUE = new ArrayDeque<>();

    /** Total time spent in {@link #onServerTick} since start (nanoseconds); read by the benchmark harness. */
    private static long totalNanos;
    /** Server ticks counted in {@link #totalNanos}. */
    private static long ticks;
    /** Slowest single tick seen (nanoseconds). */
    private static long maxNanos;
    /** Ticks that took longer than the configured tick budget. */
    private static long overBudget;

    private FreightScheduler()
    {
    }

    public static void clear()
    {
        QUEUE.clear();
    }

    /** {total nanos, ticks, max nanos, ticks over budget} spent by Colony Freight on the server thread since the last reset. */
    public static long[] cost()
    {
        return new long[] {totalNanos, ticks, maxNanos, overBudget};
    }

    public static void resetCost()
    {
        totalNanos = 0;
        ticks = 0;
        maxNanos = 0;
        overBudget = 0;
    }

    public static void onServerTick(final ServerTickEvent.Post event)
    {
        final long t = System.nanoTime();
        try
        {
            tick(event);
        }
        finally
        {
            final long dt = System.nanoTime() - t;
            totalNanos += dt;
            ticks++;
            maxNanos = Math.max(maxNanos, dt);
            if (FreightConfig.loaded() && dt > FreightConfig.TICK_BUDGET_MICROS.get() * 1000L)
            {
                overBudget++;
            }
        }
    }

    private static void tick(final ServerTickEvent.Post event)
    {
        if (!FreightConfig.loaded() || !FreightConfig.ENABLED.get())
        {
            return;
        }
        final long now = event.getServer().overworld().getGameTime();
        final long budgetNanos = FreightConfig.TICK_BUDGET_MICROS.get() * 1000L;
        final long start = System.nanoTime();
        if (QUEUE.isEmpty())
        {
            QUEUE.addAll(IColonyManager.getInstance().getAllColonies());
        }
        int visited = 0;
        final int total = QUEUE.size();
        while (!QUEUE.isEmpty() && visited < total && System.nanoTime() - start < budgetNanos)
        {
            final IColony colony = QUEUE.pollFirst();
            visited++;
            if (colony == null || !colony.isActive())
            {
                continue;
            }
            final ColonyFreightData data = FreightState.data(colony);
            if (data == null)
            {
                continue;
            }
            if (now < data.nextStockTick && !data.districtsDirty && now < data.nextDistrictTick && now < data.nextScanTick)
            {
                continue;
            }
            PassProfile.begin();
            try
            {
                visit(colony, data, now);
            }
            finally
            {
                PassProfile.end();
            }
        }
    }

    /** Stock scan, district rebuild and Dispatcher scan of one colony, whichever are due. */
    private static void visit(final IColony colony, final ColonyFreightData data, final long now)
    {
        if (now >= data.nextStockTick)
        {
            try
            {
                StockService.tick(colony, data, now);
            }
            catch (final RuntimeException e)
            {
                data.nextStockTick = now + FreightConfig.STOCK_SCAN_TICKS.get();
                ColonyFreight.LOGGER.error("[colonyfreight] stock scan failed for colony {}", colony.getID(), e);
            }
            PassProfile.mark(PassProfile.Section.STOCK);
        }
        if (data.districtsDirty || now >= data.nextDistrictTick)
        {
            try
            {
                DistrictService.rebuild(colony, data, now);
            }
            catch (final RuntimeException e)
            {
                data.districtsDirty = false;
                data.nextDistrictTick = now + FreightConfig.DISTRICT_RECOMPUTE_TICKS.get();
                ColonyFreight.LOGGER.error("[colonyfreight] district rebuild failed for colony {}", colony.getID(), e);
            }
            PassProfile.mark(PassProfile.Section.DISTRICTS);
        }
        if (now < data.nextScanTick)
        {
            return;
        }
        final long t0 = System.nanoTime();
        try
        {
            final DispatcherProfile profile = DispatchService.profile(colony, data);
            final boolean plan = profile != null && data.enabled && DispatchService.dispatchActive(colony, data);
            data.lastReorders = DispatchService.scan(colony, data, now, plan);
            if (plan)
            {
                data.lastPlanTick = now;
            }
            data.nextScanTick = now + (plan ? profile.intervalTicks() : FreightConfig.SCAN_INTERVAL_TICKS.get());
        }
        catch (final RuntimeException e)
        {
            // Never let Colony Freight break a server tick; try again after the normal interval.
            data.nextScanTick = now + FreightConfig.SCAN_INTERVAL_TICKS.get();
            ColonyFreight.LOGGER.error("[colonyfreight] scan failed for colony {}", colony.getID(), e);
        }
        data.lastScanNanos = System.nanoTime() - t0;
    }
}
