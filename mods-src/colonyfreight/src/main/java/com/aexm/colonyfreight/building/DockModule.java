package com.aexm.colonyfreight.building;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.core.DepotService;
import com.aexm.colonyfreight.network.DockPlanner;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.modules.AbstractBuildingModule;
import com.minecolonies.api.colony.buildings.modules.IPersistentModule;
import com.minecolonies.api.colony.buildings.modules.ITickingModule;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.util.constant.TypeConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import static com.minecolonies.api.colony.requestsystem.requestable.deliveryman.AbstractDeliverymanRequestable.getMaxBuildingPriority;

/**
 * The Freight Dock's server module (docs/02 section 9).
 * <ul>
 *     <li>Staging: whatever is in the Dock's racks (and hut block) is staged freight. It arrives through
 *     {@code core.DockService#receive} (companion caravans, the API, {@code /colonyfreight dock receive}) or by hand,
 *     hoppers or Create funnels.</li>
 *     <li>Put-away: every {@code dockTicks}, if freight is staged and the Dock has no open pickup, it asks MineColonies
 *     for one ({@code IBuilding#createPickupRequest}, like the Stash). A courier then empties the Dock into the
 *     Warehouse, as many trips as it takes. The task board shows these pickups as "put away".</li>
 *     <li>Once, when the Dock is first ticked, it sets its MineColonies pickup priority to the maximum, so the
 *     pickup is due the same day (MineColonies delays low-priority pickups by days). The player can lower it again.</li>
 * </ul>
 * Saved with the building: the last arrivals and whether the pickup priority was set.
 */
public class DockModule extends AbstractBuildingModule implements IPersistentModule, ITickingModule
{
    /** One logged arrival. */
    public record Arrival(long tick, String source, int items, int left)
    {
    }

    /** One staged item for the tab. */
    public record Staged(String item, int qty)
    {
    }

    private static final int MAX_ARRIVALS = 8;
    private static final int MAX_STAGED_LINES = 24;

    private final Deque<Arrival> arrivals = new ArrayDeque<>();
    private boolean prioritySet;

    // Runtime only.
    private int slots;
    private int usedSlots;
    private int stagedItems;
    private boolean full;
    private boolean pickupOpen;
    private final List<Staged> staged = new ArrayList<>();
    private long nextTick;

    public int slots()
    {
        return slots;
    }

    public int usedSlots()
    {
        return usedSlots;
    }

    public int stagedItems()
    {
        return stagedItems;
    }

    /** True when the Dock's racks are at or above {@code dockUrgentFill}: put-away is High then. */
    public boolean isFull()
    {
        return full;
    }

    public boolean pickupOpen()
    {
        return pickupOpen;
    }

    public List<Staged> staged()
    {
        return List.copyOf(staged);
    }

    public List<Arrival> arrivals()
    {
        return List.copyOf(arrivals);
    }

    /** Called by DockService after freight was put into this Dock. */
    public void noteArrival(final long tick, final String source, final int items, final int left)
    {
        arrivals.addFirst(new Arrival(tick, source, items, left));
        while (arrivals.size() > MAX_ARRIVALS)
        {
            arrivals.removeLast();
        }
        nextTick = 0;
        markDirty();
    }

    // ---------------------------------------------------------------- MineColonies hooks

    @Override
    public void onColonyTick(@NotNull final IColony colony)
    {
        if (!FreightConfig.loaded() || colony.getWorld() == null || colony.getWorld().isClientSide)
        {
            return;
        }
        final long now = colony.getWorld().getGameTime();
        if (now < nextTick)
        {
            return;
        }
        nextTick = now + FreightConfig.DOCK_TICKS.get();
        try
        {
            update(colony);
        }
        catch (final RuntimeException e)
        {
            ColonyFreight.LOGGER.error("[colonyfreight] Freight Dock update failed at {}", building.getID(), e);
        }
    }

    /** Re-reads the racks and asks for a put-away pickup when freight is staged. Also called right after an arrival. */
    public void update(final IColony colony)
    {
        final DepotService.Contents contents = DepotService.contents(colony, building.getContainers());
        slots = contents.slots();
        usedSlots = contents.usedSlots();
        stagedItems = 0;
        staged.clear();
        final List<Map.Entry<String, Integer>> sorted = new ArrayList<>(contents.totals().entrySet());
        sorted.sort((a, b) -> b.getValue() - a.getValue());
        for (final Map.Entry<String, Integer> e : sorted)
        {
            stagedItems += e.getValue();
            if (staged.size() < MAX_STAGED_LINES)
            {
                staged.add(new Staged(e.getKey(), e.getValue()));
            }
        }
        full = DockPlanner.full(usedSlots, slots, FreightConfig.DOCK_URGENT_FILL.get());
        pickupOpen = hasOpenPickup();

        if (building.getBuildingLevel() < 1 || !FreightConfig.DOCKS_PUT_AWAY.get())
        {
            return;
        }
        if (!prioritySet)
        {
            building.alterPickUpPriority(getMaxBuildingPriority(false));
            prioritySet = true;
            markDirty();
        }
        if (stagedItems > 0 && !pickupOpen)
        {
            // MineColonies: one open pickup per building; a courier keeps emptying the Dock until it is done.
            building.createPickupRequest(stagedItems, FreightConfig.DOCK_FORCE_PICKUP.get());
            pickupOpen = hasOpenPickup();
        }
    }

    private boolean hasOpenPickup()
    {
        final Collection<IToken<?>> open = building.getOpenRequestsByRequestableType().get(TypeConstants.PICKUP);
        return open != null && !open.isEmpty();
    }

    // ---------------------------------------------------------------- save and view

    @Override
    public void serializeNBT(@NotNull final HolderLookup.Provider provider, final CompoundTag compound)
    {
        final ListTag list = new ListTag();
        for (final Arrival a : arrivals)
        {
            final CompoundTag t = new CompoundTag();
            t.putLong("t", a.tick());
            t.putString("s", a.source());
            t.putInt("n", a.items());
            t.putInt("l", a.left());
            list.add(t);
        }
        compound.put("arrivals", list);
        compound.putBoolean("prio", prioritySet);
    }

    @Override
    public void deserializeNBT(@NotNull final HolderLookup.Provider provider, final CompoundTag compound)
    {
        arrivals.clear();
        final ListTag list = compound.getList("arrivals", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && arrivals.size() < MAX_ARRIVALS; i++)
        {
            final CompoundTag t = list.getCompound(i);
            arrivals.addLast(new Arrival(t.getLong("t"), t.getString("s"), t.getInt("n"), t.getInt("l")));
        }
        prioritySet = compound.getBoolean("prio");
    }

    @Override
    public void serializeToView(@NotNull final RegistryFriendlyByteBuf buf)
    {
        buf.writeInt(slots);
        buf.writeInt(usedSlots);
        buf.writeInt(stagedItems);
        buf.writeBoolean(full);
        buf.writeBoolean(pickupOpen);
        final long now = building.getColony().getWorld() == null ? 0 : building.getColony().getWorld().getGameTime();
        buf.writeInt(staged.size());
        for (final Staged s : staged)
        {
            buf.writeUtf(s.item());
            buf.writeInt(s.qty());
        }
        buf.writeInt(arrivals.size());
        for (final Arrival a : arrivals)
        {
            buf.writeLong(Math.max(0, now - a.tick()));
            buf.writeUtf(a.source());
            buf.writeInt(a.items());
            buf.writeInt(a.left());
        }
    }
}
