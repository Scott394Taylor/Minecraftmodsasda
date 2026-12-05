package com.aexm.colonytrade.server;

import com.aexm.colonytrade.ColonyTrade;
import com.aexm.colonytrade.ColonyTradeConfig;
import com.aexm.colonytrade.OwnedColonies;
import com.aexm.colonytrade.network.CaravanInfo;
import com.aexm.colonytrade.network.ExecuteTradePayload;
import com.aexm.colonytrade.network.SetSupplyRoutePayload;
import com.aexm.colonytrade.supply.Caravan;
import com.aexm.colonytrade.supply.ColonyKey;
import com.aexm.colonytrade.supply.RoutePlanner;
import com.aexm.colonytrade.supply.SupplyCategory;
import com.aexm.colonytrade.supply.SupplyData;
import com.aexm.colonytrade.supply.SupplyRoute;
import com.aexm.colonytrade.supply.SupplyService;
import com.aexm.colonytrade.network.PartnerColony;
import com.aexm.colonytrade.network.StockEntry;
import com.aexm.colonytrade.network.TradeDataPayload;
import com.aexm.colonytrade.network.TradeResultPayload;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * Server side of the town hall Trade tab.
 * <p>
 * A trade moves items directly between the warehouses of two colonies owned by the same player.
 * It is all-or-nothing: every amount and the free space on both sides is checked before anything moves.
 */
public final class TradeService
{
    /** Hard cap per side of one trade, to keep a single click bounded. */
    public static final int MAX_AMOUNT_PER_TRADE = 100_000;

    private TradeService()
    {
    }

    // ------------------------------------------------------------------ overview

    public static void sendTradeData(final ServerPlayer player, final int colonyId, final ResourceLocation dimension)
    {
        final IColony colony = findColony(colonyId, dimension);
        if (colony == null || !OwnedColonies.isOwner(colony, player.getUUID()))
        {
            return;
        }

        final int limit = ColonyTradeConfig.MAX_LISTED_ITEMS.get();
        String blocked = "";
        List<StockEntry> ownStock = List.of();

        if (!ColonyTradeConfig.ENABLE_TRADING.get())
        {
            blocked = "colonytrade.trade.disabled";
        }
        else
        {
            final WarehouseStorage own = storageOf(player, colony);
            if (own == null)
            {
                blocked = "colonytrade.trade.no_warehouse_here";
            }
            else
            {
                ownStock = own.stock(limit);
            }
        }

        final SupplyData supply = SupplyData.get(player.server);
        final ColonyKey here = ColonyKey.of(colony);
        final List<PartnerColony> partners = new ArrayList<>();
        for (final IColony other : OwnedColonies.of(player.getUUID()))
        {
            if (other == colony)
            {
                continue;
            }

            String partnerBlocked = whyCantTrade(colony, other);
            List<StockEntry> stock = List.of();
            if (partnerBlocked.isEmpty() && blocked.isEmpty())
            {
                final WarehouseStorage storage = storageOf(player, other);
                if (storage == null)
                {
                    partnerBlocked = "colonytrade.trade.no_warehouse_partner";
                }
                else
                {
                    stock = storage.stock(limit);
                }
            }

            final int dist = distance(colony, other);
            final SupplyRoute route = supply.find(ColonyKey.of(other), here);
            partners.add(new PartnerColony(other.getID(), other.getDimension().location(), other.getName(),
                dist, partnerBlocked, stock,
                route != null && route.enabled,
                route == null ? SupplyCategory.ALL : route.categories,
                route == null ? "" : route.type.name(),
                dist < 0 ? 0 : RoutePlanner.travelTicks(route == null ? dist : route.distance)));
        }

        final List<CaravanInfo> caravans = new ArrayList<>();
        for (final Caravan c : supply.caravans)
        {
            if (c.supplier.equals(here) || c.receiver.equals(here))
            {
                caravans.add(new CaravanInfo(c.supplierName, c.receiverName, c.itemCount(), c.type.name(), Math.max(0, c.remainingTicks), c.totalTicks));
            }
        }

        PacketDistributor.sendToPlayer(player, new TradeDataPayload(colony.getID(), colony.getDimension().location(), blocked,
            ColonyTradeConfig.TRANSPORT_LOSS_PERCENT.get(), ownStock, partners, caravans, ColonyTradeConfig.ENABLE_SUPPLY_ROUTES.get()));
    }

    // ------------------------------------------------------------------ supply routes

