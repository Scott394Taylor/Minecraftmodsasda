package com.aexm.colonyrelations.network;

import com.aexm.colonyrelations.ColonyRelations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** S2C: what the citizen said in reply to a social action (also sent to chat). */
public record DialogueLinePayload(int citizenId, Component line) implements CustomPacketPayload
{
    public static final Type<DialogueLinePayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "dialogue_line"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DialogueLinePayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, DialogueLinePayload::citizenId,
        ComponentSerialization.STREAM_CODEC, DialogueLinePayload::line,
        DialogueLinePayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
