package com.aexm.colonynations.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

/**
 * "You are entering [Faction]" (spec 03 section 3.5; docs/territory/design.md section 9.2): a toast in the corner for
 * four seconds, with a stripe in the faction's colour, its name and government. Drawn with plain fills and text, so it
 * needs no texture. Client only.
 */
final class TerritoryToast implements Toast
{
    private static final long SHOW_MS = 4000L;

    private final Component title;
    private final Component line;
    private final int rgb;

    TerritoryToast(final Component title, final Component line, final int rgb)
    {
        this.title = title;
        this.line = line;
        this.rgb = rgb & 0xFFFFFF;
    }

    @Override
    public @NotNull Visibility render(final @NotNull GuiGraphics g, final @NotNull ToastComponent toasts, final long timeSinceLastVisible)
    {
        final Font font = toasts.getMinecraft().font;
        g.fill(0, 0, width(), height(), 0xE0141414);
        g.fill(0, 0, 4, height(), 0xFF000000 | rgb);
        g.drawString(font, title, 10, 7, 0xFFFFE9A0, false);
        g.drawString(font, font.substrByWidth(line, width() - 14).getString(), 10, 18, 0xFFFFFFFF, false);
        return timeSinceLastVisible >= SHOW_MS ? Visibility.HIDE : Visibility.SHOW;
    }
}
