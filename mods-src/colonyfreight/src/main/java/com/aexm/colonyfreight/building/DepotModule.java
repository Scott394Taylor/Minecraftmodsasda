package com.aexm.colonyfreight.building;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.core.DepotService;
import com.aexm.colonyfreight.core.DistrictService;
import com.aexm.colonyfreight.core.FreightState;
import com.aexm.colonyfreight.core.StockService;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.dispatch.FreightClock;
import com.aexm.colonyfreight.network.DemandStats;
import com.aexm.colonyfreight.network.ForwardStockPlanner;
import com.aexm.colonyfreight.network.Replenishment;
import com.google.common.reflect.TypeToken;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.modules.AbstractBuildingModule;
import com.minecolonies.api.colony.buildings.modules.IAltersRequiredItems;
import com.minecolonies.api.colony.buildings.modules.ICreatesResolversModule;
import com.minecolonies.api.colony.buildings.modules.IPersistentModule;
import com.minecolonies.api.colony.buildings.modules.ITickingModule;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.request.RequestState;
import com.minecolonies.api.colony.requestsystem.requestable.Stack;
import com.minecolonies.api.colony.requestsystem.resolver.IRequestResolver;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.util.constant.TypeConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.apache.logging.log4j.util.TriConsumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * The Depot's server module (docs/02 section 3): forward-stock rules, replenishment and the request resolver.
 * <ul>
 *     <li>Rules: the player's (command {@code /colonyfreight depot stock}) plus automatic ones from district demand
 *     ({@link ForwardStockPlanner}), unless the player turned automatic stocking off for this Depot.</li>
 *     <li>Every {@code depotTicks} it compares each rule with what the racks hold and the open order, and places at
 *     most one order per item ({@link Replenishment}): a normal MineColonies item request from the Depot, which the
 *     Warehouse resolves and couriers deliver. Orders never exceed what the Warehouses hold.</li>
 *     <li>Lead time is measured from when an order is first seen until it is no longer open.</li>
 * </ul>
 * Saved with the building: the player's rules, exclusions, the auto switch and the measured lead time.
 */
public class DepotModule extends AbstractBuildingModule implements IPersistentModule, ITickingModule, ICreatesResolversModule, IAltersRequiredItems
{
    /** One row of the Depot tab. */
    public record Line(String item, boolean manual, int min, int max, int onHand, int inTransit, Replenishment.Action action, boolean urgent)
    {
    }

    private final Map<String, ForwardStockPlanner.Rule> manual = new TreeMap<>();
    private final Set<String> excluded = new TreeSet<>();
    private boolean auto = true;
    private double leadDays = -1;

    // Runtime only.
    private Map<String, ForwardStockPlanner.Rule> autoRules = Map.of();
    private final Map<String, Line> lines = new LinkedHashMap<>();
    private final Map<IToken<?>, Long> ordersSeen = new HashMap<>();
    private String district = "";
    private boolean active;
    private int slots;
    private int usedSlots;
    private long nextTick;

    // ---------------------------------------------------------------- player rules (commands)

    public Map<String, ForwardStockPlanner.Rule> manualRules()
    {
        return Map.copyOf(manual);
    }

    public Map<String, ForwardStockPlanner.Rule> autoRules()
    {
        return autoRules;
    }

    public Set<String> excluded()
    {
        return Set.copyOf(excluded);
    }

    public boolean auto()
    {
        return auto;
    }

    public String district()
    {
        return district;
    }

    public boolean active()
    {
        return active;
    }

    public double leadDays()
    {
        return leadDays < 0 ? FreightConfig.DEPOT_DEFAULT_LEAD_DAYS.get() : leadDays;
    }

    public boolean leadMeasured()
    {
        return leadDays >= 0;
    }

    public List<Line> lines()
    {
        return List.copyOf(lines.values());
    }

    public void setRule(final String item, final int min, final int max)
    {
        manual.put(item, new ForwardStockPlanner.Rule(min, max));
        excluded.remove(item);
        nextTick = 0;
        markDirty();
    }

    /** Removes the player's rule and keeps the item out of automatic stocking too. */
    public void exclude(final String item)
    {
        manual.remove(item);
        excluded.add(item);
        nextTick = 0;
        markDirty();
    }

    public void include(final String item)
    {
        excluded.remove(item);
        nextTick = 0;
        markDirty();
    }

    public void setAuto(final boolean on)
    {
        auto = on;
        nextTick = 0;
        markDirty();
    }

    /** True when the Depot's last check said this item is below half of its minimum (Normal instead of Low). */
    public boolean isUrgent(final String item)
    {
        final Line l = lines.get(item);
        return l != null && l.urgent();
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
        nextTick = now + FreightConfig.DEPOT_TICKS.get();
        try
        {
            update(colony, now);
        }
        catch (final RuntimeException e)
        {
            ColonyFreight.LOGGER.error("[colonyfreight] Depot update failed at {}", building.getID(), e);
        }
    }

