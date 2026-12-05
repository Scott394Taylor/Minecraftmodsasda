package com.aexm.colonyrelations.network;

import com.aexm.colonyrelations.ColonyRelations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** C2S: the player pressed a social action button. The server re-validates range, daily cap and eligibility. */
public record PerformSocialActionPayload(int colonyId, ResourceLocation dimension, int citizenId, String action) implements CustomPacketPayload
{
    public static final Type<PerformSocialActionPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "perform_social_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PerformSocialActionPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, PerformSocialActionPayload::colonyId,
        ResourceLocation.STREAM_CODEC, PerformSocialActionPayload::dimension,
        ByteBufCodecs.VAR_INT, PerformSocialActionPayload::citizenId,
        ByteBufCodecs.stringUtf8(32), PerformSocialActionPayload::action,
        PerformSocialActionPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
