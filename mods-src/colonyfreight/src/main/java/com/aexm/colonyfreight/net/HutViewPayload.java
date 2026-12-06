package com.aexm.colonyfreight.net;

import com.aexm.colonyfreight.ColonyFreight;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** S2C (Phase 6): the lines of a building's Deliveries tab (district, expected wait per class, open courier tasks). */
public record HutViewPayload(BlockPos building, List<Component> lines) implements CustomPacketPayload
{
    public static final int MAX_LINES = 32;

    public static final Type<HutViewPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyFreight.MOD_ID, "hut_view"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HutViewPayload> CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, HutViewPayload::building,
        ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_LINES)), HutViewPayload::lines,
        HutViewPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
