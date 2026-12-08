package com.aexm.colonynations.ledger.net;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Server to client: one page for the book. {@code found} false means no module serves the link (the book then shows
 * its own placeholder for it).
 */
public record LedgerPagePayload(String link, boolean found, PageSnapshot page) implements CustomPacketPayload
{
    public static final Type<LedgerPagePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "ledger_page"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LedgerPagePayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.stringUtf8(160), LedgerPagePayload::link,
        ByteBufCodecs.BOOL, LedgerPagePayload::found,
        PageSnapshot.CODEC, LedgerPagePayload::page,
        LedgerPagePayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
