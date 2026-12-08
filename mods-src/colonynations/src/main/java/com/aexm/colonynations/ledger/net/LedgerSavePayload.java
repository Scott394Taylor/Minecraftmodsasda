package com.aexm.colonynations.ledger.net;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Client to server: the book was closed; remember the open page and each chapter's last place for this player
 * (D-L12). The server parses every string again and drops what is not a valid link.
 */
public record LedgerSavePayload(String last, List<String> places) implements CustomPacketPayload
{
    public static final Type<LedgerSavePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "ledger_save"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LedgerSavePayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.stringUtf8(160), LedgerSavePayload::last,
        ByteBufCodecs.stringUtf8(160).apply(ByteBufCodecs.list(32)), LedgerSavePayload::places,
        LedgerSavePayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
