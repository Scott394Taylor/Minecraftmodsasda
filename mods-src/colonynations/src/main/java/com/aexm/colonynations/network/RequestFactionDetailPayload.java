package com.aexm.colonynations.network;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Client to server (spec 02, "RequestFactionDetail"): one tab of a faction's detail view, or an action on it.
 * {@code action} is a tab ("overview", "settlements", "statistics", "relations", "diplomacy", "members"), "pin" (toggle
 * the faction as a favourite) or "map:&lt;settlement id&gt;" (send its location to chat). The server re-checks that the
 * player has met the faction and answers with a {@link FactionDetailViewPayload}.
 */
public record RequestFactionDetailPayload(String factionId, String action) implements CustomPacketPayload
{
    public static final Type<RequestFactionDetailPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "faction_detail_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestFactionDetailPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.stringUtf8(64), RequestFactionDetailPayload::factionId,
        ByteBufCodecs.stringUtf8(128), RequestFactionDetailPayload::action,
        RequestFactionDetailPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
