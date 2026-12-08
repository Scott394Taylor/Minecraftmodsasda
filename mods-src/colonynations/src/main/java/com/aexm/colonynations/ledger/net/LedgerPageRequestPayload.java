package com.aexm.colonynations.ledger.net;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Client to server: the book shows {@code link} (Phase 2). With an empty {@code action} the server sends the page and
 * then keeps it up to date while it stays open; with an action it runs it (re-checked on the server) and sends the page
 * again with the answer in its status line. An empty link means the book closed or shows a page of its own.
 */
public record LedgerPageRequestPayload(String link, String action) implements CustomPacketPayload
{
    public static final Type<LedgerPageRequestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "ledger_page_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LedgerPageRequestPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.stringUtf8(160), LedgerPageRequestPayload::link,
        ByteBufCodecs.stringUtf8(256), LedgerPageRequestPayload::action,
        LedgerPageRequestPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
