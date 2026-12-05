package com.aexm.colonytrade.network;

import com.aexm.colonytrade.ColonyTrade;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Client asks to found an additional colony at a placed, unclaimed town hall.
 *
 * @param townHall  position of the town hall block.
 * @param name      chosen colony name.
 * @param pack      structure pack selected in the build tool.
 * @param blueprint blueprint path stored on the town hall block.
 */
public record FoundColonyPayload(BlockPos townHall, String name, String pack, String blueprint) implements CustomPacketPayload
{
    public static final Type<FoundColonyPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyTrade.MOD_ID, "found_colony"));

    public static final StreamCodec<RegistryFriendlyByteBuf, FoundColonyPayload> CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, FoundColonyPayload::townHall,
        ByteBufCodecs.STRING_UTF8, FoundColonyPayload::name,
        ByteBufCodecs.STRING_UTF8, FoundColonyPayload::pack,
        ByteBufCodecs.STRING_UTF8, FoundColonyPayload::blueprint,
        FoundColonyPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
