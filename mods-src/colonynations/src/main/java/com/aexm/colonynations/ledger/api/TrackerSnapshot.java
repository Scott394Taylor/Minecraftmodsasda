package com.aexm.colonynations.ledger.api;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * One pinned tracker as the HUD draws it (spec 09 section 4.3): a label, a progress bar ({@code progress} 0 to 1, or
 * negative for none), a countdown text and the Ledger page a click opens. Built on the server by the tracker's
 * provider for one player.
 */
public record TrackerSnapshot(Component label, float progress, Component countdown, String link)
{
    public static final StreamCodec<RegistryFriendlyByteBuf, TrackerSnapshot> CODEC = StreamCodec.composite(
        ComponentSerialization.STREAM_CODEC, TrackerSnapshot::label,
        ByteBufCodecs.FLOAT, TrackerSnapshot::progress,
        ComponentSerialization.STREAM_CODEC, TrackerSnapshot::countdown,
        ByteBufCodecs.stringUtf8(160), TrackerSnapshot::link,
        TrackerSnapshot::new);

    public TrackerSnapshot
    {
        label = label == null ? Component.empty() : label;
        progress = Float.isNaN(progress) ? -1 : Math.min(1, progress);
        countdown = countdown == null ? Component.empty() : countdown;
        link = link == null ? "" : link;
    }
}
