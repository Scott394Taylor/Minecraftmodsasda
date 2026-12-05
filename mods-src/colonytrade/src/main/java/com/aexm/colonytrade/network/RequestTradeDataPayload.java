package com.aexm.colonytrade.network;

import com.aexm.colonytrade.ColonyTrade;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Client asks for the trade overview of the colony whose town hall window is open.
 */
public record RequestTradeDataPayload(int colonyId, ResourceLocation dimension) implements CustomPacketPayload
{
    public static final Type<RequestTradeDataPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyTrade.MOD_ID, "request_trade_data"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestTradeDataPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, RequestTradeDataPayload::colonyId,
        ResourceLocation.STREAM_CODEC, RequestTradeDataPayload::dimension,
        RequestTradeDataPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
