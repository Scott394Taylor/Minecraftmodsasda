package com.aexm.colonynations.ui;

import com.aexm.colonynations.network.NationsRequestPayload;
import com.aexm.colonynations.network.NationsViewPayload;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.core.client.gui.townhall.AbstractWindowTownHall;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * The town hall's Nations page (Phase 3). Left page: the nations this colony knows. Right page: the selected
 * nation (who they are, standing and its reasons, treaties, proposals with hints, gifts), the ledger, or a
 * confirmation. Everything shown is built by the server ({@code core/NationsViews}); this window only lays rows out
 * and sends back the action of the button that was clicked.
 */
public class WindowNations extends AbstractWindowTownHall
{
    private static final int TEXT_WITH_BUTTON = 116;
    private static final int TEXT_FULL = 156;
    private static final int TEXT_HEIGHT = 20;
    /** Must match textscale of the row text in colonynations_layoutnations.xml. */
    private static final double TEXT_SCALE = 0.7;
    /** Lines of text one row holds (20 px at scale 0.7). */
    private static final int LINES_PER_ROW = 3;

    private final BuildingTownHall.View townHall;
    private final ScrollingList leftList;
    private final ScrollingList rightList;
    private List<NationsViewPayload.Row> leftRows = List.of();
    private List<NationsViewPayload.Row> rightRows = List.of();

    public WindowNations(final BuildingTownHall.View townHall)
    {
        this(townHall, "colonynations_layoutnations.xml", "open");
    }

    /**
     * @param page        layout file in minecolonies:gui/townhall/ (it must hold the panes of {@link #getWindowId()}).
     * @param firstAction the request sent to the server when the window opens.
     */
    protected WindowNations(final BuildingTownHall.View townHall, final String page, final String firstAction)
    {
        super(townHall, page);
        this.townHall = townHall;
        ClientEvents.rememberTownHall(townHall);

        leftList = findPaneOfTypeByID("nationlist", ScrollingList.class);
        rightList = findPaneOfTypeByID("detaillist", ScrollingList.class);
        registerButton("lact", b -> click(leftList, true, b));
        registerButton("ract", b -> click(rightList, false, b));
        leftList.setDataProvider(provider(true));
        rightList.setDataProvider(provider(false));

        setStatus(Component.translatable("colonynations.gui.loading"));
        send(firstAction);
    }

    BuildingTownHall.View townHall()
    {
        return townHall;
    }

    @Override
    protected String getWindowId()
    {
        return TownHallTabs.TAB_ID;
    }

    private void send(final String action)
    {
        PacketDistributor.sendToServer(new NationsRequestPayload(townHall.getColony().getID(), townHall.getColony().getDimension().location(), action));
    }

    void onView(final NationsViewPayload payload)
    {
        if (payload.colonyId() != townHall.getColony().getID())
        {
            return;
        }
        this.leftRows = fit(payload.left());
        this.rightRows = fit(payload.right());
        findPaneOfTypeByID("lefttitle", Text.class).setText(payload.leftTitle().copy().withStyle(ChatFormatting.BOLD));
        findPaneOfTypeByID("righttitle", Text.class).setText(payload.rightTitle().copy().withStyle(ChatFormatting.BOLD));
        setStatus(payload.status());
        leftList.refreshElementPanes();
        rightList.refreshElementPanes();
    }

    private void setStatus(final Component text)
    {
        // BlockUI's text panes take MutableComponent, so always hand them a copy.
        findPaneOfTypeByID("status", Text.class).setText(text.copy());
    }

    private List<NationsViewPayload.Row> rows(final boolean left)
    {
        return left ? leftRows : rightRows;
    }

    /**
     * A row holds three lines of text. Longer text is continued on the next rows (without a button), so nothing the
     * server sends is ever cut off, whatever the language or the length of a nation's name.
     */
    static List<NationsViewPayload.Row> fit(final List<NationsViewPayload.Row> rows)
    {
        final List<NationsViewPayload.Row> out = new ArrayList<>();
        for (final NationsViewPayload.Row row : rows)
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
                    final String part = lines.get(j).getString().strip();
                    if (!part.isEmpty())
                    {
                        chunk.append(chunk.length() == 0 ? "" : " ").append(part);
                    }
                }
                final Component text = Component.literal(chunk.toString());
                // Continuation rows have no button: text wrapped for the narrow width also fits their full width.
                out.add(i == 0 ? new NationsViewPayload.Row(text, row.action(), row.label(), row.style())
                    : new NationsViewPayload.Row(text, "", Component.empty(), row.style()));
            }
        }
        return out;
    }

    private ScrollingList.DataProvider provider(final boolean left)
    {
        return new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return rows(left).size();
            }

            @Override
            public void updateElement(final int index, final Pane pane)
            {
                final List<NationsViewPayload.Row> rows = rows(left);
                if (index < 0 || index >= rows.size())
                {
                    return;
                }
                final NationsViewPayload.Row row = rows.get(index);
                final Text text = pane.findPaneOfTypeByID("text", Text.class);
                final Button button = pane.findPaneOfTypeByID(left ? "lact" : "ract", Button.class);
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

    static MutableComponent styled(final NationsViewPayload.Row row)
    {
        return switch (row.style())
        {
            case NationsViewPayload.HEADER -> row.text().copy().withStyle(ChatFormatting.BOLD);
            case NationsViewPayload.GOOD -> row.text().copy().withStyle(ChatFormatting.DARK_GREEN);
            case NationsViewPayload.WARN -> row.text().copy().withStyle(ChatFormatting.DARK_RED);
            default -> row.text().copy();
        };
    }

    private void click(final ScrollingList list, final boolean left, final Button button)
    {
        final int index = list.getListElementIndexByPane(button);
        final List<NationsViewPayload.Row> rows = rows(left);
        if (index < 0 || index >= rows.size() || !rows.get(index).hasButton())
        {
            return;
        }
        final String action = rows.get(index).action();
        if (action.startsWith(com.aexm.colonynations.ledger.pages.TownHallLinks.PREFIX))
        {
            // Realm Ledger (spec 09 Phase 3c): open this page in the book, on the client.
            final com.aexm.colonynations.ledger.book.LinkId link =
                com.aexm.colonynations.ledger.book.LinkId.parse(action.substring(com.aexm.colonynations.ledger.pages.TownHallLinks.PREFIX.length()));
            if (link != null)
            {
                close();
                com.aexm.colonynations.ledger.client.LedgerClient.openAt(link);
            }
            return;
        }
        setStatus(Component.translatable("colonynations.gui.loading"));
        send(action);
    }
}