    public static void setSupplyRoute(final ServerPlayer player, final SetSupplyRoutePayload p)
    {
        final IColony receiver = findColony(p.colonyId(), p.dimension());
        final IColony supplier = findColony(p.supplierId(), p.supplierDimension());
        if (receiver == null || supplier == null)
        {
            PacketDistributor.sendToPlayer(player, new TradeResultPayload(false, Component.translatable("colonytrade.trade.unknown_colony")));
            return;
        }
        final Component error = SupplyService.configure(player, receiver, supplier, p.enabled(), p.categories());
        PacketDistributor.sendToPlayer(player, new TradeResultPayload(error == null, error != null ? error
            : Component.translatable(p.enabled() ? "colonytrade.route.on" : "colonytrade.route.off", supplier.getName(), receiver.getName())));
        sendTradeData(player, p.colonyId(), p.dimension());
    }

    // ------------------------------------------------------------------ trade

    public static void executeTrade(final ServerPlayer player, final ExecuteTradePayload p)
    {
        final Component error = tryTrade(player, p);
        if (error != null)
        {
            PacketDistributor.sendToPlayer(player, new TradeResultPayload(false, error));
        }
        // Always refresh the window so it shows the real stock.
        sendTradeData(player, p.colonyId(), p.dimension());
    }

    /**
     * @return null on success (the success message is sent from here), otherwise the error to show.
     */
    private static Component tryTrade(final ServerPlayer player, final ExecuteTradePayload p)
    {
        if (!ColonyTradeConfig.ENABLE_TRADING.get())
        {
            return Component.translatable("colonytrade.trade.disabled");
        }

        final IColony here = findColony(p.colonyId(), p.dimension());
        final IColony partner = findColony(p.partnerId(), p.partnerDimension());
        if (here == null || partner == null || here == partner)
        {
            return Component.translatable("colonytrade.trade.unknown_colony");
        }
        if (!OwnedColonies.isOwner(here, player.getUUID()) || !OwnedColonies.isOwner(partner, player.getUUID()))
        {
            return Component.translatable("colonytrade.trade.not_owner");
        }

        final String blocked = whyCantTrade(here, partner);
        if (!blocked.isEmpty())
        {
            return Component.translatable(blocked);
        }

        final ItemStack give = p.give().isEmpty() || p.giveAmount() <= 0 ? ItemStack.EMPTY : p.give().copyWithCount(1);
        final ItemStack receive = p.receive().isEmpty() || p.receiveAmount() <= 0 ? ItemStack.EMPTY : p.receive().copyWithCount(1);
        final int giveAmount = give.isEmpty() ? 0 : p.giveAmount();
        final int receiveAmount = receive.isEmpty() ? 0 : p.receiveAmount();

        if (give.isEmpty() && receive.isEmpty())
        {
            return Component.translatable("colonytrade.trade.nothing_selected");
        }
        if (giveAmount > MAX_AMOUNT_PER_TRADE || receiveAmount > MAX_AMOUNT_PER_TRADE)
        {
            return Component.translatable("colonytrade.trade.too_many", MAX_AMOUNT_PER_TRADE);
        }

        final WarehouseStorage hereStore = storageOf(player, here);
        final WarehouseStorage partnerStore = storageOf(player, partner);
        if (hereStore == null)
        {
            return Component.translatable("colonytrade.trade.no_warehouse_named", here.getName());
        }
        if (partnerStore == null)
        {
            return Component.translatable("colonytrade.trade.no_warehouse_named", partner.getName());
        }

        final int loss = ColonyTradeConfig.TRANSPORT_LOSS_PERCENT.get();
        final int giveDelivered = giveAmount - giveAmount * loss / 100;
        final int receiveDelivered = receiveAmount - receiveAmount * loss / 100;

        // ---- check everything before moving anything
        if (!give.isEmpty())
        {
            final int have = hereStore.count(give);
            if (have < giveAmount)
            {
                return Component.translatable("colonytrade.trade.not_enough", here.getName(), have, give.getHoverName());
            }
            final int space = partnerStore.freeSpaceFor(give);
            if (space < giveDelivered)
            {
                return Component.translatable("colonytrade.trade.no_space", partner.getName(), space, give.getHoverName());
            }
        }
        if (!receive.isEmpty())
        {
            final int have = partnerStore.count(receive);
            if (have < receiveAmount)
            {
                return Component.translatable("colonytrade.trade.not_enough", partner.getName(), have, receive.getHoverName());
            }
            final int space = hereStore.freeSpaceFor(receive);
            if (space < receiveDelivered)
            {
                return Component.translatable("colonytrade.trade.no_space", here.getName(), space, receive.getHoverName());
            }
        }

        // ---- move
        final List<ItemStack> outbound = give.isEmpty() ? List.of() : hereStore.extract(give, giveAmount);
        final List<ItemStack> inbound = receive.isEmpty() ? List.of() : partnerStore.extract(receive, receiveAmount);

        deliver(outbound, giveDelivered, partnerStore, hereStore, here, player);
        deliver(inbound, receiveDelivered, hereStore, partnerStore, partner, player);
        if (!give.isEmpty())
        {
            WarehouseStorage.announceArrival(partner, List.of(give));
        }
        if (!receive.isEmpty())
        {
            WarehouseStorage.announceArrival(here, List.of(receive));
        }

        ColonyTrade.LOGGER.info("[colonytrade] {} traded {}x {} from '{}' (#{}) for {}x {} from '{}' (#{}), loss {}%",
            player.getGameProfile().getName(),
            giveAmount, give.isEmpty() ? "-" : give.getItem(), here.getName(), here.getID(),
            receiveAmount, receive.isEmpty() ? "-" : receive.getItem(), partner.getName(), partner.getID(), loss);

        final Component sent = give.isEmpty() ? Component.translatable("colonytrade.trade.nothing")
            : Component.translatable("colonytrade.trade.amount", giveDelivered, give.getHoverName());
        final Component got = receive.isEmpty() ? Component.translatable("colonytrade.trade.nothing")
            : Component.translatable("colonytrade.trade.amount", receiveDelivered, receive.getHoverName());
        PacketDistributor.sendToPlayer(player, new TradeResultPayload(true,
            Component.translatable("colonytrade.trade.done", sent, partner.getName(), got)));
        return null;
    }

