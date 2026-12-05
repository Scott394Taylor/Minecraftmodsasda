package com.aexm.colonytrade.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Another colony owned by the same player, as shown in the trade window.
 *
 * @param id           colony id.
 * @param dimension    colony dimension.
 * @param name         colony name.
 * @param distance     blocks between the two town halls, or -1 when in another dimension.
 * @param tradeBlocked translation key of the reason this colony can't trade right now, or "" when it can.
 * @param stock        what its warehouses hold.
 */
public record PartnerColony(int id, ResourceLocation dimension, String name, int distance, String tradeBlocked, List<StockEntry> stock)
{
    public static final StreamCodec<RegistryFriendlyByteBuf, PartnerColony> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, PartnerColony::id,
        ResourceLocation.STREAM_CODEC, PartnerColony::dimension,
        ByteBufCodecs.STRING_UTF8, PartnerColony::name,
        ByteBufCodecs.VAR_INT, PartnerColony::distance,
        ByteBufCodecs.STRING_UTF8, PartnerColony::tradeBlocked,
        StockEntry.CODEC.apply(ByteBufCodecs.list()), PartnerColony::stock,
        PartnerColony::new);
}
