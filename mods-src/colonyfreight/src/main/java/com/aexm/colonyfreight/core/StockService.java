package com.aexm.colonyfreight.core;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.api.event.FreightStockEvent;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.courier.CourierQueues;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.data.ZoneCategoriesLoader;
import com.aexm.colonyfreight.dispatch.FreightClock;
import com.aexm.colonyfreight.integration.Companions;
import com.aexm.colonyfreight.storage.Ledger;
import com.aexm.colonyfreight.storage.PlannedDemand;
import com.aexm.colonyfreight.storage.StockAdvice;
import com.aexm.colonyfreight.storage.StockFlow;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.workerbuildings.IWareHouse;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.requestable.deliveryman.Delivery;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.tileentities.AbstractTileEntityRack;
import com.minecolonies.api.util.WorldUtil;
import com.minecolonies.core.colony.buildings.modules.CourierAssignmentModule;
import com.minecolonies.core.colony.jobs.JobDeliveryman;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Phase 3, MineColonies-facing: reads Warehouse racks (through the API rack class), builds the Stock page report,
 * runs the daily cycle count and keeps the ledger within its age limit. Read-only towards MineColonies.
 */
public final class StockService
{

    /** Rack contents of every Warehouse of a colony, plus what couriers are carrying out of them. */
    public record Snapshot(List<StockAdvice.RackView> racks, Map<String, Integer> totals, Map<String, Integer> carried, boolean allLoaded)
    {
        public Map<String, Integer> totalsWithCarried()
        {
            final Map<String, Integer> out = new HashMap<>(totals);
            carried.forEach((k, v) -> out.merge(k, v, Integer::sum));
            return out;
        }
    }

    private StockService()
    {
    }

