package com.aexm.colonynations.ledger.net;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Client to server: the book's key was pressed. The server answers with a {@link LedgerOpenPayload} (the world's
 * Ledger settings and the player's saved place), or, with the Ledger off, the same payload with {@code enabled} false,
 * on which the client opens the Faction panel as before (D-L14).
 */
public record LedgerRequestPayload() implements CustomPacketPayload
{
    public static final LedgerRequestPayload INSTANCE = new LedgerRequestPayload();

    public static final Type<LedgerRequestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "ledger_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LedgerRequestPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
