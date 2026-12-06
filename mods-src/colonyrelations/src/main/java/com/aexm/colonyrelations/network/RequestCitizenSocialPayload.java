package com.aexm.colonyrelations.network;

import com.aexm.colonyrelations.ColonyRelations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** C2S: the Relationships tab opened and asks for this player's view of a citizen. */
public record RequestCitizenSocialPayload(int colonyId, ResourceLocation dimension, int citizenId) implements CustomPacketPayload
{
    public static final Type<RequestCitizenSocialPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "request_citizen_social"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestCitizenSocialPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, RequestCitizenSocialPayload::colonyId,
        ResourceLocation.STREAM_CODEC, RequestCitizenSocialPayload::dimension,
        ByteBufCodecs.VAR_INT, RequestCitizenSocialPayload::citizenId,
        RequestCitizenSocialPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
