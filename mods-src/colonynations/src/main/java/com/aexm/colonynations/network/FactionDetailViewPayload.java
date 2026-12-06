package com.aexm.colonynations.network;

import com.aexm.colonynations.ColonyNations;
import io.netty.buffer.ByteBuf;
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
 * Server to client (spec 02, "FactionDetailView"): one tab of a faction's detail view. Rows use the Nations page's
 * row format (text plus an optional button whose action is sent back as a {@link RequestFactionDetailPayload}).
 * {@code tabs} lists the tabs this faction offers the player, in order.
 */
public record FactionDetailViewPayload(String factionId, String tab, List<String> tabs, Component title, FactionPortrait portrait,
                                       List<NationsViewPayload.Row> rows, Component status) implements CustomPacketPayload
{
    public static final Type<FactionDetailViewPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "faction_detail_view"));

    public static final StreamCodec<RegistryFriendlyByteBuf, FactionDetailViewPayload> CODEC = StreamCodec.of(FactionDetailViewPayload::write,
        FactionDetailViewPayload::read);

    private static final StreamCodec<RegistryFriendlyByteBuf, List<NationsViewPayload.Row>> ROWS =
        NationsViewPayload.Row.CODEC.apply(ByteBufCodecs.list(NationsViewPayload.MAX_ROWS));
    private static final StreamCodec<ByteBuf, List<String>> TABS = ByteBufCodecs.stringUtf8(32).apply(ByteBufCodecs.list(16));

    private static void write(final RegistryFriendlyByteBuf buf, final FactionDetailViewPayload p)
    {
        buf.writeUtf(p.factionId, 64);
        buf.writeUtf(p.tab, 32);
        TABS.encode(buf, p.tabs);
        ComponentSerialization.STREAM_CODEC.encode(buf, p.title);
        FactionPortrait.CODEC.encode(buf, p.portrait);
        ROWS.encode(buf, p.rows);
        ComponentSerialization.STREAM_CODEC.encode(buf, p.status);
    }

    private static FactionDetailViewPayload read(final RegistryFriendlyByteBuf buf)
    {
        return new FactionDetailViewPayload(buf.readUtf(64), buf.readUtf(32), TABS.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf),
            FactionPortrait.CODEC.decode(buf), ROWS.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf));
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
