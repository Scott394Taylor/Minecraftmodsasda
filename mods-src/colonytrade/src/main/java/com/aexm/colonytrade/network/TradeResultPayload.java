package com.aexm.colonytrade.network;

import com.aexm.colonytrade.ColonyTrade;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Outcome of a trade, shown in the trade window's status line.
 */
public record TradeResultPayload(boolean success, Component message) implements CustomPacketPayload
{
    public static final Type<TradeResultPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyTrade.MOD_ID, "trade_result"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TradeResultPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.BOOL, TradeResultPayload::success,
        ComponentSerialization.TRUSTED_STREAM_CODEC, TradeResultPayload::message,
        TradeResultPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
