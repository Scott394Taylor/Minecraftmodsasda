package com.aexm.colonytrade.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * A caravan on the road to or from the colony whose town hall is open.
 */
public record CaravanInfo(String from, String to, int items, String routeType, int remainingTicks, int totalTicks)
{
    public static final StreamCodec<RegistryFriendlyByteBuf, CaravanInfo> CODEC = StreamCodec.composite(
        ByteBufCodecs.STRING_UTF8, CaravanInfo::from,
        ByteBufCodecs.STRING_UTF8, CaravanInfo::to,
        ByteBufCodecs.VAR_INT, CaravanInfo::items,
        ByteBufCodecs.STRING_UTF8, CaravanInfo::routeType,
        ByteBufCodecs.VAR_INT, CaravanInfo::remainingTicks,
        ByteBufCodecs.VAR_INT, CaravanInfo::totalTicks,
        CaravanInfo::new);
}
