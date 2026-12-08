package com.aexm.colonynations.ledger.net;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Server to client: a Critical alert was raised for this player (Phase 4 part 2, design section 17). The client shows
 * it as a toast when its "toasts" option is on; the alert itself is already saved on the server and shows on Today.
 */
public record LedgerToastPayload(Component text, String link) implements CustomPacketPayload
{
    public static final Type<LedgerToastPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "ledger_toast"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LedgerToastPayload> CODEC = StreamCodec.composite(
        ComponentSerialization.STREAM_CODEC, LedgerToastPayload::text,
        ByteBufCodecs.stringUtf8(160), LedgerToastPayload::link,
        LedgerToastPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
