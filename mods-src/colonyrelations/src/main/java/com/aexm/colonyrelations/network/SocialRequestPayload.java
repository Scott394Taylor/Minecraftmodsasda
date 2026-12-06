package com.aexm.colonyrelations.network;

import com.aexm.colonyrelations.ColonyRelations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * C2S (Phase 4): the Social tab and the family tree. {@code action}: "open" (the Social page), "adopt:<citizen>",
 * "event:<uid>" (open a waiting decision), "family:c:<citizen>" or "family:d:<citizen>:<day>" (a family tree,
 * centred on a living or a departed citizen). The server checks everything again.
 */
public record SocialRequestPayload(int colonyId, ResourceLocation dimension, String action) implements CustomPacketPayload
{
    public static final Type<SocialRequestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "social_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SocialRequestPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, SocialRequestPayload::colonyId,
        ResourceLocation.STREAM_CODEC, SocialRequestPayload::dimension,
        ByteBufCodecs.stringUtf8(64), SocialRequestPayload::action,
        SocialRequestPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
