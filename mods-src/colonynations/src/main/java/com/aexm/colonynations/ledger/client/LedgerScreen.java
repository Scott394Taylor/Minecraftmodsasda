package com.aexm.colonynations.ledger.client;

import com.ldtteam.blockui.BOScreen;
import org.lwjgl.glfw.GLFW;

/**
 * The book's screen. BlockUI's {@code BOScreen.mouseClicked} handles only the left and right buttons
 * (docs/ledger/ground-truth.md section 1.7), so the mouse's back and forward buttons (GLFW buttons 4 and 5) are read
 * here and turned into the book's back and forward. The screen is installed the way BlockUI's own {@code HookWindow}
 * installs its screen, through {@code BOWindow}'s protected {@code screen} field.
 */
public class LedgerScreen extends BOScreen
{
    private final WindowLedger book;

    public LedgerScreen(final WindowLedger book)
    {
        super(book);
        this.book = book;
    }

    @Override
    public boolean mouseClicked(final double mx, final double my, final int button)
    {
        if (button == GLFW.GLFW_MOUSE_BUTTON_4)
        {
            book.back();
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_5)
        {
            book.forward();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }
}
