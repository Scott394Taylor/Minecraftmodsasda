package com.aexm.colonynations.ledger.net;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.track.Unread;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Server to client, when they change (checked once a second): what is new in each chapter since the player last left
 * it, one count per chapter in chapter order (Phase 5 part 3, design section 21). The ribbons and the contents show it.
 */
public record LedgerUnreadPayload(List<Integer> counts) implements CustomPacketPayload
{
    public static final Type<LedgerUnreadPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "ledger_unread"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LedgerUnreadPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(64)), LedgerUnreadPayload::counts,
        LedgerUnreadPayload::new);

    public LedgerUnreadPayload
    {
        final List<Integer> out = new ArrayList<>();
        for (int i = 0; i < Chapter.values().length; i++)
        {
            final Integer v = counts == null || i >= counts.size() ? null : counts.get(i);
            out.add(v == null ? 0 : Math.max(0, Math.min(Unread.CAP, v)));
        }
        counts = List.copyOf(out);
    }

    /** The count of one chapter. */
    public int of(final Chapter c)
    {
        return counts.get(c.ordinal());
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
