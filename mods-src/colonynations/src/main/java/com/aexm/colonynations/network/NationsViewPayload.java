package com.aexm.colonynations.network;

import com.aexm.colonynations.ColonyNations;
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
 * Server to client: what the Nations page shows, built on the server (docs/05: server-authoritative, the client
 * only lays out). Left page: the nations this colony knows. Right page: the selected nation, the ledger or a
 * confirmation. Every row is ready-to-show text plus an optional button whose action string is sent back as is.
 */
public record NationsViewPayload(int colonyId, Component leftTitle, List<Row> left, Component rightTitle, List<Row> right,
                                 Component status) implements CustomPacketPayload
{
    /** Row styles: plain text, a section header, a highlighted line (good news), a warning line. */
    public static final int PLAIN = 0;
    public static final int HEADER = 1;
    public static final int GOOD = 2;
    public static final int WARN = 3;

    public static final int MAX_ROWS = 256;

    public record Row(Component text, String action, Component label, int style)
    {
        public static Row line(final Component text)
        {
            return new Row(text, "", Component.empty(), PLAIN);
        }

        public static Row line(final Component text, final int style)
        {
            return new Row(text, "", Component.empty(), style);
        }

        public static Row button(final Component text, final String action, final Component label)
        {
            return new Row(text, action, label, PLAIN);
        }

        public boolean hasButton()
        {
            return !action.isEmpty();
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, Row> CODEC = StreamCodec.composite(
            ComponentSerialization.STREAM_CODEC, Row::text,
            ByteBufCodecs.stringUtf8(256), Row::action,
            ComponentSerialization.STREAM_CODEC, Row::label,
            ByteBufCodecs.VAR_INT, Row::style,
            Row::new);
    }

    public static final Type<NationsViewPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "nations_view"));

    private static final StreamCodec<RegistryFriendlyByteBuf, List<Row>> ROWS = Row.CODEC.apply(ByteBufCodecs.list(MAX_ROWS));

    public static final StreamCodec<RegistryFriendlyByteBuf, NationsViewPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, NationsViewPayload::colonyId,
        ComponentSerialization.STREAM_CODEC, NationsViewPayload::leftTitle,
        ROWS, NationsViewPayload::left,
        ComponentSerialization.STREAM_CODEC, NationsViewPayload::rightTitle,
        ROWS, NationsViewPayload::right,
        ComponentSerialization.STREAM_CODEC, NationsViewPayload::status,
        NationsViewPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
