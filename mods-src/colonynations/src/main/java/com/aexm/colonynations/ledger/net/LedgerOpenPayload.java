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
 * Server to client: open the Realm Ledger (docs/ledger/design.md section 6). Carries everything the shell needs before
 * the game pauses (R-L3): whether the Ledger is on in this world, whether the book pauses the game, the page open when
 * the book was last closed and each chapter's last place ({@code "<link>|<scroll>"}, at most one per chapter).
 */
public record LedgerOpenPayload(boolean enabled, boolean pause, String last, List<String> places) implements CustomPacketPayload
{
    public static final Type<LedgerOpenPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "ledger_open"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LedgerOpenPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.BOOL, LedgerOpenPayload::enabled,
        ByteBufCodecs.BOOL, LedgerOpenPayload::pause,
        ByteBufCodecs.stringUtf8(160), LedgerOpenPayload::last,
        ByteBufCodecs.stringUtf8(160).apply(ByteBufCodecs.list(32)), LedgerOpenPayload::places,
        LedgerOpenPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
