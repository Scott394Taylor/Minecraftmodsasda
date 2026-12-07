package com.aexm.colonynations.ui;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.network.NationsViewPayload;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.core.client.gui.AbstractModuleWindow;
import com.minecolonies.core.network.messages.server.colony.building.MarkBuildingDirtyMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * The Core Buildings tab of the Palace and every core hut (Capitals Phase 5 part 3, docs/capitals/design.md 9.2 and
 * 15.15): slots, buildings elsewhere and the government's unlocks, read-only; the server builds every row. On opening it
 * asks the server to send the building's view again (MineColonies' own {@code MarkBuildingDirtyMessage}, as the temple
 * tab does), then re-reads the synced view every second. "Open in the Faction panel" closes the hut window and opens the
 * panel on the faction's capital page, where the Sovereign can demolish.
 */
public class WindowCoreInfo extends AbstractModuleWindow<CoreInfoModuleView>
{
    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "gui/core_info.xml");
    private static final int REFRESH_TICKS = 20;
    /** Width of a row's text pane (core_info.xml) and its scale; a row holds two lines. */
    private static final int TEXT_WIDTH = 164;
    private static final double TEXT_SCALE = 0.7;
    private static final int LINES_PER_ROW = 2;

    private List<NationsViewPayload.Row> rows = List.of();
    private int ticks;

    public WindowCoreInfo(final CoreInfoModuleView module)
    {
        super(module, LAYOUT);
        findPaneOfTypeByID("lines", ScrollingList.class).setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return rows.size();
            }

            @Override
            public void updateElement(final int index, final Pane pane)
            {
                if (index >= 0 && index < rows.size())
                {
                    pane.findPaneOfTypeByID("text", Text.class).setText(WindowNations.styled(rows.get(index)));
                }
            }
        });
        registerButton("open", b -> openPanel());
    }

    /** Closes the hut window and opens the Faction panel on the capital page of the hut's faction (once the list arrives). */
    private void openPanel()
    {
        final String faction = moduleView.faction();
        if (faction == null || faction.isEmpty())
        {
            return;
        }
        close();
        WindowFactions.openOn(faction, com.aexm.colonynations.core.CoreViews.TAB);
    }

    @Override
    public void onOpened()
    {
        super.onOpened();
        new MarkBuildingDirtyMessage(buildingView).sendToServer();
        refresh();
    }

    @Override
    public void onUpdate()
    {
        super.onUpdate();
        if (++ticks >= REFRESH_TICKS)
        {
            ticks = 0;
            refresh();
        }
    }

    private void refresh()
    {
        rows = fit(moduleView.rows());
        final com.ldtteam.blockui.Pane open = findPaneByID("open");
        if (open != null)
        {
            if (moduleView.faction() == null || moduleView.faction().isEmpty())
            {
                open.hide();
            }
            else
            {
                open.show();
            }
        }
        findPaneOfTypeByID("lines", ScrollingList.class).refreshElementPanes();
    }

    /** Long text goes on to the next rows, so nothing the server sends is cut off. */
    private static List<NationsViewPayload.Row> fit(final List<NationsViewPayload.Row> in)
    {
        final List<NationsViewPayload.Row> out = new ArrayList<>();
        final int width = (int) Math.floor(TEXT_WIDTH / TEXT_SCALE * 0.95);
        for (final NationsViewPayload.Row row : in)
        {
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
                out.add(new NationsViewPayload.Row(Component.literal(chunk.toString()), "", Component.empty(), row.style()));
            }
        }
        return out;
    }
}
