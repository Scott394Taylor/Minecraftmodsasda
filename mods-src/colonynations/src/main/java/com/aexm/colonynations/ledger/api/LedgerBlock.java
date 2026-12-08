package com.aexm.colonynations.ledger.api;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * One block of a Ledger page (docs/ledger/design.md section 3), registry API version 1. Phase 2 has one kind: a line of
 * text with a style and at most one button. The button either opens another Ledger page ({@code link}, a
 * {@code LinkId} string, handled on the client) or asks the page's provider to run an action ({@code action}, re-checked
 * on the server). Text is translation keys and arguments, never strings resolved on the server.
 */
public record LedgerBlock(Component text, int style, String action, String link, Component label)
{
    public static final int PLAIN = 0;
    public static final int HEADER = 1;
    public static final int GOOD = 2;
    public static final int WARN = 3;
    public static final int MUTED = 4;
    /**
     * Actions with this prefix are the book's own, run on the client and never sent to the server (Phase 3b, D-L25):
     * {@link #TERRITORY_MAP} opens the schematic territory map. An unknown one shows as plain text.
     */
    public static final String CLIENT = "client:";
    public static final String TERRITORY_MAP = CLIENT + "territory_map";

    public static final StreamCodec<RegistryFriendlyByteBuf, LedgerBlock> CODEC = StreamCodec.composite(
        ComponentSerialization.STREAM_CODEC, LedgerBlock::text,
        ByteBufCodecs.VAR_INT, LedgerBlock::style,
        ByteBufCodecs.stringUtf8(256), LedgerBlock::action,
        ByteBufCodecs.stringUtf8(160), LedgerBlock::link,
        ComponentSerialization.STREAM_CODEC, LedgerBlock::label,
        LedgerBlock::new);

    public LedgerBlock
    {
        text = text == null ? Component.empty() : text;
        action = action == null ? "" : action;
        link = link == null ? "" : link;
        label = label == null ? Component.empty() : label;
    }

    public static LedgerBlock text(final Component text)
    {
        return new LedgerBlock(text, PLAIN, "", "", Component.empty());
    }

    public static LedgerBlock styled(final Component text, final int style)
    {
        return new LedgerBlock(text, style, "", "", Component.empty());
    }

    /** A line whose button opens another page of the book. */
    public static LedgerBlock link(final Component text, final String link)
    {
        return new LedgerBlock(text, PLAIN, "", link, Component.literal(">"));
    }

    /** A line whose button asks the page's provider to run {@code action}. */
    public static LedgerBlock action(final Component text, final String action, final Component label)
    {
        return new LedgerBlock(text, PLAIN, action, "", label);
    }

    public boolean hasLink()
    {
        return !link.isEmpty();
    }

    public boolean hasAction()
    {
        return !action.isEmpty();
    }

    /** True when the button is one of the book's own client actions ({@link #CLIENT}). */
    public boolean isClientAction()
    {
        return action.startsWith(CLIENT);
    }
}
