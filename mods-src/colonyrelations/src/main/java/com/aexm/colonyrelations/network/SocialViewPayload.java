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
 * S2C (Phase 4): the Town Hall's Social page (spec 10), built by the server (core/SocialViews). Each page is a list of
 * rows; a row is some text and, optionally, a button that sends {@code action} back in a {@link SocialRequestPayload}.
 *
 * @param standalone true when opened by command: the client shows it in its own window if no town hall page is open.
 */
public record SocialViewPayload(int colonyId, ResourceLocation dimension, Component leftTitle, List<Row> left, Component rightTitle,
                                List<Row> right, boolean standalone) implements CustomPacketPayload
{
    public static final Type<SocialViewPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "social_view"));

    /** Row styles. */
    public static final int NORMAL = 0;
    public static final int HEADER = 1;
    public static final int MUTED = 2;

    public record Row(Component text, String action, Component label, int style)
    {
        public boolean hasButton()
        {
            return !action.isEmpty();
        }

        static final StreamCodec<RegistryFriendlyByteBuf, Row> CODEC = StreamCodec.composite(
            ComponentSerialization.STREAM_CODEC, Row::text,
            ByteBufCodecs.stringUtf8(64), Row::action,
            ComponentSerialization.STREAM_CODEC, Row::label,
            ByteBufCodecs.VAR_INT, Row::style,
            Row::new);
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, List<Row>> ROWS = Row.CODEC.apply(ByteBufCodecs.list(512));

    public static final StreamCodec<RegistryFriendlyByteBuf, SocialViewPayload> CODEC = StreamCodec.of(
        (buf, p) -> {
            buf.writeVarInt(p.colonyId);
            ResourceLocation.STREAM_CODEC.encode(buf, p.dimension);
            ComponentSerialization.STREAM_CODEC.encode(buf, p.leftTitle);
            ROWS.encode(buf, p.left);
            ComponentSerialization.STREAM_CODEC.encode(buf, p.rightTitle);
            ROWS.encode(buf, p.right);
            buf.writeBoolean(p.standalone);
        },
        buf -> new SocialViewPayload(buf.readVarInt(), ResourceLocation.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf),
            ROWS.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf), ROWS.decode(buf), buf.readBoolean()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
