package com.aexm.colonynations.ledger.api;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.List;

/**
 * What a page provider returns: the page's title, its blocks in order and an optional status line (the answer to the
 * last action). Built on the server for one player, through a {@link LedgerContext}; at most {@link #MAX_BLOCKS} blocks
 * and {@link #MAX_BYTES} encoded (spec 09 "Performance"; the server trims a larger page and says so).
 */
public record PageSnapshot(Component title, List<LedgerBlock> blocks, Component status)
{
    public static final int MAX_BLOCKS = 256;
    public static final int MAX_BYTES = 32 * 1024;

    public static final StreamCodec<RegistryFriendlyByteBuf, PageSnapshot> CODEC = StreamCodec.composite(
        ComponentSerialization.STREAM_CODEC, PageSnapshot::title,
        LedgerBlock.CODEC.apply(ByteBufCodecs.list(MAX_BLOCKS)), PageSnapshot::blocks,
        ComponentSerialization.STREAM_CODEC, PageSnapshot::status,
        PageSnapshot::new);

    public PageSnapshot
    {
        title = title == null ? Component.empty() : title;
        blocks = blocks == null ? List.of() : List.copyOf(blocks.size() > MAX_BLOCKS ? blocks.subList(0, MAX_BLOCKS) : blocks);
        status = status == null ? Component.empty() : status;
    }

    public PageSnapshot(final Component title, final List<LedgerBlock> blocks)
    {
        this(title, blocks, Component.empty());
    }

    public static PageSnapshot empty()
    {
        return new PageSnapshot(Component.empty(), List.of(), Component.empty());
    }
}
