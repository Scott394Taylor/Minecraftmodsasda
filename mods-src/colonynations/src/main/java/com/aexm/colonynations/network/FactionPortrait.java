package com.aexm.colonynations.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * How the client draws a faction leader's portrait (spec 02 section 5.2, ground truth section 5). With {@code known}
 * the client renders a MineColonies citizen model of that look; otherwise, or if that fails, the faction banner in
 * {@code color}. The look comes from the leader's seed (Colony Nations has no leader gender or face data; a
 * simplification, docs/factions/design.md section 11).
 */
public record FactionPortrait(boolean known, boolean female, int textureId, int color)
{
    public static FactionPortrait banner(final int color)
    {
        return new FactionPortrait(false, false, 0, color);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, FactionPortrait> CODEC = StreamCodec.composite(
        ByteBufCodecs.BOOL, FactionPortrait::known,
        ByteBufCodecs.BOOL, FactionPortrait::female,
        ByteBufCodecs.VAR_INT, FactionPortrait::textureId,
        ByteBufCodecs.INT, FactionPortrait::color,
        FactionPortrait::new);
}
