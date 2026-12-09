package com.aexm.colonytrade.supply;

import com.aexm.colonytrade.ColonyTrade;
import com.aexm.colonytrade.ColonyTradeConfig;
import com.aexm.colonytrade.OwnedColonies;
import com.aexm.colonytrade.entity.CaravanTrader;
import com.aexm.colonytrade.server.WarehouseStorage;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.requestsystem.manager.IRequestManager;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.requestable.IDeliverable;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Runs passive supply routes.
 * <p>
 * Every {@code dispatchIntervalSeconds}, each enabled route with no caravan on the road looks at what the receiving
 * colony's workers are waiting for (open requests MineColonies could not fill from its own warehouse, i.e. the ones
 * handed to the player or queued for retry). Whatever the supplier's warehouse holds of that is loaded onto one
 * caravan, which can carry any amount.
 * <p>
 * The caravan then travels for {@code distance / blocksPerDay} Minecraft days (1 day per 1000 blocks by default).
 * The travel clock follows the time of day, so sleeping through the night also moves caravans forward; if the
 * daylight cycle is switched off it falls back to real ticks. On arrival the cargo goes into the receiver's
 * warehouse and MineColonies is told so its couriers deliver it to whoever asked.
 */
public final class SupplyService
{
    private static final int CLOCK_STEP = 20;

    private static long lastDayTime  = -1;
    private static long lastGameTime = -1;

    private SupplyService()
    {
    }

    public static void onServerTick(final ServerTickEvent.Post event)
    {
        final MinecraftServer server = event.getServer();
        final ServerLevel overworld = server.overworld();
        final long gameTime = overworld.getGameTime();
        if (gameTime % CLOCK_STEP != 0)
        {
            return;
        }

        final long dayTime = overworld.getDayTime();
        long delta = CLOCK_STEP;
        if (lastGameTime >= 0 && gameTime > lastGameTime && gameTime - lastGameTime <= 10L * CLOCK_STEP)
        {
            final long gameDelta = gameTime - lastGameTime;
            final long dayDelta = dayTime - lastDayTime;
            // Sleeping makes the time of day jump forward; caravans travel during that skipped time too.
            delta = Math.max(gameDelta, Math.min(dayDelta, 24_000L));
        }
        lastGameTime = gameTime;
        lastDayTime = dayTime;

        try
        {
            final SupplyData data = SupplyData.get(server);
            advanceCaravans(server, data, (int) delta);
            if (ColonyTradeConfig.ENABLE_SUPPLY_ROUTES.get())
            {
                checkRoutes(server, data);
            }
        }
        catch (final RuntimeException e)
        {
            ColonyTrade.LOGGER.error("[colonytrade] supply route tick failed", e);
        }
    }

    // ------------------------------------------------------------------ travelling

    private static void advanceCaravans(final MinecraftServer server, final SupplyData data, final int delta)
    {
        if (data.caravans.isEmpty())
        {
            return;
        }
        final Iterator<Caravan> it = data.caravans.iterator();
        while (it.hasNext())
        {
            final Caravan caravan = it.next();
            caravan.remainingTicks -= delta;
            if (caravan.remainingTicks <= 0 && arrive(server, caravan))
            {
                it.remove();
            }
        }
        data.setDirty();
    }

    /**
     * @return true if the caravan is finished (delivered, or its destination no longer exists).
     */
    private static boolean arrive(final MinecraftServer server, final Caravan caravan)
    {
        final IColony receiver = caravan.receiver.resolve();
        final IColony supplier = caravan.supplier.resolve();
        final IColony target = receiver != null ? receiver : supplier;
        if (target == null)
        {
            ColonyTrade.LOGGER.warn("[colonytrade] caravan {} lost: both colonies are gone; {} items discarded", caravan.id, caravan.itemCount());
            return true;
        }
        final ServerLevel level = server.getLevel(target.getDimension());
        if (level == null)
        {
            return false; // dimension not loaded right now, try again later
        }

        final WarehouseStorage storage = WarehouseStorage.of(target, level);
        final List<ItemStack> delivered = new ArrayList<>();
        int dropped = 0;
        for (final ItemStack stack : caravan.cargo)
        {
            final ItemStack rest = storage == null ? stack.copy() : storage.insert(stack.copy());
            if (rest.getCount() < stack.getCount())
            {
                delivered.add(stack.copyWithCount(stack.getCount() - rest.getCount()));
            }
            if (!rest.isEmpty())
            {
                final BlockPos at = target.getCenter();
                level.addFreshEntity(new ItemEntity(level, at.getX() + 0.5, at.getY() + 1.5, at.getZ() + 0.5, rest));
                dropped += rest.getCount();
            }
        }
        WarehouseStorage.announceArrival(target, delivered);

        if (ColonyTradeConfig.SHOW_CARAVAN_NPC.get() && supplier != null && receiver != null
            && supplier.getDimension().equals(receiver.getDimension()))
        {
            final BlockPos hall = receiver.getCenter();
            CaravanTrader.walk(level, offsetTowards(hall, supplier.getCenter(), 40), hall,
                Component.translatable("colonytrade.caravan.name_arriving", caravan.supplierName), caravan.receiverName);
        }

        ColonyTrade.LOGGER.info("[colonytrade] caravan {} from '{}' arrived at '{}' with {} items ({} dropped at the town hall)",
            caravan.id, caravan.supplierName, target.getName(), caravan.itemCount(), dropped);
        notifyOwner(server, target, dropped > 0
            ? Component.translatable("colonytrade.caravan.arrived_dropped", caravan.supplierName, target.getName(), caravan.itemCount(), dropped)
            : Component.translatable("colonytrade.caravan.arrived", caravan.supplierName, target.getName(), caravan.itemCount()));
        return true;
    }

