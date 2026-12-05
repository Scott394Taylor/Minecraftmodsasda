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
 * Server sends the trade overview: this colony's warehouse stock and every partner colony.
 *
 * @param colonyId      the colony the town hall belongs to.
 * @param dimension     its dimension.
 * @param tradeBlocked  translation key of why this colony can't trade, or "" when it can.
 * @param lossPercent   transport loss setting, shown to the player.
 * @param ownStock      this colony's warehouse stock.
 * @param partners      the player's other colonies.
 */
public record TradeDataPayload(int colonyId, ResourceLocation dimension, String tradeBlocked, int lossPercent,
                               List<StockEntry> ownStock, List<PartnerColony> partners) implements CustomPacketPayload
{
    public static final Type<TradeDataPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyTrade.MOD_ID, "trade_data"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TradeDataPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, TradeDataPayload::colonyId,
        ResourceLocation.STREAM_CODEC, TradeDataPayload::dimension,
        ByteBufCodecs.STRING_UTF8, TradeDataPayload::tradeBlocked,
        ByteBufCodecs.VAR_INT, TradeDataPayload::lossPercent,
        StockEntry.CODEC.apply(ByteBufCodecs.list()), TradeDataPayload::ownStock,
        PartnerColony.CODEC.apply(ByteBufCodecs.list()), TradeDataPayload::partners,
        TradeDataPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