    /**
     * Puts {@code deliverCount} of the extracted stacks into {@code target}; the rest (transport loss) is voided.
     * Anything that unexpectedly does not fit goes back to {@code source}, and as a last resort is dropped at
     * the source colony's town hall so nothing is lost silently.
     */
    private static void deliver(final List<ItemStack> extracted, final int deliverCount, final WarehouseStorage target,
                                final WarehouseStorage source, final IColony sourceColony, final ServerPlayer player)
    {
        int toDeliver = deliverCount;
        for (final ItemStack stack : extracted)
        {
            final int take = Math.min(toDeliver, stack.getCount());
            toDeliver -= take;
            if (take <= 0)
            {
                continue;
            }

            ItemStack rest = target.insert(stack.copyWithCount(take));
            if (!rest.isEmpty())
            {
                rest = source.insert(rest);
            }
            if (!rest.isEmpty())
            {
                final ServerLevel level = levelOf(player, sourceColony);
                final BlockPos at = sourceColony.getCenter();
                if (level != null)
                {
                    level.addFreshEntity(new ItemEntity(level, at.getX() + 0.5, at.getY() + 1.5, at.getZ() + 0.5, rest));
                }
                ColonyTrade.LOGGER.warn("[colonytrade] {}x {} did not fit anywhere and was dropped at {}'s town hall",
                    rest.getCount(), rest.getItem(), sourceColony.getName());
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    /**
     * @return a translation key explaining why the two colonies can't trade, or "" when they can.
     */
    private static String whyCantTrade(final IColony a, final IColony b)
    {
        final boolean sameDim = a.getDimension().equals(b.getDimension());
        if (!sameDim && !ColonyTradeConfig.ALLOW_CROSS_DIMENSION.get())
        {
            return "colonytrade.trade.other_dimension";
        }
        final int max = ColonyTradeConfig.MAX_TRADE_DISTANCE.get();
        if (sameDim && max > 0 && distance(a, b) > max)
        {
            return "colonytrade.trade.too_far";
        }
        return "";
    }

    private static int distance(final IColony a, final IColony b)
    {
        if (!a.getDimension().equals(b.getDimension()))
        {
            return -1;
        }
        final BlockPos p = a.getCenter();
        final BlockPos q = b.getCenter();
        final double dx = p.getX() - q.getX();
        final double dz = p.getZ() - q.getZ();
        return (int) Math.round(Math.sqrt(dx * dx + dz * dz));
    }

    private static IColony findColony(final int id, final ResourceLocation dimension)
    {
        return IColonyManager.getInstance().getColonyByDimension(id, ResourceKey.create(Registries.DIMENSION, dimension));
    }

    private static ServerLevel levelOf(final ServerPlayer player, final IColony colony)
    {
        final ResourceKey<Level> dim = colony.getDimension();
        return player.server.getLevel(dim);
    }

    private static WarehouseStorage storageOf(final ServerPlayer player, final IColony colony)
    {
        final ServerLevel level = levelOf(player, colony);
        return level == null ? null : WarehouseStorage.of(colony, level);
    }
}
