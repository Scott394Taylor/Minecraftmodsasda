package com.aexm.colonyfreight.net;

import com.aexm.colonyfreight.ColonyFreight;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** C2S: the Dispatch tab of the Warehouse at {@code warehouse} is open and wants fresh data. */
public record RequestDispatchViewPayload(int colonyId, ResourceLocation dimension, BlockPos warehouse) implements CustomPacketPayload
{
    public static final Type<RequestDispatchViewPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyFreight.MOD_ID, "request_dispatch_view"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestDispatchViewPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, RequestDispatchViewPayload::colonyId,
        ResourceLocation.STREAM_CODEC, RequestDispatchViewPayload::dimension,
        BlockPos.STREAM_CODEC, RequestDispatchViewPayload::warehouse,
        RequestDispatchViewPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
