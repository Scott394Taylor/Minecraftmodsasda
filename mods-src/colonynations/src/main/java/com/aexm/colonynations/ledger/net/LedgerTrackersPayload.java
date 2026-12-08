package com.aexm.colonynations.ledger.net;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.ledger.api.TrackerSnapshot;
import com.aexm.colonynations.ledger.track.Trackers;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Server to client, once a second while the player has pinned trackers (and once more, empty, after the last is
 * unpinned): what the HUD tracker layer draws (Phase 4 part 3, design section 18).
 */
public record LedgerTrackersPayload(List<TrackerSnapshot> trackers) implements CustomPacketPayload
{
    public static final Type<LedgerTrackersPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "ledger_trackers"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LedgerTrackersPayload> CODEC = StreamCodec.composite(
        TrackerSnapshot.CODEC.apply(ByteBufCodecs.list(Trackers.MAX)), LedgerTrackersPayload::trackers,
        LedgerTrackersPayload::new);

    public LedgerTrackersPayload
    {
        trackers = trackers == null ? List.of() : List.copyOf(trackers.size() > Trackers.MAX ? trackers.subList(0, Trackers.MAX) : trackers);
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
