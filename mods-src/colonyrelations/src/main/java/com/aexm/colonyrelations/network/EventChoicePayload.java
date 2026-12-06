package com.aexm.colonyrelations.network;

import com.aexm.colonyrelations.ColonyRelations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * C2S: the leader picked a choice in the decision window. The server checks again that the event is still open, that
 * the sender may decide it and that the choice's requirements are met (EventService#choose).
 */
public record EventChoicePayload(int colonyId, ResourceLocation dimension, int uid, String choiceId) implements CustomPacketPayload
{
    public static final Type<EventChoicePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "event_choice"));

    public static final StreamCodec<RegistryFriendlyByteBuf, EventChoicePayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, EventChoicePayload::colonyId,
        ResourceLocation.STREAM_CODEC, EventChoicePayload::dimension,
        ByteBufCodecs.VAR_INT, EventChoicePayload::uid,
        ByteBufCodecs.stringUtf8(64), EventChoicePayload::choiceId,
        EventChoicePayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
