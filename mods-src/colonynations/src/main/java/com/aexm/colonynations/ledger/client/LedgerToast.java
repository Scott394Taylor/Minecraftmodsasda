package com.aexm.colonynations.ledger.client;

import com.aexm.colonynations.ledger.item.LedgerItems;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * The toast of a Critical alert (spec 09 section 4.1, design section 17): the Ledger's icon, "Realm Ledger: Critical"
 * and the first line of the message (the whole message is on Today), for 6 seconds. Display only: the alert is kept on the server and shows on
 * Today; showing the toast uses real time, which changes no game state (design section 6, timers). The shape follows
 * vanilla's toast interface as Patchouli 1.21.1 uses it ({@code ClientAdvancements.LexiconToast}).
 */
public final class LedgerToast implements Toast
{
    private static final ResourceLocation BACKGROUND = ResourceLocation.withDefaultNamespace("toast/advancement");
    private static final long SHOW_MS = 6000L;
    private static final int TEXT_X = 30;

    private final Component text;

    public LedgerToast(final Component text)
    {
        this.text = text;
    }

    @Override
    public @NotNull Visibility render(final GuiGraphics graphics, final ToastComponent toasts, final long shownMs)
    {
        graphics.blitSprite(BACKGROUND, 0, 0, width(), height());
        final Font font = toasts.getMinecraft().font;
        graphics.drawString(font, Component.translatable("colonynations.ledger.toast.title"), TEXT_X, 7, 0xFFFF5555, false);
        final List<FormattedCharSequence> lines = font.split(text, width() - TEXT_X - 4);
        if (lines.size() == 1)
        {
            graphics.drawString(font, lines.get(0), TEXT_X, 18, 0xFFFFFFFF, false);
        }
        else if (lines.size() > 1)
        {
            // Too long for one line: cut with an ellipsis; Today has the whole message.
            final String flat = text.getString();
            graphics.drawString(font, font.plainSubstrByWidth(flat, width() - TEXT_X - 4 - font.width("...")) + "...", TEXT_X, 18, 0xFFFFFFFF, false);
        }
        graphics.renderItem(new ItemStack(LedgerItems.REALM_LEDGER.get()), 8, 8);
        return shownMs >= SHOW_MS ? Visibility.HIDE : Visibility.SHOW;
    }
}