    public static String itemId(final ItemStack stack)
    {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    /** Every container position of every Warehouse in the colony. */
    public static Set<BlockPos> warehouseContainers(final IColony colony)
    {
        final Set<BlockPos> out = new HashSet<>();
        for (final IWareHouse wh : colony.getServerBuildingManager().getWareHouses())
        {
            out.addAll(wh.getContainers());
        }
        return out;
    }

    public static void tick(final IColony colony, final ColonyFreightData data, final long now)
    {
        data.nextStockTick = now + FreightConfig.STOCK_SCAN_TICKS.get();
        final long t0 = System.nanoTime();
        if (data.ledgerStartTick < 0)
        {
            data.ledgerStartTick = now;
            FreightState.markDirty();
        }
        data.ledger.setCapacity(FreightConfig.LEDGER_MAX_ENTRIES.get());
        final FreightClock clock = FreightClock.current();
        data.ledger.prune(now, clock.span(now, FreightConfig.LEDGER_MAX_DAYS.get()));

        final Snapshot snap = snapshot(colony, data);
        final long abcWindow = clock.span(now, FreightConfig.ABC_WINDOW_DAYS.get());
        final int deadDays = Math.min(FreightConfig.DEAD_STOCK_DAYS.get(), FreightConfig.LEDGER_MAX_DAYS.get());
        final long deadWindow = clock.span(now, deadDays);
        final boolean deadReady = clock.daysBetween(data.ledgerStartTick, now) >= deadDays;
        // Phase 5: a companion's planned demand (trade contracts) counts as picks, so contract items rank as movers
        // and are never called dead stock.
        final Map<String, Integer> planned = Companions.plannedDemand(colony);
        data.stockReport = StockAdvice.build(snap.racks(), ZoneCategoriesLoader::zoneFor,
            PlannedDemand.withPlanned(data.ledger.picksSince(now - abcWindow), planned, FreightConfig.ABC_WINDOW_DAYS.get(), PlannedDemand.ITEMS_PER_PICK),
            PlannedDemand.withPlanned(data.ledger.picksSince(now - deadWindow), planned, deadDays, PlannedDemand.ITEMS_PER_PICK),
            new StockAdvice.Settings(FreightConfig.OVERFLOW_FILL.get(), deadReady, 30));
        // Phase 6 KPI: Warehouse fill, the last read of the day counts.
        data.kpiDays.setFill(now, data.stockReport.usedSlots(), data.stockReport.totalSlots());

        // SP-3: the daily count follows the sun (was MineColonies' colony day, which skips days the colony sat inactive)
        final int day = (int) clock.day(now);
        if (FreightConfig.DAILY_COUNT.get() && day != data.lastCountDay && snap.allLoaded())
        {
            count(colony, data, snap, now, day);
        }
        data.lastStockNanos = System.nanoTime() - t0;
    }

    private static void count(final IColony colony, final ColonyFreightData data, final Snapshot snap, final long now, final int day)
    {
        final Map<String, Integer> stockNow = snap.totalsWithCarried();
        if (data.countBaseline != null)
        {
            final Map<String, Integer> unexplained = StockFlow.unexplained(data.countBaseline, stockNow, data.ledger.outQtySince(data.countBaselineTick));
            for (final Map.Entry<String, Integer> e : unexplained.entrySet())
            {
                data.addCountLine(new ColonyFreightData.CountLine(day, e.getKey(), e.getValue()));
                data.ledger.add(new Ledger.Entry(now, Ledger.Kind.COUNT, e.getKey(), e.getValue(), 0L, 0L, "", -1));
                data.kpiDays.addDiscrepancy(now, e.getValue());
                if (e.getValue() < 0)
                {
                    try
                    {
                        NeoForge.EVENT_BUS.post(new FreightStockEvent.Discrepancy(colony, e.getKey(), e.getValue(), day));
                    }
                    catch (final RuntimeException ex)
                    {
                        ColonyFreight.LOGGER.error("[colonyfreight] a listener failed on a stock discrepancy", ex);
                    }
                }
            }
        }
        // The ledger's view is reset to what was counted; no items are added or removed.
        data.countBaseline = stockNow;
        data.countBaselineTick = now;
        data.lastCountDay = day;
        FreightState.markDirty();
    }

    public static Snapshot snapshot(final IColony colony, final ColonyFreightData data)
    {
        final List<StockAdvice.RackView> racks = new ArrayList<>();
        final Map<String, Integer> totals = new HashMap<>();
        final Set<BlockPos> containers = new HashSet<>();
        boolean allLoaded = true;
        for (final IWareHouse wh : colony.getServerBuildingManager().getWareHouses())
        {
            for (final BlockPos pos : wh.getContainers())
            {
                containers.add(pos);
                if (!WorldUtil.isBlockLoaded(colony.getWorld(), pos))
                {
                    allLoaded = false;
                    continue;
                }
                final BlockEntity be = colony.getWorld().getBlockEntity(pos);
                if (!(be instanceof AbstractTileEntityRack rack))
                {
                    continue;
                }
                final IItemHandler inv = rack.getInventory();
                final Map<String, Integer> items = new HashMap<>();
                int used = 0;
                for (int slot = 0; slot < inv.getSlots(); slot++)
                {
                    final ItemStack stack = inv.getStackInSlot(slot);
                    if (stack.isEmpty())
                    {
                        continue;
                    }
                    used++;
                    items.merge(itemId(stack), stack.getCount(), Integer::sum);
                }
                items.forEach((k, v) -> totals.merge(k, v, Integer::sum));
                racks.add(new StockAdvice.RackView(pos.asLong(), data.rackZones.get(pos.asLong()), items, used, inv.getSlots()));
            }
        }
        return new Snapshot(racks, totals, carried(colony, containers), allLoaded);
    }

    /** Items couriers have picked up out of Warehouse racks and not delivered yet (their ongoing deliveries). */
    private static Map<String, Integer> carried(final IColony colony, final Set<BlockPos> containers)
    {
        final Map<String, Integer> out = new HashMap<>();
        for (final IWareHouse wh : colony.getServerBuildingManager().getWareHouses())
        {
            final CourierAssignmentModule couriers = wh.getModule(CourierAssignmentModule.class);
            if (couriers == null)
            {
                continue;
            }
            for (final ICitizenData c : couriers.getAssignedCitizen())
            {
                if (!(c.getJob() instanceof JobDeliveryman job))
                {
                    continue;
                }
                final var store = CourierQueues.store(colony, c.getId(), job);
                if (store == null)
                {
                    continue;
                }
                for (final IToken<?> t : store.getOngoingDeliveries())
                {
                    final IRequest<?> r = colony.getRequestManager().getRequestForToken(t);
                    if (r != null && r.getRequest() instanceof Delivery d && containers.contains(d.getStart().getInDimensionLocation()))
                    {
                        out.merge(itemId(d.getStack()), d.getStack().getCount(), Integer::sum);
                    }
                }
            }
        }
        return out;
    }
}