    // ------------------------------------------------------------------ dispatch

    private static void checkRoutes(final MinecraftServer server, final SupplyData data)
    {
        final int interval = ColonyTradeConfig.DISPATCH_INTERVAL_SECONDS.get() * 20;
        for (final SupplyRoute route : data.routes)
        {
            if (!route.enabled || route.categories == 0)
            {
                continue;
            }
            route.cooldown -= CLOCK_STEP;
            if (route.cooldown > 0 || data.hasCaravanOn(route))
            {
                continue;
            }
            route.cooldown = interval;
            dispatch(server, data, route);
        }
    }

    private static void dispatch(final MinecraftServer server, final SupplyData data, final SupplyRoute route)
    {
        final IColony supplier = route.supplier.resolve();
        final IColony receiver = route.receiver.resolve();
        if (supplier == null || receiver == null || !supplier.getPermissions().getOwner().equals(receiver.getPermissions().getOwner()))
        {
            return;
        }
        final ServerLevel level = server.getLevel(supplier.getDimension());
        if (level == null)
        {
            return;
        }

        final List<Need> needs = openNeeds(receiver, route.categories, data);
        if (needs.isEmpty())
        {
            return;
        }
        final WarehouseStorage storage = WarehouseStorage.of(supplier, level);
        if (storage == null)
        {
            return;
        }

        final List<ItemStack> cargo = new ArrayList<>();
        for (final Need need : needs)
        {
            if (need.amount() > 0)
            {
                cargo.addAll(storage.extractMatching(need.deliverable()::matches, need.amount()));
            }
        }
        if (cargo.isEmpty())
        {
            return;
        }

        final int ticks = RoutePlanner.travelTicks(route.distance);
        final Caravan caravan = new Caravan(UUID.randomUUID(), route.supplier, route.receiver, supplier.getName(), receiver.getName(),
            cargo, route.type, route.distance, ticks, ticks);
        data.caravans.add(caravan);
        data.setDirty();

        if (ColonyTradeConfig.SHOW_CARAVAN_NPC.get())
        {
            final BlockPos hall = supplier.getCenter();
            CaravanTrader.walk(level, hall, offsetTowards(hall, receiver.getCenter(), 40),
                Component.translatable("colonytrade.caravan.name_departing", receiver.getName()), receiver.getName());
        }

        final String days = String.format(java.util.Locale.ROOT, "%.1f", ticks / 24000.0);
        ColonyTrade.LOGGER.info("[colonytrade] caravan {} left '{}' for '{}' ({} route, {} blocks, {} days) with {} items",
            caravan.id, supplier.getName(), receiver.getName(), route.type, route.distance, days, caravan.itemCount());
        notifyOwner(server, supplier, Component.translatable("colonytrade.caravan.departed", supplier.getName(), receiver.getName(),
            caravan.itemCount(), Component.translatable(route.type.translationKey()), days));
    }

    /** One open request the receiver is waiting on, minus what is already on the road to it. */
    private record Need(IDeliverable deliverable, int amount)
    {
    }