    private void update(final IColony colony, final long now)
    {
        final ColonyFreightData data = FreightState.data(colony);
        if (data == null || !(building instanceof BuildingDepot depot))
        {
            return;
        }
        DistrictService.plan(colony, data, now);
        final String d = DistrictService.districtOf(data, building.getID());
        district = d == null ? "" : d;
        active = building.getBuildingLevel() >= 1 && DepotService.isActive(colony, data, depot);
        final DepotService.Contents contents = DepotService.contents(colony, building.getContainers());
        slots = contents.slots();
        usedSlots = contents.usedSlots();
        final Map<String, Integer> open = trackOrders(colony, now);

        final Map<String, Line> next = new LinkedHashMap<>();
        if (!active || !FreightConfig.DEPOTS_RESTOCK.get())
        {
            autoRules = Map.of();
            for (final Map.Entry<String, ForwardStockPlanner.Rule> e : manual.entrySet())
            {
                next.put(e.getKey(), new Line(e.getKey(), true, e.getValue().min(), e.getValue().max(),
                    contents.totals().getOrDefault(e.getKey(), 0), open.getOrDefault(e.getKey(), 0), Replenishment.Action.STOCKED, false));
            }
            publish(next);
            return;
        }

        final int days = FreightConfig.DEMAND_DAYS.get();
        final Map<String, DemandStats.Demand> demand = DistrictService.demand(colony, data, district, now, days);
        final Map<String, Integer> stackSizes = new HashMap<>();
        for (final String id : demand.keySet())
        {
            stackSizes.put(id, stackSize(id));
        }
        for (final String id : manual.keySet())
        {
            stackSizes.put(id, stackSize(id));
        }
        autoRules = auto
            ? ForwardStockPlanner.plan(demand, stackSizes, manual, excluded, slots, new ForwardStockPlanner.Settings(
                FreightConfig.DEPOT_COVER_DAYS.get(), FreightConfig.DEPOT_MIN_DAILY.get(), FreightConfig.DEPOT_MAX_AUTO_ITEMS.get(),
                FreightConfig.DEPOT_FILL_LIMIT.get()))
            : Map.of();

        final Map<String, ForwardStockPlanner.Rule> all = new LinkedHashMap<>(manual);
        autoRules.forEach(all::putIfAbsent);
        final Map<String, Integer> dc = all.isEmpty() ? Map.of() : DepotService.distributionCenterTotals(colony);
        final Replenishment.Settings settings = new Replenishment.Settings(FreightConfig.DEPOT_SAFETY_Z.get(), FreightConfig.DEPOT_ROUND_UP.get());
        for (final Map.Entry<String, ForwardStockPlanner.Rule> e : all.entrySet())
        {
            final String id = e.getKey();
            final ForwardStockPlanner.Rule r = e.getValue();
            final int onHand = contents.totals().getOrDefault(id, 0);
            final boolean hasOrder = open.containsKey(id);
            int inTransit = open.getOrDefault(id, 0);
            final Replenishment.Decision decision = Replenishment.decide(r.min(), r.max(), onHand, inTransit, hasOrder,
                demand.getOrDefault(id, DemandStats.Demand.NONE), leadDays(), stackSizes.getOrDefault(id, 64), dc.getOrDefault(id, 0), settings);
            if (decision.action() == Replenishment.Action.ORDER && order(id, decision.qty()))
            {
                inTransit = decision.qty();
            }
            next.put(id, new Line(id, manual.containsKey(id), r.min(), r.max(), onHand, inTransit, decision.action(), decision.urgent()));
        }
        publish(next);
    }

    private void publish(final Map<String, Line> next)
    {
        if (!next.equals(lines))
        {
            lines.clear();
            lines.putAll(next);
            markDirty();
        }
    }

    /** Open replenishment orders by item id (all open Stack requests of the Depot; nothing else in it asks for items). */
    private Map<String, Integer> trackOrders(final IColony colony, final long now)
    {
        final Map<String, Integer> open = new HashMap<>();
        final Set<IToken<?>> current = new HashSet<>();
        for (final IRequest<? extends Stack> r : building.getOpenRequestsOfType(-1, TypeToken.of(Stack.class)))
        {
            current.add(r.getId());
            ordersSeen.putIfAbsent(r.getId(), now);
            open.merge(StockService.itemId(r.getRequest().getStack()), r.getRequest().getCount(), Integer::sum);
        }
        final List<IToken<?>> gone = new ArrayList<>();
        for (final Map.Entry<IToken<?>, Long> e : ordersSeen.entrySet())
        {
            if (!current.contains(e.getKey()))
            {
                gone.add(e.getKey());
                if (finishedOk(colony, e.getKey()))
                {
                    final double days = FreightClock.current().daysBetween(e.getValue(), now);
                    leadDays = leadDays < 0 ? days : 0.7 * leadDays + 0.3 * days;
                }
            }
        }
        gone.forEach(ordersSeen::remove);
        return open;
    }

