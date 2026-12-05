package com.aexm.colonytrade.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Another colony owned by the same player, as shown in the trade window.
 *
 * @param id               colony id.
 * @param dimension        colony dimension.
 * @param name             colony name.
 * @param distance         blocks between the two town halls, or -1 when in another dimension.
 * @param tradeBlocked     translation key of the reason this colony can't trade right now, or "" when it can.
 * @param stock            what its warehouses hold.
 * @param supplyEnabled    whether this colony runs a supply route into the colony whose town hall is open.
 * @param supplyCategories which request kinds that route covers (SupplyCategory bits).
 * @param routeType        LAND / SEA / MIXED, or "" if no route was planned yet.
 * @param travelTicks      how long a caravan takes on that route.
 */
public record PartnerColony(int id, ResourceLocation dimension, String name, int distance, String tradeBlocked, List<StockEntry> stock,
                            boolean supplyEnabled, int supplyCategories, String routeType, int travelTicks)
{
    private static final StreamCodec<RegistryFriendlyByteBuf, List<StockEntry>> STOCK_CODEC =
        StockEntry.CODEC.apply(net.minecraft.network.codec.ByteBufCodecs.list());

    public static final StreamCodec<RegistryFriendlyByteBuf, PartnerColony> CODEC = StreamCodec.of(
        (buf, p) -> {
            buf.writeVarInt(p.id);
            buf.writeResourceLocation(p.dimension);
            buf.writeUtf(p.name);
            buf.writeVarInt(p.distance);
            buf.writeUtf(p.tradeBlocked);
            STOCK_CODEC.encode(buf, p.stock);
            buf.writeBoolean(p.supplyEnabled);
            buf.writeVarInt(p.supplyCategories);
            buf.writeUtf(p.routeType);
            buf.writeVarInt(p.travelTicks);
        },
        buf -> new PartnerColony(buf.readVarInt(), buf.readResourceLocation(), buf.readUtf(), buf.readVarInt(), buf.readUtf(),
            STOCK_CODEC.decode(buf), buf.readBoolean(), buf.readVarInt(), buf.readUtf(), buf.readVarInt()));
}