    /**
     * Open requests of the receiver that MineColonies could not fill itself: those assigned to the player resolver
     * or queued in the retrying resolver (for example a builder missing blocks or a guard missing a weapon).
     */
    private static List<Need> openNeeds(final IColony receiver, final int categories, final SupplyData data)
    {
        final IRequestManager manager = receiver.getRequestManager();
        final List<IToken<?>> tokens = new ArrayList<>(manager.getPlayerResolver().getAllAssignedRequests());
        tokens.addAll(manager.getRetryingRequestResolver().getAllAssignedRequests());

        // Items already travelling to this colony on any caravan.
        final List<ItemStack> onTheRoad = new ArrayList<>();
        final ColonyKey key = ColonyKey.of(receiver);
        for (final Caravan c : data.caravans)
        {
            if (c.receiver.equals(key))
            {
                for (final ItemStack s : c.cargo)
                {
                    onTheRoad.add(s.copy());
                }
            }
        }

        final List<Need> needs = new ArrayList<>();
        for (final IToken<?> token : tokens)
        {
            final IRequest<?> request;
            try
            {
                request = manager.getRequestForToken(token);
            }
            catch (final IllegalArgumentException e)
            {
                continue;
            }
            if (request == null || !(request.getRequest() instanceof IDeliverable deliverable))
            {
                continue;
            }
            if ((SupplyCategory.of(deliverable) & categories) == 0)
            {
                continue;
            }

            int amount = Math.max(1, deliverable.getCount());
            for (final ItemStack s : onTheRoad)
            {
                if (amount <= 0)
                {
                    break;
                }
                if (!s.isEmpty() && deliverable.matches(s))
                {
                    final int used = Math.min(amount, s.getCount());
                    amount -= used;
                    s.shrink(used);
                }
            }
            if (amount > 0)
            {
                needs.add(new Need(deliverable, amount));
            }
        }
        return needs;
    }

    // ------------------------------------------------------------------ route management

    /**
     * Turns a route on/off or changes what it carries. The route is planned (land/sea, distance) when created
     * and re-planned each time it is switched on, in case a town hall moved.
     *
     * @return null on success, otherwise the error.
     */
    public static Component configure(final ServerPlayer player, final IColony receiver, final IColony supplier,
                                      final boolean enabled, final int categories)
    {
        if (!ColonyTradeConfig.ENABLE_SUPPLY_ROUTES.get())
        {
            return Component.translatable("colonytrade.route.disabled");
        }
        if (!OwnedColonies.isOwner(receiver, player.getUUID()) || !OwnedColonies.isOwner(supplier, player.getUUID()) || receiver == supplier)
        {
            return Component.translatable("colonytrade.trade.not_owner");
        }
        if (!receiver.getDimension().equals(supplier.getDimension()))
        {
            return Component.translatable("colonytrade.route.other_dimension");
        }
        final int max = ColonyTradeConfig.MAX_TRADE_DISTANCE.get();
        final int distance = RoutePlanner.distance(receiver.getCenter(), supplier.getCenter());
        if (max > 0 && distance > max)
        {
            return Component.translatable("colonytrade.trade.too_far");
        }

        final SupplyData data = SupplyData.get(player.server);
        SupplyRoute route = data.find(ColonyKey.of(supplier), ColonyKey.of(receiver));
        final boolean replan = route == null || (enabled && !route.enabled);
        if (route == null)
        {
            route = new SupplyRoute(ColonyKey.of(supplier), ColonyKey.of(receiver), enabled, categories & SupplyCategory.ALL, RouteType.LAND, distance);
            data.routes.add(route);
        }
        route.enabled = enabled;
        route.categories = categories & SupplyCategory.ALL;
        if (replan)
        {
            final ServerLevel level = player.server.getLevel(supplier.getDimension());
            route.distance = distance;
            route.type = level == null ? RouteType.LAND : RoutePlanner.plan(level, supplier.getCenter(), receiver.getCenter());
            route.cooldown = 0;
        }
        data.setDirty();
        ColonyTrade.LOGGER.info("[colonytrade] supply route '{}' -> '{}' {} (categories {}, {} route, {} blocks)",
            supplier.getName(), receiver.getName(), enabled ? "on" : "off", route.categories, route.type, route.distance);
        return null;
    }

    // ------------------------------------------------------------------ helpers

    /** A point {@code blocks} away from {@code from}, heading towards {@code to}. */
    private static BlockPos offsetTowards(final BlockPos from, final BlockPos to, final int blocks)
    {
        final Vec3 dir = new Vec3(to.getX() - from.getX(), 0, to.getZ() - from.getZ());
        if (dir.lengthSqr() < 1)
        {
            return from;
        }
        final Vec3 step = dir.normalize().scale(blocks);
        return BlockPos.containing(from.getX() + step.x, from.getY(), from.getZ() + step.z);
    }

    private static void notifyOwner(final MinecraftServer server, final IColony colony, final Component message)
    {
        if (!ColonyTradeConfig.NOTIFY_OWNER.get())
        {
            return;
        }
        final ServerPlayer owner = server.getPlayerList().getPlayer(colony.getPermissions().getOwner());
        if (owner != null)
        {
            owner.sendSystemMessage(message.copy().withStyle(ChatFormatting.GOLD));
        }
    }
}
