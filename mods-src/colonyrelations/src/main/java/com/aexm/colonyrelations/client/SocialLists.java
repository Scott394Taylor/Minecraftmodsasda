package com.aexm.colonyrelations.client;

import com.aexm.colonyrelations.network.SocialViewPayload;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.core.client.gui.AbstractWindowSkeleton;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Fills the two row lists of the Social page, in the town hall ({@link WindowSocial}) or in its own window
 * ({@link WindowSocialBook}). Rows come finished from the server; a row whose text needs more than three lines is
 * continued on the next rows, so nothing is cut off whatever the language (same approach as Colony Nations' page).
 */
final class SocialLists
{
    private static final int TEXT_WITH_BUTTON = 116;
    private static final int TEXT_FULL = 156;
    private static final int TEXT_HEIGHT = 20;
    /** Must match textscale of the row text in the layouts. */
    private static final double TEXT_SCALE = 0.7;
    private static final int LINES_PER_ROW = 3;

    private final AbstractWindowSkeleton window;
    private final ScrollingList left;
    private final ScrollingList right;
    private final Consumer<String> send;
    private List<SocialViewPayload.Row> leftRows = List.of();
    private List<SocialViewPayload.Row> rightRows = List.of();

    SocialLists(final AbstractWindowSkeleton window, final Consumer<String> send)
    {
        this.window = window;
        this.send = send;
        left = window.findPaneOfTypeByID("leftlist", ScrollingList.class);
        right = window.findPaneOfTypeByID("rightlist", ScrollingList.class);
        window.registerButton("lact", b -> click(left, true, b));
        window.registerButton("ract", b -> click(right, false, b));
        left.setDataProvider(provider(true));
        right.setDataProvider(provider(false));
    }

    void show(final SocialViewPayload payload)
    {
        leftRows = fit(payload.left());
        rightRows = fit(payload.right());
        window.findPaneOfTypeByID("lefttitle", Text.class).setText(payload.leftTitle().copy().withStyle(ChatFormatting.BOLD));
        window.findPaneOfTypeByID("righttitle", Text.class).setText(payload.rightTitle().copy().withStyle(ChatFormatting.BOLD));
        left.refreshElementPanes();
        right.refreshElementPanes();
    }

    private List<SocialViewPayload.Row> rows(final boolean isLeft)
    {
        return isLeft ? leftRows : rightRows;
    }

    private static List<SocialViewPayload.Row> fit(final List<SocialViewPayload.Row> rows)
    {
        final List<SocialViewPayload.Row> out = new ArrayList<>();
        for (final SocialViewPayload.Row row : rows)
        {
            // 5% narrower than the pane, so a chunk never needs one line more when BlockUI wraps it again.
            final int width = (int) Math.floor((row.hasButton() ? TEXT_WITH_BUTTON : TEXT_FULL) / TEXT_SCALE * 0.95);
            final List<FormattedText> lines = Minecraft.getInstance().font.getSplitter().splitLines(row.text(), width, Style.EMPTY);
            if (lines.size() <= LINES_PER_ROW)
            {
                out.add(row);
                continue;
            }
            for (int i = 0; i < lines.size(); i += LINES_PER_ROW)
            {
                final StringBuilder chunk = new StringBuilder();
                for (int j = i; j < Math.min(lines.size(), i + LINES_PER_ROW); j++)
                {
                    chunk.append(chunk.length() == 0 ? "" : "\n").append(lines.get(j).getString().strip());
                }
                final Component text = Component.literal(chunk.toString());
                out.add(i == 0 ? new SocialViewPayload.Row(text, row.action(), row.label(), row.style())
                    : new SocialViewPayload.Row(text, "", Component.empty(), row.style()));
            }
        }
        return out;
    }

    private ScrollingList.DataProvider provider(final boolean isLeft)
    {
        return new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return rows(isLeft).size();
            }

            @Override
            public void updateElement(final int index, final Pane pane)
            {
                final List<SocialViewPayload.Row> rows = rows(isLeft);
                if (index < 0 || index >= rows.size())
                {
                    return;
                }
                final SocialViewPayload.Row row = rows.get(index);
                final Text text = pane.findPaneOfTypeByID("text", Text.class);
                final Button button = pane.findPaneOfTypeByID(isLeft ? "lact" : "ract", Button.class);
                // Size first, then text, so the line wrapping uses the right width.
                if (row.hasButton())
                {
                    button.show();
                    button.setText(row.label().copy());
                    text.setSize(TEXT_WITH_BUTTON, TEXT_HEIGHT);
                }
                else
                {
                    button.hide();
                    text.setSize(TEXT_FULL, TEXT_HEIGHT);
                }
                text.setText(styled(row));
            }
        };
    }

    private static MutableComponent styled(final SocialViewPayload.Row row)
    {
        return switch (row.style())
        {
            case SocialViewPayload.HEADER -> row.text().copy().withStyle(ChatFormatting.BOLD, ChatFormatting.DARK_BLUE);
            case SocialViewPayload.MUTED -> row.text().copy().withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC);
            default -> row.text().copy();
        };
    }

    private void click(final ScrollingList list, final boolean isLeft, final Button button)
    {
        final int index = list.getListElementIndexByPane(button);
        final List<SocialViewPayload.Row> rows = rows(isLeft);
        if (index < 0 || index >= rows.size() || !rows.get(index).hasButton())
        {
            return;
        }
        send.accept(rows.get(index).action());
    }
}