    private static boolean finishedOk(final IColony colony, final IToken<?> token)
    {
        try
        {
            final IRequest<?> r = colony.getRequestManager().getRequestForToken(token);
            return r == null || (r.getState() != RequestState.CANCELLED && r.getState() != RequestState.FAILED);
        }
        catch (final IllegalArgumentException e)
        {
            // Already cleaned up by MineColonies: received and gone.
            return true;
        }
    }

    private boolean order(final String id, final int qty)
    {
        final Item item = item(id);
        if (item == null || qty <= 0)
        {
            return false;
        }
        // At least one item may resolve it, so a Warehouse short by a few still sends what it has (never crafters:
        // the order is capped at what the Warehouses hold, and the Warehouse resolver is tried first).
        final Stack stack = new Stack(new ItemStack(item), true, true, ItemStack.EMPTY, qty, 1, false);
        building.createRequest(stack, false);
        return true;
    }

    @Nullable
    private static Item item(final String id)
    {
        final ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null)
        {
            return null;
        }
        final Item item = BuiltInRegistries.ITEM.get(rl);
        return item == Items.AIR ? null : item;
    }

    private static int stackSize(final String id)
    {
        final Item item = item(id);
        return item == null ? 64 : new ItemStack(item).getMaxStackSize();
    }

    @Override
    public List<IRequestResolver<?>> createResolvers()
    {
        if (!DepotRequestResolverFactory.registered())
        {
            return List.of();
        }
        return List.of(new DepotRequestResolver(building.getRequester().getLocation(),
            building.getColony().getRequestManager().getFactoryController().getNewInstance(TypeConstants.ITOKEN)));
    }

    @Override
    public void alterItemsToBeKept(final TriConsumer<Predicate<ItemStack>, Integer, Boolean> consumer)
    {
        final Map<String, ForwardStockPlanner.Rule> all = new LinkedHashMap<>(manual);
        autoRules.forEach(all::putIfAbsent);
        for (final Map.Entry<String, ForwardStockPlanner.Rule> e : all.entrySet())
        {
            final String id = e.getKey();
            consumer.accept(stack -> id.equals(StockService.itemId(stack)), e.getValue().max(), false);
        }
    }

    // ---------------------------------------------------------------- save and view

    @Override
    public void serializeNBT(@NotNull final HolderLookup.Provider provider, final CompoundTag compound)
    {
        final ListTag rules = new ListTag();
        manual.forEach((id, r) -> {
            final CompoundTag t = new CompoundTag();
            t.putString("i", id);
            t.putInt("min", r.min());
            t.putInt("max", r.max());
            rules.add(t);
        });
        compound.put("rules", rules);
        final ListTag ex = new ListTag();
        excluded.forEach(id -> ex.add(StringTag.valueOf(id)));
        compound.put("excluded", ex);
        compound.putBoolean("auto", auto);
        compound.putDouble("lead", leadDays);
    }

    @Override
    public void deserializeNBT(@NotNull final HolderLookup.Provider provider, final CompoundTag compound)
    {
        manual.clear();
        final ListTag rules = compound.getList("rules", Tag.TAG_COMPOUND);
        for (int i = 0; i < rules.size(); i++)
        {
            final CompoundTag t = rules.getCompound(i);
            final int min = t.getInt("min");
            final int max = t.getInt("max");
            if (!t.getString("i").isEmpty() && min >= 0 && max >= min)
            {
                manual.put(t.getString("i"), new ForwardStockPlanner.Rule(min, max));
            }
        }
        excluded.clear();
        final ListTag ex = compound.getList("excluded", Tag.TAG_STRING);
        for (int i = 0; i < ex.size(); i++)
        {
            excluded.add(ex.getString(i));
        }
        auto = !compound.contains("auto") || compound.getBoolean("auto");
        leadDays = compound.contains("lead") ? compound.getDouble("lead") : -1;
    }

    @Override
    public void serializeToView(@NotNull final RegistryFriendlyByteBuf buf)
    {
        buf.writeUtf(district);
        buf.writeBoolean(active);
        buf.writeBoolean(auto);
        buf.writeDouble(leadDays());
        buf.writeBoolean(leadMeasured());
        buf.writeInt(slots);
        buf.writeInt(usedSlots);
        buf.writeInt(excluded.size());
        final List<Line> list = new ArrayList<>(lines.values());
        buf.writeInt(list.size());
        for (final Line l : list)
        {
            buf.writeUtf(l.item());
            buf.writeBoolean(l.manual());
            buf.writeInt(l.min());
            buf.writeInt(l.max());
            buf.writeInt(l.onHand());
            buf.writeInt(l.inTransit());
            buf.writeUtf(l.action().name());
            buf.writeBoolean(l.urgent());
        }
    }
}
