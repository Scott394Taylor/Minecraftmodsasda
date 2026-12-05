package com.aexm.colonyfreight.net;

import com.aexm.colonyfreight.ColonyFreight;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** C2S (Phase 6): the Deliveries tab of the building at {@code building} is open and wants fresh data. */
public record RequestHutViewPayload(int colonyId, ResourceLocation dimension, BlockPos building) implements CustomPacketPayload
{
    public static final Type<RequestHutViewPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyFreight.MOD_ID, "request_hut_view"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestHutViewPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, RequestHutViewPayload::colonyId,
        ResourceLocation.STREAM_CODEC, RequestHutViewPayload::dimension,
        BlockPos.STREAM_CODEC, RequestHutViewPayload::building,
        RequestHutViewPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
