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

import java.util.List;

/**
 * S2C: one beat of the dialogue window (spec 10): who is talking, what they say, and the answers the player has.
 *
 * @param entityId    the citizen's entity, for the portrait (-1 when not loaded).
 * @param name        citizen name.
 * @param subtitle    job, and the romantic state when there is one.
 * @param line        what the citizen says (shown letter by letter; a click shows it all).
 * @param hint        the next step and what it needs, or empty.
 * @param actionsLeft social actions left on this citizen today.
 * @param responses   the answers; a heart marks the ones that spend a social action.
 */
public record DialogueViewPayload(int colonyId, ResourceLocation dimension, int citizenId, int entityId, Component name, Component subtitle,
                                  Component line, Component hint, int actionsLeft, List<Response> responses) implements CustomPacketPayload
{
    public static final Type<DialogueViewPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "dialogue_view"));

    public record Response(String id, Component label, boolean spendsAction, boolean enabled, Component tooltip)
    {
        static final StreamCodec<RegistryFriendlyByteBuf, Response> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(64), Response::id,
            ComponentSerialization.STREAM_CODEC, Response::label,
            ByteBufCodecs.BOOL, Response::spendsAction,
            ByteBufCodecs.BOOL, Response::enabled,
            ComponentSerialization.STREAM_CODEC, Response::tooltip,
            Response::new);
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, List<Response>> RESPONSES = Response.CODEC.apply(ByteBufCodecs.list(12));

    public static final StreamCodec<RegistryFriendlyByteBuf, DialogueViewPayload> CODEC = StreamCodec.of(
        (buf, p) -> {
            buf.writeVarInt(p.colonyId);
            ResourceLocation.STREAM_CODEC.encode(buf, p.dimension);
            buf.writeVarInt(p.citizenId);
            buf.writeVarInt(p.entityId);
            ComponentSerialization.STREAM_CODEC.encode(buf, p.name);
            ComponentSerialization.STREAM_CODEC.encode(buf, p.subtitle);
            ComponentSerialization.STREAM_CODEC.encode(buf, p.line);
            ComponentSerialization.STREAM_CODEC.encode(buf, p.hint);
            buf.writeVarInt(p.actionsLeft);
            RESPONSES.encode(buf, p.responses);
        },
        buf -> new DialogueViewPayload(buf.readVarInt(), ResourceLocation.STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readVarInt(),
            ComponentSerialization.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf),
            ComponentSerialization.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarInt(), RESPONSES.decode(buf)));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
