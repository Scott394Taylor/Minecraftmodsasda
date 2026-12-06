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

import java.util.ArrayList;
import java.util.List;

/**
 * S2C: opens the decision window for one waiting relationship event (spec section 7). Every text is resolved on the
 * server, including why a choice is locked; the client only shows it and sends back the id of the choice.
 *
 * @param colonyId  the colony the event belongs to.
 * @param dimension the colony's dimension.
 * @param uid       the event's number in that colony.
 * @param title     event title.
 * @param text      the situation, with the citizens' names filled in.
 * @param timer     time left and what happens with no answer.
 * @param portraits citizen ids of the people the event is about (at most two are drawn).
 * @param choices   two to four choices.
 */
public record EventOpenPayload(int colonyId, ResourceLocation dimension, int uid, Component title, Component text, Component timer,
                               List<Integer> portraits, List<ChoiceLine> choices) implements CustomPacketPayload
{
    public static final Type<EventOpenPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "event_open"));
    private static final int MAX_PORTRAITS = 4;

    /**
     * One choice button.
     *
     * @param id         the choice id sent back to the server.
     * @param label      button text.
     * @param hint       the outcome hint shown under the button (empty when eventPreview is HIDDEN).
     * @param enabled    false when a requirement is not met.
     * @param lockReason what is missing, when not enabled.
     */
    public record ChoiceLine(String id, Component label, Component hint, boolean enabled, Component lockReason)
    {
        static final StreamCodec<RegistryFriendlyByteBuf, ChoiceLine> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(64), ChoiceLine::id,
            ComponentSerialization.STREAM_CODEC, ChoiceLine::label,
            ComponentSerialization.STREAM_CODEC, ChoiceLine::hint,
            ByteBufCodecs.BOOL, ChoiceLine::enabled,
            ComponentSerialization.STREAM_CODEC, ChoiceLine::lockReason,
            ChoiceLine::new);
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, List<ChoiceLine>> CHOICES = ChoiceLine.CODEC.apply(ByteBufCodecs.list(com.aexm.colonyrelations.events.EventDef.MAX_CHOICES));

    public static final StreamCodec<RegistryFriendlyByteBuf, EventOpenPayload> CODEC = StreamCodec.of(
        (buf, p) -> {
            buf.writeVarInt(p.colonyId);
            buf.writeResourceLocation(p.dimension);
            buf.writeVarInt(p.uid);
            ComponentSerialization.STREAM_CODEC.encode(buf, p.title);
            ComponentSerialization.STREAM_CODEC.encode(buf, p.text);
            ComponentSerialization.STREAM_CODEC.encode(buf, p.timer);
            buf.writeVarInt(Math.min(MAX_PORTRAITS, p.portraits.size()));
            for (int i = 0; i < Math.min(MAX_PORTRAITS, p.portraits.size()); i++)
            {
                buf.writeVarInt(p.portraits.get(i));
            }
            CHOICES.encode(buf, p.choices);
        },
        buf -> {
            final int colonyId = buf.readVarInt();
            final ResourceLocation dimension = buf.readResourceLocation();
            final int uid = buf.readVarInt();
            final Component title = ComponentSerialization.STREAM_CODEC.decode(buf);
            final Component text = ComponentSerialization.STREAM_CODEC.decode(buf);
            final Component timer = ComponentSerialization.STREAM_CODEC.decode(buf);
            final int count = Math.min(MAX_PORTRAITS, buf.readVarInt());
            final List<Integer> portraits = new ArrayList<>();
            for (int i = 0; i < count; i++)
            {
                portraits.add(buf.readVarInt());
            }
            return new EventOpenPayload(colonyId, dimension, uid, title, text, timer, portraits, CHOICES.decode(buf));
        });

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
