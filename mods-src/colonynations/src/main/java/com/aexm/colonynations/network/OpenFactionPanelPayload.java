package com.aexm.colonynations.network;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Server to client (spec 08, docs/capitals/design.md 9.4): open the Faction panel on {@code factionId}'s {@code tab}.
 * Sent by {@code /colonynations capital show}, which the capital news line runs when clicked. The client then asks for
 * the list and the detail as if the panel key had been pressed, so the server still decides what the player may see.
 */
public record OpenFactionPanelPayload(String factionId, String tab) implements CustomPacketPayload
{
    public static final Type<OpenFactionPanelPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "faction_panel_open"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenFactionPanelPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.stringUtf8(64), OpenFactionPanelPayload::factionId,
        ByteBufCodecs.stringUtf8(32), OpenFactionPanelPayload::tab,
        OpenFactionPanelPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
