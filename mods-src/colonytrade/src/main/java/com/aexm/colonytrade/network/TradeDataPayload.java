package com.aexm.colonytrade.network;

import com.aexm.colonytrade.ColonyTrade;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Server sends the trade overview: this colony's warehouse stock, every partner colony and caravans on the road.
 *
 * @param colonyId      the colony the town hall belongs to.
 * @param dimension     its dimension.
 * @param tradeBlocked  translation key of why this colony can't trade, or "" when it can.
 * @param lossPercent   transport loss setting, shown to the player.
 * @param ownStock      this colony's warehouse stock.
 * @param partners      the player's other colonies.
 * @param caravans      caravans travelling to or from this colony.
 * @param routesEnabled whether supply routes are switched on in the server config.
 */
public record TradeDataPayload(int colonyId, ResourceLocation dimension, String tradeBlocked, int lossPercent,
                               List<StockEntry> ownStock, List<PartnerColony> partners, List<CaravanInfo> caravans,
                               boolean routesEnabled) implements CustomPacketPayload
{
    public static final Type<TradeDataPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyTrade.MOD_ID, "trade_data"));

    private static final StreamCodec<RegistryFriendlyByteBuf, List<StockEntry>>    STOCK    = StockEntry.CODEC.apply(ByteBufCodecs.list());
    private static final StreamCodec<RegistryFriendlyByteBuf, List<PartnerColony>> PARTNERS = PartnerColony.CODEC.apply(ByteBufCodecs.list());
    private static final StreamCodec<RegistryFriendlyByteBuf, List<CaravanInfo>>   CARAVANS = CaravanInfo.CODEC.apply(ByteBufCodecs.list());

    public static final StreamCodec<RegistryFriendlyByteBuf, TradeDataPayload> CODEC = StreamCodec.of(
        (buf, p) -> {
            buf.writeVarInt(p.colonyId);
            buf.writeResourceLocation(p.dimension);
            buf.writeUtf(p.tradeBlocked);
            buf.writeVarInt(p.lossPercent);
            STOCK.encode(buf, p.ownStock);
            PARTNERS.encode(buf, p.partners);
            CARAVANS.encode(buf, p.caravans);
            buf.writeBoolean(p.routesEnabled);
        },
        buf -> new TradeDataPayload(buf.readVarInt(), buf.readResourceLocation(), buf.readUtf(), buf.readVarInt(),
            STOCK.decode(buf), PARTNERS.decode(buf), CARAVANS.decode(buf), buf.readBoolean()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
