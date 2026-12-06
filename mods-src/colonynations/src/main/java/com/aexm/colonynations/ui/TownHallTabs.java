package com.aexm.colonynations.ui;

import com.aexm.colonynations.ColonyNations;
import com.ldtteam.blockui.Loader;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Adds the Nations bookmark to MineColonies' town hall pages (same approach as Colony Trade's Trade bookmark, which
 * is proven in game): the bookmark panes come from our own BlockUI layout and are added to the already-built window
 * with BlockUI's public {@link Loader}; then every bookmark, MineColonies' own, Colony Trade's (when installed) and
 * ours, is re-spaced so all fit. This runs after Colony Trade's listener (EventPriority.LOWEST), so the final layout
 * is ours and includes both.
 */
public final class TownHallTabs
{
    public static final String TAB_ID = "colonynations";

    private static final ResourceLocation TAB_LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "gui/townhall_nations_tab.xml");

    /** Bookmarks top to bottom: {button, ribbon image, hover label}. Missing ones are skipped. */
    private static final String[][] OTHER_TABS = {
        {"actions", "actions0", "actionsExt"},
        {"infopage", "infopage0", "infoExt"},
        {"permissions", "permissions0", "permissionsExt"},
        {"citizens", "citizens0", "citizensExt"},
        {"happiness", "happiness0", "happinessExt"},
        {"alliances", "alliances0", "alliancesExt"},
        {"settings", "settings0", "settingsExt"},
        {"colonytrade", "colonytrade0", "colonytradeExt"},
    };

    private static final int FIRST_Y = 73;
    private static final int LAST_Y_MAX = 225;
    private static final int DEFAULT_SPACING = 24;

    private TownHallTabs()
    {
    }

    /**
     * Makes sure the window has the Nations bookmark, lays out all bookmarks and wires the click.
     *
     * @param window   a MineColonies town hall page.
     * @param townHall the town hall it shows, or null if unknown (the bookmark is then hidden).
     */
    public static void install(final BOWindow window, final BuildingTownHall.View townHall)
    {
        if (window.findPaneByID(TAB_ID) == null)
        {
            Loader.createFromXMLFile(TAB_LAYOUT, window);
        }

        layout(window);

        final Pane tab = window.findPaneByID(TAB_ID);
        if (tab instanceof Button button && !(window instanceof WindowNations))
        {
            if (townHall == null)
            {
                button.hide();
                hide(window, TAB_ID + "0");
            }
            else
            {
                button.setHandler(b -> new WindowNations(townHall).open());
            }
        }
    }

    private static void layout(final BOWindow window)
    {
        final List<String[]> tabs = new ArrayList<>();
        for (final String[] ids : OTHER_TABS)
        {
            if (window.findPaneByID(ids[0]) != null)
            {
                tabs.add(ids);
            }
        }
        tabs.add(new String[] {TAB_ID, TAB_ID + "0", TAB_ID + "Ext"});

        final int spacing = tabs.size() <= 1 ? DEFAULT_SPACING : Math.min(DEFAULT_SPACING, (LAST_Y_MAX - FIRST_Y) / (tabs.size() - 1));
        for (int i = 0; i < tabs.size(); i++)
        {
            final int y = FIRST_Y + i * spacing;
            final String[] ids = tabs.get(i);
            move(window, ids[0], 62, y - 2);
            move(window, ids[1], 56, y);
            move(window, ids[2], -17, y);
        }
    }

    private static void move(final BOWindow window, final String id, final int x, final int y)
    {
        final Pane pane = window.findPaneByID(id);
        if (pane != null)
        {
            pane.setPosition(x, y);
        }
    }

    private static void hide(final BOWindow window, final String id)
    {
        final Pane pane = window.findPaneByID(id);
        if (pane != null)
        {
            pane.hide();
        }
    }
}
