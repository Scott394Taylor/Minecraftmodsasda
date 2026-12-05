package com.aexm.colonyminds.network;

import com.aexm.colonyminds.ColonyMinds;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Client opened the Mind tab and asks for the citizen's traits, needs, decisions and relationships.
 */
public record RequestMindPayload(int colonyId, ResourceLocation dimension, int citizenId) implements CustomPacketPayload
{
    public static final Type<RequestMindPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyMinds.MOD_ID, "request_mind"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestMindPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, RequestMindPayload::colonyId,
        ResourceLocation.STREAM_CODEC, RequestMindPayload::dimension,
        ByteBufCodecs.VAR_INT, RequestMindPayload::citizenId,
        RequestMindPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
