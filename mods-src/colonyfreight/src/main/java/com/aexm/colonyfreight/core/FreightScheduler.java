package com.aexm.colonyfreight.core;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.data.FreightSavedData;
import com.aexm.colonyfreight.dispatch.DispatcherProfile;
import com.aexm.colonyfreight.dispatch.FreightClock;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Round-robin, time-budgeted colony scans (docs/06-performance.md).
 * <p>
 * Each server tick works on due colonies until {@code tickBudgetMicros} is used up. A colony with a Dispatcher is
 * due every {@link DispatcherProfile#intervalTicks()} ticks and may be reordered; without one it is due every
 * {@code scanIntervalTicks} and only the board/KPIs are refreshed. A scan is a {@link DispatchService.Pass} of small
 * steps: a tick runs steps while budget is left and the next tick resumes the pass, so the budget is only passed by
 * the one unit of work a visit always does (a stock scan, a district rebuild or one step). The measured time per
 * pass is shown by /colonyfreight status.
 */
public final class FreightScheduler
{
    private static final Deque<IColony> QUEUE = new ArrayDeque<>();
    /** Unfinished Dispatcher passes, per colony key. */
    private static final Map<String, DispatchService.Pass> PASSES = new HashMap<>();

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
        PASSES.clear();
        FreightClock.use(null);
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
        if (!FreightConfig.loaded())
        {
            return;
        }
        // SP-3: Colony Freight's days follow the sun; read the overworld clock every tick, even while switched off
        final ServerLevel overworld = event.getServer().overworld();
        final long now = overworld.getGameTime();
        final FreightSavedData saved = FreightSavedData.get(event.getServer());
        FreightClock.use(saved.clock());
        if (saved.clock().observe(now, overworld.getDayTime()))
        {
            saved.setDirty();
        }
        if (!FreightConfig.ENABLED.get())
        {
            return;
        }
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
            final String key = FreightState.key(colony);
            if (now < data.nextStockTick && !data.districtsDirty && now < data.nextDistrictTick && now < data.nextScanTick
                && !PASSES.containsKey(key))
            {
                continue;
            }
            PassProfile.begin();
            try
            {
                visit(colony, data, key, now, start + budgetNanos);
            }
            finally
            {
                PassProfile.end();
            }
        }
    }

    /**
     * Stock scan, district rebuild and Dispatcher pass steps of one colony, whichever are due. The first unit of work
     * always runs (so every colony progresses); each later one only while {@code deadline} is not reached.
     */
    private static void visit(final IColony colony, final ColonyFreightData data, final String key, final long now, final long deadline)
    {
        boolean worked = false;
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
            worked = true;
        }
        if ((data.districtsDirty || now >= data.nextDistrictTick) && (!worked || System.nanoTime() < deadline))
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
            worked = true;
        }
        if (worked && System.nanoTime() >= deadline)
        {
            return;
        }
        DispatchService.Pass pass = PASSES.get(key);
        if (pass != null && now - pass.startTick() > DispatchService.MAX_PASS_AGE_TICKS)
        {
            // The colony was unloaded or starved of budget mid-pass: what it planned is stale, start again.
            PASSES.remove(key);
            pass = null;
        }
        if (pass == null)
        {
            if (now < data.nextScanTick)
            {
                return;
            }
            final DispatcherProfile profile = DispatchService.profile(colony, data);
            final boolean plan = profile != null && data.enabled && DispatchService.dispatchActive(colony, data);
            if (plan)
            {
                data.lastPlanTick = now;
            }
            data.nextScanTick = now + (plan ? profile.intervalTicks() : FreightConfig.SCAN_INTERVAL_TICKS.get());
            pass = DispatchService.start(colony, data, now, plan);
            PASSES.put(key, pass);
        }
        try
        {
            if (pass.run(deadline))
            {
                PASSES.remove(key);
                data.lastReorders = pass.reordered();
                data.lastScanNanos = pass.workNanos();
            }
        }
        catch (final RuntimeException e)
        {
            // Never let Colony Freight break a server tick; try again after the normal interval.
            PASSES.remove(key);
            data.nextScanTick = now + FreightConfig.SCAN_INTERVAL_TICKS.get();
            ColonyFreight.LOGGER.error("[colonyfreight] scan failed for colony {}", colony.getID(), e);
        }
    }
}
