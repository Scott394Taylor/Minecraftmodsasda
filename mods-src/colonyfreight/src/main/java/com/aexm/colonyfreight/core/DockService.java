package com.aexm.colonyfreight.core;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.building.BuildingFreightDock;
import com.aexm.colonyfreight.building.DockModule;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.network.DockPlanner;
import com.aexm.colonyfreight.storage.Ledger;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.tileentities.AbstractTileEntityRack;
import com.minecolonies.api.util.WorldUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Phase 5, MineColonies-facing: Freight Dock lookups and receiving (docs/02 section 9).
 * <p>
 * {@link #receive} is the one entry point for inbound freight: the public API, companion mods over IMC
 * ({@code integration.Companions}) and {@code /colonyfreight dock receive} all use it. It puts the cargo into the
 * colony's built Docks in {@link DockPlanner#receivingOrder} order, logs each item in the ledger as received, and
 * asks for a put-away pickup at once. It returns what did not fit (or everything when there is no Dock), so the
 * caller keeps its own fallback. Server thread only.
 */
public final class DockService
{
    private static boolean warnedThread;

    private DockService()
    {
    }

    public static List<BuildingFreightDock> docks(final IColony colony)
    {
        final List<BuildingFreightDock> out = new ArrayList<>();
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b instanceof BuildingFreightDock d)
            {
                out.add(d);
            }
        }
        out.sort(Comparator.comparingLong(d -> d.getID().asLong()));
        return out;
    }

    /** True when the colony has at least one built Freight Dock. */
    public static boolean hasDock(final IColony colony)
    {
        for (final BuildingFreightDock d : docks(colony))
        {
            if (d.getBuildingLevel() >= 1)
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Puts freight into the colony's Docks.
     *
     * @param cargo  stacks to receive; they are copied, the caller's stacks are not changed
     * @param source short label for the ledger and the Dock tab ("colonytrade", "player", a nation's name)
     * @return copies of what did not fit; all of the cargo when the colony has no built Dock, receiving is off
     *     in the config, or this is not the server thread
     */
    public static List<ItemStack> receive(final IColony colony, final List<ItemStack> cargo, final String source)
    {
        final List<ItemStack> left = new ArrayList<>();
        for (final ItemStack s : cargo)
        {
            if (s != null && !s.isEmpty())
            {
                left.add(s.copy());
            }
        }
        if (left.isEmpty() || !FreightConfig.loaded() || !FreightConfig.DOCKS_RECEIVE.get())
        {
            return left;
        }
        final Level level = colony.getWorld();
        if (level == null || level.isClientSide)
        {
            return left;
        }
        final MinecraftServer server = level.getServer();
        if (server != null && !server.isSameThread())
        {
            if (!warnedThread)
            {
                warnedThread = true;
                ColonyFreight.LOGGER.warn("[colonyfreight] freight from '{}' was handed over off the server thread and was refused", source);
            }
            return left;
        }

        final Map<Long, BuildingFreightDock> byId = new HashMap<>();
        final List<DockPlanner.Dock> views = new ArrayList<>();
        for (final BuildingFreightDock d : docks(colony))
        {
            final DepotService.Contents c = DepotService.contents(colony, d.getContainers());
            byId.put(d.getID().asLong(), d);
            views.add(new DockPlanner.Dock(d.getID().asLong(), d.getBuildingLevel(), c.usedSlots(), c.slots()));
        }

        final ColonyFreightData data = FreightState.data(colony);
        final long now = level.getGameTime();
        final String label = source == null || source.isBlank() ? "unknown" : source;
        for (final DockPlanner.Dock view : DockPlanner.receivingOrder(views))
        {
            if (left.isEmpty())
            {
                break;
            }
            final BuildingFreightDock dock = byId.get(view.id());
            int accepted = 0;
            final List<ItemStack> next = new ArrayList<>();
            for (final ItemStack stack : left)
            {
                final ItemStack rest = insert(level, dock, stack);
                final int put = stack.getCount() - rest.getCount();
                if (put > 0)
                {
                    accepted += put;
                    if (data != null)
                    {
                        data.ledger.add(new Ledger.Entry(now, Ledger.Kind.IN, StockService.itemId(stack), put, 0L, dock.getID().asLong(), label, -1));
                    }
                }
                if (!rest.isEmpty())
                {
                    next.add(rest);
                }
            }
            left.clear();
            left.addAll(next);
            if (accepted > 0)
            {
                final DockModule module = dock.dockModule();
                if (module != null)
                {
                    module.noteArrival(now, label, accepted, count(left));
                    module.update(colony);
                }
                if (data != null)
                {
                    FreightState.markDirty();
                }
            }
        }
        return left;
    }

    private static ItemStack insert(final Level level, final BuildingFreightDock dock, final ItemStack stack)
    {
        ItemStack rest = stack.copy();
        for (final BlockPos pos : dock.getContainers())
        {
            if (rest.isEmpty())
            {
                break;
            }
            if (!WorldUtil.isBlockLoaded(level, pos))
            {
                continue;
            }
            final BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof AbstractTileEntityRack rack)
            {
                rest = ItemHandlerHelper.insertItemStacked(rack.getInventory(), rest, false);
            }
        }
        return rest;
    }

    private static int count(final List<ItemStack> stacks)
    {
        int n = 0;
        for (final ItemStack s : stacks)
        {
            n += s.getCount();
        }
        return n;
    }
}
