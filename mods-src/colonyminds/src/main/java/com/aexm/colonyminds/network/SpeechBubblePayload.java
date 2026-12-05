package com.aexm.colonyminds.network;

import com.aexm.colonyminds.ColonyMinds;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Server tells tracking clients that a citizen says a line. The client shows it above the entity for a few seconds.
 * The line is a translatable component, so each player sees it in their own language.
 */
public record SpeechBubblePayload(int entityId, Component line) implements CustomPacketPayload
{
    public static final Type<SpeechBubblePayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyMinds.MOD_ID, "speech_bubble"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SpeechBubblePayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, SpeechBubblePayload::entityId,
        ComponentSerialization.STREAM_CODEC, SpeechBubblePayload::line,
        SpeechBubblePayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
